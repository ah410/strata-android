package com.arceusvault.strata.pdf

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.graphics.Bitmap
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.os.SharedMemory
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/** Talks to [PdfRenderService]. One client per open document; call [close] when done. */
class PdfClient(private val context: Context) {
    private var connection: ServiceConnection? = null
    private var remote: IPdfRenderer? = null
    private val lock = Mutex()

    /** Opens [file] in the sandbox and returns the page count. */
    suspend fun open(file: File): Int = lock.withLock {
        val r = bind()
        withContext(Dispatchers.IO) {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { r.open(it) }
        }
    }

    /** Renders [page] (0-based) at [width] pixels wide. */
    suspend fun render(page: Int, width: Int): Bitmap = lock.withLock {
        val r = checkNotNull(remote) { "Not open" }
        withContext(Dispatchers.IO) {
            val b = r.render(page, width)
            val w = b.getInt("width")
            val h = b.getInt("height")
            @Suppress("DEPRECATION")
            val mem = checkNotNull(b.getParcelable<SharedMemory>("pixels"))
            mem.use {
                val buf = it.mapReadOnly()
                try {
                    Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { copyPixelsFromBuffer(buf) }
                } finally {
                    SharedMemory.unmap(buf)
                }
            }
        }
    }

    fun close() {
        runCatching { remote?.close() }
        connection?.let { runCatching { context.unbindService(it) } }
        connection = null
        remote = null
    }

    private suspend fun bind(): IPdfRenderer {
        remote?.let { return it }
        val ready = CompletableDeferred<IPdfRenderer>()
        val conn = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, service: IBinder) {
                ready.complete(IPdfRenderer.Stub.asInterface(service))
            }
            override fun onServiceDisconnected(name: ComponentName?) {
                remote = null
            }
        }
        connection = conn
        check(context.bindService(Intent(context, PdfRenderService::class.java), conn, Context.BIND_AUTO_CREATE)) { "Can't start the PDF sandbox" }
        return ready.await().also { remote = it }
    }
}
