package com.arceusvault.strata.data

import com.arceusvault.strata.core.network.await
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.add
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException

/**
 * An HTTP error from Strata, with a message fit to show. [status] lets callers react:
 * 401 sign in again, 409 the file changed or the name exists, 413 a proxy limit, 428 setup pending.
 */
class ApiException(val status: Int, message: String, val retryAfterSeconds: Int? = null) : IOException(message) {
    val signedOut: Boolean get() = status == 401 || status == 428
}

/**
 * Typed calls for every Strata endpoint. Paths are share-relative ("." is the root).
 * Each method suspends and throws [ApiException] or [IOException]; nothing here touches the UI.
 */
class StrataApi(
    private val http: OkHttpClient,
    val origin: HttpUrl,
    private val json: Json,
) {
    // ─── auth ────────────────────────────────────────────────────────────────

    /** True when the server is reachable and answers like Strata. */
    suspend fun health(): Boolean = send(get("api/health")).use { it.isSuccessful }

    /** 200 signed in, 401 signed out, 428 first-run setup pending. Returns the status. */
    suspend fun sessionStatus(): Int = send(get("api/session")).use { it.code }

    /** Signs in; on success the cookie jar now holds the session. */
    suspend fun login(passphrase: CharArray) {
        // The JSON body is built and dropped here; the CharArray is cleared by the caller.
        val body = buildJsonObject { put("passphrase", String(passphrase)) }
        call(post("api/login", body)).close()
    }

    /** First-run setup: the code from Strata's log and the new passphrase. Signs in on success. */
    suspend fun setup(code: String, passphrase: CharArray) {
        val body = buildJsonObject { put("code", code.trim()); put("passphrase", String(passphrase)) }
        call(post("api/setup", body)).close()
    }

    suspend fun logout() = call(post("api/logout", JsonObject(emptyMap()))).close()

    // ─── browsing ────────────────────────────────────────────────────────────

    suspend fun list(path: String): Listing = getJson("api/list", Listing.serializer(), "path" to path)
    suspend fun usage(): Usage = getJson("api/usage", Usage.serializer())
    suspend fun search(path: String, query: String): SearchResult =
        getJson("api/search", SearchResult.serializer(), "path" to path, "q" to query)

    suspend fun info(path: String): Info = getJson("api/info", Info.serializer(), "path" to path)
    suspend fun state(): AppState = getJson("api/state", AppState.serializer())
    suspend fun setFavorite(path: String, on: Boolean) = postOk("api/favorite", buildJsonObject { put("path", path); put("on", on) })
    suspend fun touchRecent(path: String) = postOk("api/recent", buildJsonObject { put("path", path) })

    /** Text peek for document grid cards; null when the file type has none (415). */
    suspend fun preview(path: String): Preview? = try {
        getJson("api/preview", Preview.serializer(), "path" to path)
    } catch (e: ApiException) {
        if (e.status == 415) null else throw e
    }

    // ─── URLs for streaming (image loader, media player, downloads) ──────────

    /** Thumbnail URL. [large] asks for the 512 px edge used by big grid cards. */
    fun thumbUrl(entry: Entry, large: Boolean): HttpUrl = url("api/thumb", "path" to entry.path, "s" to if (large) "512" else "256")
        // The server caches by path and mtime, so the mtime makes the URL change with the file.
        .newBuilder().addQueryParameter("m", entry.modified).build()

    fun rawUrl(path: String): HttpUrl = url("api/raw", "path" to path)
    fun downloadUrl(path: String): HttpUrl = url("api/download", "path" to path)
    fun zipUrl(paths: List<String>): HttpUrl =
        origin.newBuilder().addPathSegments("api/zip").apply { paths.forEach { addQueryParameter("path", it) } }.build()

    fun versionUrl(path: String, id: String): HttpUrl = url("api/versions/download", "path" to path, "id" to id)

    // ─── editing ─────────────────────────────────────────────────────────────

    suspend fun readText(path: String): TextFile = getJson("api/text", TextFile.serializer(), "path" to path)

    /** Saves text. Throws 409 if the file changed since [version]; returns the new version. */
    suspend fun writeText(path: String, version: String, content: String): String =
        postJson("api/text", buildJsonObject { put("path", path); put("version", version); put("content", content) }, VersionReply.serializer()).version

    suspend fun readSheet(path: String, sheet: String?): SheetGrid =
        getJson("api/sheet", SheetGrid.serializer(), "path" to path, "sheet" to (sheet ?: ""))

    /** Applies cell edits; the server recalculates and returns the new grid. Throws 409 if stale. */
    suspend fun writeSheet(path: String, sheet: String, version: String, edits: List<SheetEdit>): SheetGrid =
        postJson(
            "api/sheet",
            buildJsonObject {
                put("path", path); put("sheet", sheet); put("version", version)
                put("edits", json.encodeToJsonElement(ListSerializer(SheetEdit.serializer()), edits))
            },
            SheetGrid.serializer(),
        )

    // ─── file operations ─────────────────────────────────────────────────────

    suspend fun mkdir(path: String) = postOk("api/mkdir", buildJsonObject { put("path", path) })
    suspend fun move(from: String, to: String) = postOk("api/move", buildJsonObject { put("from", from); put("to", to) })
    suspend fun copy(from: String, to: String) = postOk("api/copy", buildJsonObject { put("from", from); put("to", to) })

    /** Moves to the trash and returns its trash id (for Undo). [permanent] skips the trash. */
    suspend fun delete(path: String, permanent: Boolean = false): String? =
        postJson("api/delete", buildJsonObject { put("path", path); put("permanent", permanent) }, DeleteReply.serializer()).trashId

    suspend fun trash(): List<TrashItem> = getJson("api/trash", TrashList.serializer()).items
    suspend fun restore(trashId: String): String = postJson("api/trash/restore", buildJsonObject { put("id", trashId) }, PathReply.serializer()).path
    suspend fun purge(trashId: String) = postOk("api/trash/purge", buildJsonObject { put("id", trashId) })
    suspend fun emptyTrash() = postOk("api/trash/purge", buildJsonObject { put("all", true) })

    suspend fun versions(path: String): List<Version> = getJson("api/versions", VersionList.serializer(), "path" to path).versions
    suspend fun restoreVersion(path: String, id: String) = postOk("api/versions/restore", buildJsonObject { put("path", path); put("id", id) })

    // ─── jobs ────────────────────────────────────────────────────────────────

    suspend fun extract(path: String): String = startJob("api/extract", buildJsonObject { put("path", path) })
    suspend fun compress(paths: List<String>, dir: String): String =
        startJob("api/compress", buildJsonObject { putJsonArray("paths") { paths.forEach { add(it) } }; put("dir", dir) })

    suspend fun checksum(path: String): String = startJob("api/checksum", buildJsonObject { put("path", path) })
    suspend fun duplicates(path: String, minSize: Long): String =
        startJob("api/duplicates", buildJsonObject { put("path", path); put("minSize", minSize) })

    suspend fun job(id: String): Job = getJson("api/jobs/$id", Job.serializer())
    suspend fun cancelJob(id: String) = call(delete("api/jobs/$id")).close()

    // ─── storage ─────────────────────────────────────────────────────────────

    suspend fun usageTree(path: String, rescan: Boolean = false): SizeReport =
        getJson("api/usage/tree", SizeReport.serializer(), "path" to path, "rescan" to if (rescan) "1" else "")

    // ─── resumable uploads (see UploadEngine) ────────────────────────────────

    /** Starts a resumable upload of [size] bytes to [dir]/[name]; returns its id and suggested chunk. */
    suspend fun uploadStart(dir: String, name: String, size: Long): UploadTicket =
        postJson("api/uploads", buildJsonObject { put("dir", dir); put("name", name); put("size", size) }, UploadTicket.serializer())

    /** How many bytes the server holds for [id], or null if it no longer exists. */
    suspend fun uploadOffset(id: String): Long? {
        val req = Request.Builder().url(url("api/uploads/$id")).head().build()
        return send(req).use { if (it.isSuccessful) it.header("Upload-Offset")?.toLongOrNull() else null }
    }

    /**
     * Sends one chunk at [offset]. Returns the server's offset afterwards. A 409 means the server
     * is at a different offset (a retried chunk) and its offset is returned to follow.
     */
    suspend fun uploadChunk(id: String, offset: Long, body: RequestBody): Long {
        val req = Request.Builder().url(url("api/uploads/$id"))
            .header("Upload-Offset", offset.toString())
            .put(body).build()
        send(req).use { r ->
            val next = r.header("Upload-Offset")?.toLongOrNull()
            if ((r.code == 204 || r.code == 409) && next != null) return next
            throw error(r)
        }
    }

    suspend fun uploadFinish(id: String): String =
        postJson("api/uploads/$id/finish", JsonObject(emptyMap()), SavedReply.serializer()).saved.firstOrNull().orEmpty()

    suspend fun uploadAbort(id: String) = call(delete("api/uploads/$id")).close()

    // ─── plumbing ────────────────────────────────────────────────────────────

    /** A GET for a byte stream; the caller closes the response. Honours [range] for resume. */
    suspend fun stream(url: HttpUrl, rangeFrom: Long = 0): Response {
        val b = Request.Builder().url(url)
        if (rangeFrom > 0) b.header("Range", "bytes=$rangeFrom-")
        return call(b.build())
    }

    private fun url(path: String, vararg query: Pair<String, String>): HttpUrl =
        origin.newBuilder().addPathSegments(path).apply {
            query.forEach { (k, v) -> if (v.isNotEmpty() || k == "path") addQueryParameter(k, v) }
        }.build()

    private fun get(path: String, vararg query: Pair<String, String>) = Request.Builder().url(url(path, *query)).get().build()
    private fun delete(path: String) = Request.Builder().url(url(path)).delete().build()
    private fun post(path: String, body: JsonObject) =
        Request.Builder().url(url(path)).post(body.toString().toRequestBody(JSON_TYPE)).build()

    private suspend fun send(req: Request): Response = http.newCall(req).await()

    /** Sends and throws [ApiException] on any non-2xx status. */
    private suspend fun call(req: Request): Response {
        val r = send(req)
        if (r.isSuccessful) return r
        r.use { throw error(it) }
    }

    private suspend fun <T> getJson(path: String, ser: KSerializer<T>, vararg query: Pair<String, String>): T =
        call(get(path, *query)).use { json.decodeFromString(ser, it.body.string()) }

    private suspend fun <T> postJson(path: String, body: JsonObject, ser: KSerializer<T>): T =
        call(post(path, body)).use { json.decodeFromString(ser, it.body.string()) }

    private suspend fun postOk(path: String, body: JsonObject) = call(post(path, body)).close()

    private suspend fun startJob(path: String, body: JsonObject): String = postJson(path, body, JobReply.serializer()).job

    private fun error(r: Response): ApiException {
        val text = runCatching { r.peekBody(2048).string().trim() }.getOrDefault("")
        return ApiException(r.code, errorText(r.code, text, r.header("Content-Type").orEmpty()), r.header("Retry-After")?.toIntOrNull())
    }

    @Serializable private data class VersionReply(val version: String)
    @Serializable private data class DeleteReply(val ok: Boolean = true, val trashId: String? = null)
    @Serializable private data class PathReply(val path: String)
    @Serializable private data class TrashList(val items: List<TrashItem> = emptyList())
    @Serializable private data class VersionList(val versions: List<Version> = emptyList())
    @Serializable private data class JobReply(val job: String)
    @Serializable private data class SavedReply(val saved: List<String> = emptyList())

    companion object {
        val JSON_TYPE = "application/json".toMediaType()
        val CHUNK_TYPE = "application/offset+octet-stream".toMediaType()

        /**
         * Strata answers errors with a short plain-text line; proxies answer with HTML pages.
         * Show Strata's line, and a plain explanation for the rest. Same rules as the web UI.
         */
        fun errorText(status: Int, body: String, contentType: String): String {
            val plain = contentType.startsWith("text/plain") && body.isNotEmpty() && body.length <= 200 && !body.startsWith("<")
            if (plain) return body.replaceFirstChar { it.uppercase() }
            return when (status) {
                401 -> "Sign in required"
                413 -> "The reverse proxy in front of Strata rejected the request as too large"
                421 -> "Strata doesn't accept this hostname. Add it to STRATA_HOSTS on the server, or connect by IP"
                428 -> "Strata needs first-run setup"
                502, 503, 504 -> "Strata didn't answer in time (the proxy returned $status)"
                else -> "The server returned an error ($status)"
            }
        }
    }
}

@Serializable
data class UploadTicket(val id: String, val chunk: Long = 0)
