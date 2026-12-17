package com.arceusvault.strata.data

import com.arceusvault.strata.core.network.CertTrust
import com.arceusvault.strata.core.network.Connection
import com.arceusvault.strata.core.network.HttpFactory
import com.arceusvault.strata.core.network.ServerCertificate
import com.arceusvault.strata.core.network.SessionCookieJar
import com.arceusvault.strata.core.network.TofuTrustManager
import kotlinx.serialization.json.Json
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockResponseBody
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import mockwebserver3.SocketEffect
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import java.io.Closeable

/**
 * A small stand-in for Strata over real TLS with a self-signed cert: sign-in, the CSRF rule, and the
 * resumable upload protocol. Tests flip its knobs to make it misbehave like a proxy or a flaky network.
 */
class FakeStrata : Closeable {
    val cert: HeldCertificate = HeldCertificate.Builder().commonName("localhost").addSubjectAlternativeName("localhost").build()
    val server = MockWebServer()
    val json = Json { ignoreUnknownKeys = true; explicitNulls = false; coerceInputValues = true }

    var passphrase = "correct horse battery"
    val token = "session-token-123"

    /** Chunks larger than this get a proxy's 413. */
    var proxyLimit = Long.MAX_VALUE

    /** Drop the connection after accepting the Nth chunk (1-based), once. */
    var dropAfterChunk = -1

    /** Cut the next full download after this many bytes, once. */
    var cutDownloadAt = -1

    val requests = mutableListOf<RecordedRequest>()
    val uploaded = mutableMapOf<String, ByteArray>()
    private var data = ByteArray(0)
    private var size = 0L
    private var chunks = 0

    init {
        server.useHttps(HandshakeCertificates.Builder().heldCertificate(cert).build().sslSocketFactory())
        // HTTP/1.1 so a dropped socket looks like a real network failure, not an HTTP/2 GOAWAY.
        server.protocols = listOf(okhttp3.Protocol.HTTP_1_1)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = synchronized(this@FakeStrata) { handle(request) }
        }
        server.start()
    }

    fun api(): StrataApi {
        val pin = ServerCertificate.from(cert.certificate).let { CertTrust.Pinned(it.spkiSha256, it.certSha256) }
        val origin = server.url("/")
        val conn = Connection(origin, pin, localOnly = false)
        val jar = SessionCookieJar(origin)
        return StrataApi(HttpFactory.build(conn, jar, TofuTrustManager(TofuTrustManager.systemDefault(), pin)), origin, json)
    }

    private fun text(code: Int, body: String) = MockResponse.Builder().code(code).setHeader("Content-Type", "text/plain; charset=utf-8").body(body).build()
    private fun ok(body: String) = MockResponse.Builder().code(200).setHeader("Content-Type", "application/json").body(body).build()

    private fun handle(r: RecordedRequest): MockResponse {
        requests += r
        val path = r.url.encodedPath
        if (r.method != "GET" && r.method != "HEAD" && r.headers["X-Strata"] != "1") return text(403, "forbidden")
        if (path == "/api/health") return ok("""{"ok":true}""")
        if (path == "/api/login") {
            val body = r.body?.utf8().orEmpty()
            return if (body.contains("\"$passphrase\"")) {
                MockResponse.Builder().code(200).setHeader("Set-Cookie", "__Host-strata=$token; Path=/; Secure; HttpOnly; SameSite=Strict")
                    .setHeader("Content-Type", "application/json").body("""{"ok":true}""").build()
            } else text(401, "wrong passphrase")
        }
        val authed = r.headers["Cookie"]?.contains("__Host-strata=$token") == true
        if (path == "/api/session") return if (authed) ok("""{"ok":true}""") else text(401, "sign in required")
        if (!authed) return text(401, "sign in required")

        return when {
            path == "/api/list" -> ok("""{"path":"docs","entries":[{"name":"a.txt","path":"docs/a.txt","isDir":false,"size":3,"modified":"2026-12-01T10:00:00Z","kind":"text"}]}""")
            path == "/api/uploads" && r.method == "POST" -> {
                size = Regex("\"size\":(\\d+)").find(r.body!!.utf8())!!.groupValues[1].toLong()
                data = ByteArray(0); chunks = 0
                ok("""{"id":"u1","chunk":8388608}""")
            }
            path == "/api/uploads/u1" && r.method == "HEAD" ->
                MockResponse.Builder().code(200).setHeader("Upload-Offset", data.size).setHeader("Upload-Length", size).build()
            path == "/api/uploads/u1" && r.method == "PUT" -> {
                val bytes = r.body!!.toByteArray()
                if (bytes.size > proxyLimit) return text(413, "<html>413 Request Entity Too Large</html>").let {
                    MockResponse.Builder().code(413).setHeader("Content-Type", "text/html").body("<html>413</html>").build()
                }
                val off = r.headers["Upload-Offset"]!!.toLong()
                if (off != data.size.toLong()) {
                    return MockResponse.Builder().code(409).setHeader("Upload-Offset", data.size).body("offset mismatch").build()
                }
                data += bytes
                chunks++
                if (chunks == dropAfterChunk) {
                    dropAfterChunk = -1
                    return MockResponse.Builder().onResponseStart(SocketEffect.CloseSocket()).build()
                }
                MockResponse.Builder().code(204).setHeader("Upload-Offset", data.size).build()
            }
            path == "/api/uploads/u1/finish" -> {
                if (data.size.toLong() != size) return text(400, "upload is incomplete")
                uploaded["u1"] = data
                ok("""{"saved":["docs/big.bin"]}""")
            }
            path == "/api/download" -> {
                val range = r.headers["Range"]
                val payload = ByteArray(1000) { (it % 251).toByte() }
                if (range != null) {
                    val from = range.removePrefix("bytes=").removeSuffix("-").toInt()
                    MockResponse.Builder().code(206).setHeader("Content-Range", "bytes $from-999/1000")
                        .body(okio.Buffer().write(payload, from, 1000 - from)).build()
                } else if (cutDownloadAt > 0) {
                    // Promise 1000 bytes, send fewer, hang up: a connection lost mid-download.
                    val n = cutDownloadAt
                    cutDownloadAt = -1
                    MockResponse.Builder().code(200).body(object : MockResponseBody {
                        override val contentLength = 1000L
                        override fun writeTo(sink: okio.BufferedSink) {
                            sink.write(payload, 0, n).flush()
                            throw java.io.IOException("connection lost")
                        }
                    }).build()
                } else {
                    MockResponse.Builder().code(200).body(okio.Buffer().write(payload)).build()
                }
            }
            path == "/api/text" && r.method == "POST" -> text(409, "file changed since it was opened")
            path == "/api/proxy-error" -> MockResponse.Builder().code(502).setHeader("Content-Type", "text/html").body("<html>Bad gateway</html>").build()
            else -> text(404, "not found")
        }
    }

    override fun close() = server.close()
}
