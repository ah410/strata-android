package com.arceusvault.strata.ui.browser

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.arceusvault.strata.core.security.SafeName
import com.arceusvault.strata.data.transfer.TransferManager
import com.arceusvault.strata.data.transfer.UploadItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What to do when an upload's name is already taken in the target folder. */
enum class Clash { REPLACE, KEEP_BOTH, SKIP }

/**
 * Turns picked or shared content:// URIs into upload items. Anything that isn't content:// is
 * dropped: a file:// URI would let a sending app point at this app's own private files.
 */
object Pickers {
    suspend fun files(context: Context, uris: List<Uri>): List<UploadItem> = withContext(Dispatchers.IO) {
        uris.mapNotNull { uri ->
            val (name, size) = TransferManager.describe(context, uri) ?: return@mapNotNull null
            UploadItem(uri, name, if (size >= 0) size else measure(context, uri) ?: return@mapNotNull null)
        }
    }

    /** Every file below a picked folder, with paths relative to (and including) the folder's name. */
    suspend fun tree(context: Context, treeUri: Uri): List<UploadItem> = withContext(Dispatchers.IO) {
        val out = mutableListOf<UploadItem>()
        val rootId = DocumentsContract.getTreeDocumentId(treeUri)
        val rootName = SafeName.component(displayName(context, DocumentsContract.buildDocumentUriUsingTree(treeUri, rootId)), "Folder")
        fun walk(docId: String, rel: List<String>, depth: Int) {
            if (depth > MAX_DEPTH) return
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
            val cols = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_SIZE,
            )
            context.contentResolver.query(children, cols, null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getString(0)
                    val name = SafeName.component(c.getString(1))
                    if (c.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR) {
                        walk(id, rel + name, depth + 1)
                    } else {
                        val uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, id)
                        val size = if (c.isNull(3)) measure(context, uri) else c.getLong(3)
                        val path = SafeName.relative(rel + name) ?: continue
                        if (size != null) out += UploadItem(uri, path, size)
                    }
                }
            }
        }
        walk(rootId, listOf(rootName), 0)
        out
    }

    /** The top-level names an upload would create in the target folder. */
    fun topNames(items: List<UploadItem>): Set<String> = items.map { it.relative.substringBefore('/') }.toSet()

    /**
     * Applies the clash choice. Replacing keeps the old file in Versions (Strata snapshots it);
     * keep-both renames the top-level item to "name (2)".
     */
    fun resolve(items: List<UploadItem>, taken: Set<String>, choice: Clash): List<UploadItem> {
        if (choice == Clash.REPLACE) return items
        val renames = mutableMapOf<String, String>()
        val used = taken.toMutableSet()
        return items.mapNotNull { item ->
            val top = item.relative.substringBefore('/')
            if (top !in taken) return@mapNotNull item
            if (choice == Clash.SKIP) return@mapNotNull null
            val newTop = renames.getOrPut(top) {
                var n = 2
                var cand = SafeName.numbered(top, n)
                while (cand in used) cand = SafeName.numbered(top, ++n)
                used += cand
                cand
            }
            item.copy(relative = newTop + item.relative.removePrefix(top))
        }
    }

    private fun displayName(context: Context, uri: Uri): String? =
        context.contentResolver.query(uri, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }

    /** Some providers don't report a size; Strata needs it up front, so count the bytes. */
    private fun measure(context: Context, uri: Uri): Long? = runCatching {
        context.contentResolver.openInputStream(uri)?.use { s ->
            val buf = ByteArray(64 * 1024)
            var n = 0L
            while (true) { val r = s.read(buf); if (r < 0) break; n += r }
            n
        }
    }.getOrNull()

    private const val MAX_DEPTH = 63
}
