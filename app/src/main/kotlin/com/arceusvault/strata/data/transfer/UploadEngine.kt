package com.arceusvault.strata.data.transfer

import com.arceusvault.strata.data.ApiException
import com.arceusvault.strata.data.StrataApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import okhttp3.MediaType
import okhttp3.RequestBody
import okio.BufferedSink
import java.io.IOException
import java.io.InputStream
import kotlin.coroutines.coroutineContext

/** Something to upload: a name, a size and a way to read it from the start. */
interface UploadSource {
    val name: String
    val size: Long

    /** A fresh stream from byte 0. Called again after a failure to reposition. */
    fun open(): InputStream
}

/**
 * Strata's resumable upload protocol (same as the web UI's `lib/upload.ts`):
 * start → PUT chunks with Upload-Offset → finish. Survives dropped connections by asking the
 * server for its offset, and halves the chunk when a reverse proxy answers 413.
 */
class UploadEngine(
    private val api: StrataApi,
    private val retries: Int = RETRIES,
    private val backoffMillis: Long = 1000,
) {
    /** Shrinks for the rest of the session once a proxy rejects a chunk, like the web UI. */
    @Volatile
    var chunkCap: Long = DEFAULT_CHUNK
        private set

    /**
     * Uploads [source] into [dir] as [name] ([name] may contain '/' for folder uploads).
     * Pass a previous [resumeId] to continue an interrupted upload. [onId] reports the id as soon as
     * the server issues it, so a pause can resume later. Returns the saved path.
     */
    suspend fun upload(
        dir: String,
        name: String,
        source: UploadSource,
        resumeId: String? = null,
        onId: (String) -> Unit = {},
        onProgress: (Long) -> Unit = {},
    ): String {
        var id = resumeId
        var offset = id?.let { api.uploadOffset(it) } ?: -1L
        var chunk = chunkCap
        if (offset < 0) {
            val t = api.uploadStart(dir, name, source.size)
            id = t.id
            if (t.chunk > 0) chunk = minOf(t.chunk, chunkCap)
            offset = 0
        }
        val uploadId = id!!
        onId(uploadId)
        onProgress(offset)

        val reader = Reader(source)
        var failures = 0
        try {
            while (offset < source.size) {
                coroutineContext.ensureActive()
                chunk = minOf(chunk, chunkCap)
                val n = minOf(chunk, source.size - offset).toInt()
                val bytes = reader.read(offset, n)
                val base = offset
                try {
                    offset = api.uploadChunk(uploadId, offset, ProgressBody(bytes, n, StrataApi.CHUNK_TYPE) { onProgress(base + it) })
                    failures = 0
                } catch (e: ApiException) {
                    when {
                        e.status == 413 && chunk > MIN_CHUNK -> {
                            chunkCap = maxOf(MIN_CHUNK, chunk / 2)
                            chunk = chunkCap
                        }
                        e.status == 404 -> throw ApiException(404, "Upload expired; please try again")
                        else -> throw e
                    }
                } catch (e: IOException) {
                    if (++failures > retries) throw e
                    delay(backoffMillis shl (failures - 1))
                    offset = api.uploadOffset(uploadId) ?: throw ApiException(404, "Upload expired; please try again")
                }
                onProgress(offset)
            }
        } finally {
            reader.close()
        }
        return api.uploadFinish(uploadId)
    }

    /** Reads chunk-sized pieces, reopening the source when the server asks to go back. */
    private class Reader(private val source: UploadSource) {
        private var stream: InputStream? = null
        private var position = 0L
        private var buffer = ByteArray(0)

        fun read(offset: Long, n: Int): ByteArray {
            if (stream == null || offset < position) {
                stream?.close()
                stream = source.open()
                position = 0
            }
            val s = stream!!
            while (position < offset) {
                val skipped = s.skip(offset - position)
                if (skipped <= 0) {
                    if (s.read() < 0) throw IOException("The file got shorter while uploading")
                    position++
                } else {
                    position += skipped
                }
            }
            if (buffer.size < n) buffer = ByteArray(n)
            var got = 0
            while (got < n) {
                val r = s.read(buffer, got, n - got)
                if (r < 0) throw IOException("The file got shorter while uploading")
                got += r
            }
            position += n
            return buffer
        }

        fun close() {
            stream?.close()
            buffer = ByteArray(0)
        }
    }

    companion object {
        const val DEFAULT_CHUNK = 8L shl 20
        const val MIN_CHUNK = 256L shl 10
        const val RETRIES = 6
    }
}

/** A request body over the first [length] bytes of [bytes] that reports how much has been written. */
class ProgressBody(
    private val bytes: ByteArray,
    private val length: Int,
    private val type: MediaType,
    private val onWritten: (Long) -> Unit,
) : RequestBody() {
    override fun contentType() = type
    override fun contentLength() = length.toLong()
    override fun isOneShot() = false

    override fun writeTo(sink: BufferedSink) {
        var done = 0
        while (done < length) {
            val n = minOf(STEP, length - done)
            sink.write(bytes, done, n)
            done += n
            onWritten(done.toLong())
        }
    }

    private companion object {
        const val STEP = 64 * 1024
    }
}
