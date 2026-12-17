package com.arceusvault.strata.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.IOException

/** A server job the app is following, with a label for the jobs panel. */
data class WatchedJob(val job: Job, val label: String)

/**
 * Polls Strata's jobs (extract, compress, checksum, duplicates) until they finish.
 * [onDone] runs once with the final snapshot, e.g. to reload a folder or show a checksum.
 */
class JobWatcher(private val session: SessionManager, private val scope: CoroutineScope) {
    private val _jobs = MutableStateFlow<List<WatchedJob>>(emptyList())
    val jobs: StateFlow<List<WatchedJob>> = _jobs.asStateFlow()

    fun watch(id: String, label: String, onDone: (Job) -> Unit = {}) {
        _jobs.update { it + WatchedJob(Job(id), label) }
        scope.launch {
            var misses = 0
            while (true) {
                val j = try {
                    session.api.job(id).also { misses = 0 }
                } catch (e: ApiException) {
                    if (e.signedOut) session.signedOut(e.status == 428)
                    Job(id, state = "failed", error = e.message)
                } catch (e: IOException) {
                    // Brief network blips shouldn't fail a long job; the server keeps running it.
                    if (++misses < 10) { delay(POLL_MS * 2); continue }
                    Job(id, state = "failed", error = e.message)
                }
                _jobs.update { list -> list.map { if (it.job.id == id) it.copy(job = j) else it } }
                if (j.finished) { onDone(j); break }
                delay(POLL_MS)
            }
        }
    }

    fun cancel(id: String) = scope.launch { runCatching { session.api.cancelJob(id) } }

    fun dismiss(id: String) = _jobs.update { list -> list.filterNot { it.job.id == id } }

    private companion object {
        const val POLL_MS = 700L
    }
}
