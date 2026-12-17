package com.arceusvault.strata.ui.share

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import androidx.fragment.app.FragmentActivity
import com.arceusvault.strata.MainActivity
import com.arceusvault.strata.StrataApp
import com.arceusvault.strata.core.security.DeviceAuth
import com.arceusvault.strata.data.AuthState
import com.arceusvault.strata.data.transfer.UploadItem
import com.arceusvault.strata.ui.LocalUi
import com.arceusvault.strata.ui.Ui
import com.arceusvault.strata.ui.browser.FolderPicker
import com.arceusvault.strata.ui.browser.Pickers
import com.arceusvault.strata.ui.browser.plural
import com.arceusvault.strata.ui.components.Loading
import com.arceusvault.strata.ui.theme.LocalPalette
import com.arceusvault.strata.ui.theme.Palette
import com.arceusvault.strata.ui.theme.StrataTheme

/**
 * "Upload to Strata" in other apps' share sheets. Always asks for the device unlock first (a share
 * is started by another app), accepts content:// URIs only, then lets you pick the folder.
 */
class ShareActivity : FragmentActivity() {
    private val container get() = (application as StrataApp).container

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        MainActivity.secureWindow(this)
        val uris = sharedUris(intent)
        setContent {
            val prefs by container.settings.prefs.collectAsState()
            val palette = Palette.resolve(prefs.theme, isSystemInDarkTheme())
            LaunchedEffect(palette) { MainActivity.systemBars(this@ShareActivity, palette) }
            StrataTheme(palette) {
                Surface(color = palette.bg) {
                    CompositionLocalProvider(LocalUi provides remember { Ui(container) }) {
                        ShareFlow(uris)
                    }
                }
            }
        }
    }

    @Composable
    private fun ShareFlow(uris: List<Uri>) {
        val state by container.session.state.collectAsState()
        val server by container.session.server.collectAsState()
        val context = LocalContext.current
        var unlocked by remember { mutableStateOf(false) }
        var items by remember { mutableStateOf<List<UploadItem>?>(null) }

        LaunchedEffect(Unit) {
            if (container.session.server.value == null || uris.isEmpty()) return@LaunchedEffect
            if (DeviceAuth.isDeviceSecure(context) && DeviceAuth.authenticate(this@ShareActivity, "Upload to Strata") == DeviceAuth.Result.Success) {
                unlocked = true
                if (state != AuthState.Ready) container.session.afterUnlock()
                items = Pickers.files(context, uris)
            } else {
                finish()
            }
        }

        when {
            uris.isEmpty() -> Message("Nothing to upload", "Strata can only upload files that the sending app shares as documents.")
            server == null -> Message("Strata isn't set up", "Open Strata and connect to your server first.")
            !unlocked -> Loading()
            state == AuthState.Checking -> Loading()
            state != AuthState.Ready -> Message("Sign in first", "Open Strata and sign in, then share again.")
            items == null -> Loading()
            items!!.isEmpty() -> Message("Nothing to upload", "The shared files couldn't be read.")
            else -> FolderPicker(
                title = "Upload ${plural(items!!.size, "file")} to",
                confirm = "Upload here",
                start = ".",
                exclude = emptySet(),
                onDismiss = { finish() },
            ) { dir ->
                container.transfers.upload(dir, items!!)
                android.widget.Toast.makeText(context, "Uploading to Strata. Progress is in the app's Transfers tab.", android.widget.Toast.LENGTH_LONG).show()
                finish()
            }
        }
    }

    @Composable
    private fun Message(title: String, body: String) {
        Column(Modifier.fillMaxSize().systemBarsPadding().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            Text(body, color = LocalPalette.current.inkDim, modifier = Modifier.padding(vertical = 12.dp))
            Button(onClick = { finish() }) { Text("Close") }
        }
    }

    companion object {
        /** Only content:// streams: a file:// URI could point at this app's own private files. */
        fun sharedUris(intent: Intent?): List<Uri> {
            val list = when (intent?.action) {
                Intent.ACTION_SEND -> listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
                Intent.ACTION_SEND_MULTIPLE -> IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
                else -> emptyList()
            }
            return list.filter { it.scheme == "content" }
        }
    }
}
