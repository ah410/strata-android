package com.arceusvault.strata.data.transfer

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.provider.OpenableColumns
import androidx.core.content.ContextCompat
import com.arceusvault.strata.core.security.SafeName
import com.arceusvault.strata.data.ApiException
import com.arceusvault.strata.data.SessionManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.HttpUrl
import java.io.FileNotFoundException
import java.io.IOException
import java.util.UUID
import java.util.concurrent.CancellationException

enum class Direction { UP, DOWN }

enum class TransferState { QUEUED, RUNNING, WAITING_SIGN_IN, DONE, FAILED, CANCELED }

/** One upload or download as the Transfers screen shows it. */
data class Transfer(
    val id: String,
    val direction: Direction,
    val name: String,
    /** Upload: the Strata folder it goes to. Download: the Strata path it came from. */
    val remote: String,
    val total: Long?,
    val done: Long = 0,
    val state: TransferState = TransferState.QUEUED,
    val bytesPerSecond: Double = 0.0,
    val error: String? = null,
) {
    val active: Boolean get() = state == TransferState.QUEUED || state == TransferState.RUNNING || state == TransferState.WAITING_SIGN_IN
}

/** A picked file or a file inside a picked folder. [relative] is its path below the target folder. */
data class UploadItem(val uri: Uri, val relative: String, val size: Long)

/**
 * Runs uploads and downloads, at most [PARALLEL] at once, and keeps [TransferService] in the
 * foreground while anything is active. Reads picked files straight from their content:// URIs,
 * so nothing is copied to local storage first.
 */
