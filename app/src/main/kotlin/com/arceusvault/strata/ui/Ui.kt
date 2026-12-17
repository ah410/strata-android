package com.arceusvault.strata.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import com.arceusvault.strata.AppContainer
import com.arceusvault.strata.data.ServerSession
import com.arceusvault.strata.ui.browser.FileClipboard

/** UI-wide objects every screen may use. Lives as long as the activity's composition. */
class Ui(val app: AppContainer) {
    val nav = Navigator()
    val snacks = Snacks()
    val clipboard = FileClipboard()

    /** Set by a screen that shows its own bottom bar (the browser while selecting) to hide the floating tabs. */
    var tabsHidden by mutableStateOf(false)
}

val LocalUi = staticCompositionLocalOf<Ui> { error("No Ui") }

/** Room the floating tab bar takes at the bottom of phone screens; add it to list padding. */
val LocalBarClearance = compositionLocalOf { PaddingValues() }

/** List padding that clears the floating tab bar, plus [extra] at the bottom. */
@Composable
fun barPadding(extra: Dp = 24.dp): PaddingValues {
    return PaddingValues(bottom = LocalBarClearance.current.calculateBottomPadding() + extra)
}

/**
 * Coil loader for one server: it fetches through the server's pinned OkHttp client (so thumbnails
 * get the same TLS checks and session cookie) and keeps images in memory only, never on disk.
 */
fun imageLoaderFor(context: Context, server: ServerSession): ImageLoader =
    ImageLoader.Builder(context)
        .components { add(OkHttpNetworkFetcherFactory(callFactory = { server.http })) }
        .diskCache(null)
        .build()

/** Asks the system "Save as" picker for a new document called [name] of type [mime]. */
class SaveDocument : ActivityResultContract<Pair<String, String>, Uri?>() {
    override fun createIntent(context: Context, input: Pair<String, String>): Intent =
        Intent(Intent.ACTION_CREATE_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType(input.second)
            .putExtra(Intent.EXTRA_TITLE, input.first)

    override fun parseResult(resultCode: Int, intent: Intent?): Uri? = intent?.data
}

/** MIME type from a file name, for the save dialog and other apps. */
fun mimeOf(name: String): String =
    android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase())
        ?: "application/octet-stream"
