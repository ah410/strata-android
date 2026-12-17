package com.arceusvault.strata.pdf

import android.app.Service
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.Bundle
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.os.SharedMemory
import android.system.OsConstants

/**
 * Parses and renders PDFs in an `isolatedProcess`: no network, no access to the app's files,
 * no permissions. A malicious PDF that exploits the renderer lands in an empty sandbox and can
 * only see the one descriptor it was given.
 */
class PdfRenderService : Service() {
    private var renderer: PdfRenderer? = null

    private val binder = object : IPdfRenderer.Stub() {
        override fun open(pdf: ParcelFileDescriptor): Int {
            renderer?.close()
            return PdfRenderer(pdf).also { renderer = it }.pageCount
        }

        override fun render(page: Int, width: Int): Bundle {
            val r = checkNotNull(renderer) { "No document open" }
            r.openPage(page).use { p ->
                val w = width.coerceIn(1, MAX_EDGE)
                val h = (w.toLong() * p.height / p.width).toInt().coerceIn(1, MAX_EDGE)
                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                bmp.eraseColor(Color.WHITE)
                p.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                // Bitmaps are too big for a binder call, so the pixels go through shared memory.
                val mem = SharedMemory.create("page", bmp.byteCount)
                val buf = mem.mapReadWrite()
                bmp.copyPixelsToBuffer(buf)
                SharedMemory.unmap(buf)
                bmp.recycle()
                mem.setProtect(OsConstants.PROT_READ)
                return Bundle().apply {
                    putInt("width", w)
                    putInt("height", h)
                    putParcelable("pixels", mem)
                }
            }
        }

        override fun close() {
            renderer?.close()
            renderer = null
        }
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onDestroy() {
        renderer?.close()
        super.onDestroy()
    }

    private companion object {
        const val MAX_EDGE = 4096
    }
}
