package com.arceusvault.strata.data.transfer

import com.arceusvault.strata.data.StrataApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import okhttp3.HttpUrl
import java.io.IOException
import java.io.OutputStream
import kotlin.coroutines.coroutineContext

/** Where a download is written. [open] with append continues a partial file. */
fun interface DownloadTarget {
    fun open(append: Boolean): OutputStream
}

/**
 * Streams a file from Strata into a [DownloadTarget]. After a dropped connection it resumes with
 * a Range request when the server allows it (single files do; zips are generated live and restart).
 */
class DownloadEngine(
    private val api: StrataApi,
    private val retries: Int = 5,
    private val backoffMillis: Long = 1000,
) {
    /** Downloads [url] into [target]; returns the number of bytes written. */
    suspend fun download(url: HttpUrl, target: DownloadTarget, resumable: Boolean, onProgress: (written: Long, total: Long?) -> Unit): Long {
        var written = 0L
        var failures = 0
        while (true) {
            try {
                api.stream(url, if (resumable) written else 0).use { r ->
                    // 206 continues where we were; 200 means the server sent it all again.
                    val append = r.code == 206 && written > 0
                    if (!append) written = 0
                    val total = r.body.contentLength().takeIf { it >= 0 }?.let { if (append) it + written else it }
                    target.open(append).use { out ->
                        val src = r.body.byteStream()
                        val buf = ByteArray(BUFFER)
                        while (true) {
                            coroutineContext.ensureActive()
                            val n = src.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            written += n
                            onProgress(written, total)
                        }
                    }
                    if (total != null && written < total) throw IOException("Connection closed early")
                }
                return written
            } catch (e: IOException) {
                if (e is com.arceusvault.strata.data.ApiException || ++failures > retries) throw e
                delay(backoffMillis shl (failures - 1))
            }
        }
    }

    private companion object {
        const val BUFFER = 256 * 1024
    }
}
