package com.arceusvault.strata.core.network

import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Strata's session cookie. The `__Host-` prefix means Secure, Path=/ and no Domain. */
const val SESSION_COOKIE = "__Host-strata"

/** Strata rejects state-changing requests without this header (its CSRF guard). */
const val CSRF_HEADER = "X-Strata"

/**
 * Turns what the user typed into the server's origin: https only, no path, no credentials.
 * Returns null for anything that isn't a plain https origin.
 */
fun parseOrigin(input: String): HttpUrl? {
    val t = input.trim().trimEnd('/')
    if (t.isEmpty()) return null
    if (t.startsWith("http://", ignoreCase = true)) return null
    val withScheme = if (t.contains("://")) t else "https://$t"
    val url = withScheme.toHttpUrlOrNull() ?: return null
    if (url.scheme != "https" || url.username.isNotEmpty() || url.password.isNotEmpty()) return null
    return url.newBuilder().encodedPath("/").query(null).fragment(null).build()
}

/** True when [url] points at the same scheme, host and port as [origin]. */
fun sameOrigin(url: HttpUrl, origin: HttpUrl): Boolean =
    url.scheme == origin.scheme && url.host == origin.host && url.port == origin.port

/**
 * Holds at most one cookie: Strata's session, for the configured origin only. Anything else a
 * server sets is dropped, and nothing is sent to other hosts (Coil and Media3 share this client).
 * Lives in memory; [com.arceusvault.strata.data.SessionStore] decides whether it is also saved.
 */
class SessionCookieJar(private val origin: HttpUrl) : CookieJar {
    @Volatile
    var value: String? = null

    /** Called when the server issues or clears the session, so it can be saved or forgotten. */
    var onChange: ((String?) -> Unit)? = null

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        if (!sameOrigin(url, origin)) return
        val c = cookies.lastOrNull { it.name == SESSION_COOKIE && it.secure } ?: return
        val next = if (c.expiresAt <= System.currentTimeMillis() || c.value.isEmpty()) null else c.value
        if (next != value) {
            value = next
            onChange?.invoke(next)
        }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val v = value ?: return emptyList()
        if (!sameOrigin(url, origin)) return emptyList()
        return listOf(
            Cookie.Builder().name(SESSION_COOKIE).value(v).hostOnlyDomain(origin.host).path("/").secure().httpOnly().build(),
        )
    }
}

/**
 * Adds Strata's CSRF header and refuses to send anything to another origin. Strata never
 * redirects across hosts, so a request elsewhere means something is wrong.
 */
class OriginGuard(private val origin: HttpUrl) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val req = chain.request()
        if (!sameOrigin(req.url, origin)) throw IOException("Refusing to contact ${req.url.host}: not the configured server")
        return chain.proceed(
            req.newBuilder()
                .header(CSRF_HEADER, "1")
                // A generic agent: nothing identifying about the phone or the user.
                .header("User-Agent", "Strata-Android")
                .build(),
        )
    }
}

/** Everything that decides how the app talks to one server. */
data class Connection(val origin: HttpUrl, val trust: CertTrust?, val localOnly: Boolean)

/** Builds the one OkHttpClient the API, image loader and media player share. */
object HttpFactory {
    fun build(conn: Connection, jar: SessionCookieJar, tofu: TofuTrustManager = TofuTrustManager(TofuTrustManager.systemDefault(), conn.trust)): OkHttpClient {
        val ssl = SSLContext.getInstance("TLS").apply { init(null, arrayOf(tofu), null) }
        return OkHttpClient.Builder()
            .sslSocketFactory(ssl.socketFactory, tofu)
            .hostnameVerifier(PinAwareHostnameVerifier(conn.trust))
            .cookieJar(jar)
            .addInterceptor(OriginGuard(conn.origin))
            .apply { if (conn.localOnly) dns(PrivateNetworkDns()) }
            .followRedirects(false)
            .followSslRedirects(false)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .build()
    }
}

/** Suspends on an OkHttp call and cancels it if the coroutine is cancelled. */
suspend fun Call.await(): Response = suspendCancellableCoroutine { cont ->
    enqueue(object : Callback {
        override fun onResponse(call: Call, response: Response) = cont.resume(response) { _, r, _ -> r.close() }
        override fun onFailure(call: Call, e: IOException) {
            if (!cont.isCancelled) cont.resumeWithException(e)
        }
    })
    cont.invokeOnCancellation { runCatching { cancel() } }
}
