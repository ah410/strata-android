package com.arceusvault.strata.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import com.arceusvault.strata.core.security.SafeName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/**
 * The only places Strata files touch this phone's storage, both inside the app's private cache:
 * `view/` for in-app viewers that need a real file (PDF), and `open/` for handing a copy to another app.
 * Both are wiped on lock, sign-out and every start.
 */
class LocalFiles(private val context: Context) {
    private val viewDir get() = File(context.cacheDir, "view")
    private val openDir get() = File(context.cacheDir, "open")

    /** Deletes every local copy. Cheap; call it freely. */
    fun wipe() {
        viewDir.deleteRecursively()
        openDir.deleteRecursively()
    }

    /** Downloads [path] into the private viewer cache and returns the file. */
    suspend fun forViewing(api: StrataApi, path: String): File = fetch(api, path, viewDir)

    /**
     * Downloads [path] into the hand-off folder and returns an intent that lets one other app read it.
     * The grant is read-only and the copy is deleted at the next lock.
     */
    suspend fun openWithIntent(api: StrataApi, entry: Entry): Intent {
        val file = fetch(api, entry.path, openDir)
        val uri: Uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val type = MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension.lowercase()) ?: "application/octet-stream"
        val view = Intent(Intent.ACTION_VIEW).setDataAndType(uri, type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return Intent.createChooser(view, null)
    }

    private suspend fun fetch(api: StrataApi, path: String, dir: File): File = withContext(Dispatchers.IO) {
        // A random folder per file keeps the real name (apps use it) without collisions.
        val folder = File(dir, UUID.randomUUID().toString()).apply { mkdirs() }
        val file = File(folder, SafeName.component(path.substringAfterLast('/')))
        api.stream(api.rawUrl(path)).use { r -> file.outputStream().use { r.body.byteStream().copyTo(it, 256 * 1024) } }
        file
    }
}