class TransferManager(
    private val context: Context,
    private val session: SessionManager,
    private val scope: CoroutineScope,
) {
    private val _items = MutableStateFlow<List<Transfer>>(emptyList())
    val items: StateFlow<List<Transfer>> = _items.asStateFlow()

    /** Bumped when an upload lands, so an open folder can reload. */
    private val _landed = MutableStateFlow(0)
    val landed: StateFlow<Int> = _landed.asStateFlow()

    private val gate = Semaphore(PARALLEL)
    private val jobs = mutableMapOf<String, Job>()
    private val retry = mutableMapOf<String, suspend () -> Unit>()
    private val uploadIds = mutableMapOf<String, String>()

    // ─── uploads ─────────────────────────────────────────────────────────────

    /** Queues [items] for upload into [dir]. */
    fun upload(dir: String, items: List<UploadItem>) {
        items.forEach { item ->
            val t = Transfer(UUID.randomUUID().toString(), Direction.UP, item.relative.substringAfterLast('/'), dir, item.size)
            add(t)
            val work: suspend () -> Unit = { runUpload(t.id, dir, item) }
            retry[t.id] = work
            launch(t.id, work)
        }
    }

    private suspend fun runUpload(id: String, dir: String, item: UploadItem) {
        val engine = UploadEngine(session.api)
        val source = object : UploadSource {
            override val name = item.relative
            override val size = item.size
            override fun open() = context.contentResolver.openInputStream(item.uri)
                ?: throw FileNotFoundException("The file is no longer available")
        }
        val meter = Meter()
        engine.upload(
            dir, item.relative, source,
            resumeId = uploadIds[id],
            onId = { uploadIds[id] = it },
            onProgress = { n -> set(id) { it.copy(done = n, bytesPerSecond = meter.rate(n)) } },
        )
        uploadIds.remove(id)
        _landed.update { it + 1 }
    }

    // ─── downloads ───────────────────────────────────────────────────────────

    /**
     * Saves [url] (a file, or a zip of a selection) into the document the user created with the
     * system picker. Single files resume with Range; zips restart.
     */
    fun download(name: String, remote: String, url: HttpUrl, target: Uri, size: Long?, resumable: Boolean) {
        val t = Transfer(UUID.randomUUID().toString(), Direction.DOWN, name, remote, size)
        add(t)
        val work: suspend () -> Unit = {
            val meter = Meter()
            DownloadEngine(session.api).download(
                url,
                { append -> context.contentResolver.openOutputStream(target, if (append) "wa" else "wt") ?: throw FileNotFoundException("Can't write there") },
                resumable,
            ) { n, total -> set(t.id) { it.copy(done = n, total = total ?: it.total, bytesPerSecond = meter.rate(n)) } }
        }
        retry[t.id] = work
        launch(t.id, work)
    }

    // ─── control ─────────────────────────────────────────────────────────────

    fun cancel(id: String) {
        jobs.remove(id)?.cancel()
        uploadIds.remove(id)?.let { upId -> scope.launch { runCatching { session.api.uploadAbort(upId) } } }
        set(id) { it.copy(state = TransferState.CANCELED) }
        retry.remove(id)
        syncService()
    }

    /** Retries a failed transfer, or resumes everything that waited for sign-in. */
    fun resume(id: String) {
        val work = retry[id] ?: return
        set(id) { it.copy(state = TransferState.QUEUED, error = null) }
        launch(id, work)
    }

    fun resumeAfterSignIn() = _items.value.filter { it.state == TransferState.WAITING_SIGN_IN }.forEach { resume(it.id) }

    fun clearFinished() {
        _items.update { list -> list.filter { it.active } }
        retry.keys.retainAll(_items.value.map { it.id }.toSet())
    }

    private fun launch(id: String, work: suspend () -> Unit) {
        jobs[id] = scope.launch {
            gate.withPermit {
                set(id) { it.copy(state = TransferState.RUNNING) }
                syncService()
                try {
                    work()
                    set(id) { it.copy(state = TransferState.DONE, done = it.total ?: it.done, bytesPerSecond = 0.0) }
                    retry.remove(id)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: ApiException) {
                    if (e.signedOut) {
                        // The server forgot the session; the bytes it has are kept for the resume.
                        set(id) { it.copy(state = TransferState.WAITING_SIGN_IN, bytesPerSecond = 0.0) }
                        session.signedOut(e.status == 428)
                    } else {
                        set(id) { it.copy(state = TransferState.FAILED, error = e.message, bytesPerSecond = 0.0) }
                    }
                } catch (e: SecurityException) {
                    // The read grant for a picked file ends with the process that received it.
                    set(id) { it.copy(state = TransferState.FAILED, error = "Android no longer allows reading this file. Pick it again.") }
                } catch (e: IOException) {
                    set(id) { it.copy(state = TransferState.FAILED, error = e.message ?: "Network error", bytesPerSecond = 0.0) }
                } finally {
                    jobs.remove(id)
                    syncService()
                }
            }
        }
    }

    private fun add(t: Transfer) {
        _items.update { it + t }
        syncService()
    }

    private fun set(id: String, change: (Transfer) -> Transfer) =
        _items.update { list -> list.map { if (it.id == id) change(it) else it } }

    private fun syncService() {
        val running = _items.value.any { it.state == TransferState.QUEUED || it.state == TransferState.RUNNING }
        // The service stops itself once nothing is running.
        if (running) ContextCompat.startForegroundService(context, TransferService.intent(context))
    }

    /** Bytes per second, smoothed so the number doesn't jump around. */
    private class Meter {
        private var lastBytes = -1L
        private var lastAt = 0L
        private var rate = 0.0

        fun rate(bytes: Long): Double {
            val now = SystemClock.elapsedRealtime()
            if (lastBytes < 0) { lastBytes = bytes; lastAt = now; return 0.0 }
            val dt = now - lastAt
            if (dt < 500) return rate
            val sample = (bytes - lastBytes) * 1000.0 / dt
            rate = if (rate == 0.0) sample else rate * 0.7 + sample * 0.3
            lastBytes = bytes; lastAt = now
            return rate
        }
    }

    companion object {
        const val PARALLEL = 4

        /** Size and safe display name of a content:// URI the user picked or shared. */
        fun describe(context: Context, uri: Uri): Pair<String, Long>? {
            if (uri.scheme != "content") return null
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (!c.moveToFirst()) return null
                val name = SafeName.component(c.getString(0))
                val size = if (c.isNull(1)) -1L else c.getLong(1)
                return name to size
            }
            return null
        }
    }
}
