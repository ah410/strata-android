package com.arceusvault.strata.ui.browser

import android.content.ActivityNotFoundException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.arceusvault.strata.data.ApiException
import com.arceusvault.strata.data.Entry
import com.arceusvault.strata.data.Info
import com.arceusvault.strata.data.parseTime
import com.arceusvault.strata.ui.LocalUi
import com.arceusvault.strata.ui.SaveDocument
import com.arceusvault.strata.ui.Screen
import com.arceusvault.strata.ui.Ui
import com.arceusvault.strata.ui.components.FrostedBottomSheet
import com.arceusvault.strata.ui.components.ConfirmDialog
import com.arceusvault.strata.ui.components.Format
import com.arceusvault.strata.ui.components.InfoLine
import com.arceusvault.strata.ui.components.KindBadge
import com.arceusvault.strata.ui.components.Paths
import com.arceusvault.strata.ui.mimeOf
import com.arceusvault.strata.ui.theme.LocalPalette
import com.arceusvault.strata.ui.theme.PlexMono
import kotlinx.coroutines.launch
import java.io.IOException

/**
 * File actions every list shares (folders, favorites, search, storage): open, save to the
 * device, open in another app, info. Holds the system pickers and their dialogs.
 */
class FileOps(private val ui: Ui) {
    var pendingSave by mutableStateOf<List<Entry>>(emptyList())
    var handOff by mutableStateOf<Entry?>(null)
    var info by mutableStateOf<Entry?>(null)
    internal var launchSave: (Pair<String, String>) -> Unit = {}

    /** Opens [e] the way the web UI does; [siblings] lets the viewer swipe through the folder. */
    fun open(e: Entry, siblings: List<Entry> = listOf(e)) {
        val nav = ui.nav
        when (openWith(e)) {
            OpenWith.FOLDER -> if (nav.current.screen is Screen.Folder) nav.push(Screen.Folder(e.path)) else nav.openFolder(e.path)
            OpenWith.VIEWER, OpenWith.PREVIEW -> {
                val list = siblings.filter { openWith(it) == OpenWith.VIEWER || openWith(it) == OpenWith.PREVIEW }
                nav.push(Screen.Viewer(list, list.indexOfFirst { it.path == e.path }.coerceAtLeast(0)))
            }
            OpenWith.TEXT_EDITOR -> nav.push(Screen.TextEditor(e.path))
            OpenWith.SHEET_EDITOR -> nav.push(Screen.SheetEditor(e.path))
            OpenWith.DOWNLOAD -> { handOff = e; return }
        }
        ui.app.scope.launch { runCatching { ui.app.session.api.touchRecent(e.path) } }
    }

    /** Saves one file as itself, or several (or a folder) as one zip, where the user chooses. */
    fun save(entries: List<Entry>) {
        if (entries.isEmpty()) return
        pendingSave = entries
        val single = entries.singleOrNull()?.takeIf { !it.isDir }
        val name = single?.name ?: (entries.singleOrNull()?.name ?: "strata") + ".zip"
        launchSave(name to (single?.let { mimeOf(it.name) } ?: "application/zip"))
    }
}

@Composable
fun rememberFileOps(): FileOps {
    val ui = LocalUi.current
    val ops = remember { FileOps(ui) }
    val launcher = rememberLauncherForActivityResult(SaveDocument()) { uri ->
        val list = ops.pendingSave
        ops.pendingSave = emptyList()
        if (uri == null || list.isEmpty()) return@rememberLauncherForActivityResult
        val api = ui.app.session.api
        val single = list.singleOrNull()?.takeIf { !it.isDir }
        if (single != null) {
            ui.app.transfers.download(single.name, single.path, api.downloadUrl(single.path), uri, single.size, resumable = true)
        } else {
            val name = (list.singleOrNull()?.name ?: "strata") + ".zip"
            ui.app.transfers.download(name, Paths.parent(list.first().path), api.zipUrl(list.map { it.path }), uri, null, resumable = false)
        }
        ui.snacks.show("Saving to your device. Progress is in Transfers.")
    }
    ops.launchSave = { launcher.launch(it) }
    return ops
}

/** The dialogs [FileOps] may show. Place once per screen that uses it. */
@Composable
fun FileOpsDialogs(ops: FileOps) {
    val ui = LocalUi.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    ops.handOff?.let { e ->
        ConfirmDialog(
            title = "Open in another app?",
            body = "${e.name} will be downloaded to Strata's private cache and shared read-only with the app you pick. " +
                "That app can keep its own copy. Strata deletes its copy when it locks.",
            confirm = "Open",
            onDismiss = { ops.handOff = null },
            onConfirm = {
                scope.launch {
                    ui.snacks.show("Downloading ${e.name}…")
                    try {
                        context.startActivity(ui.app.localFiles.openWithIntent(ui.app.session.api, e))
                    } catch (x: ActivityNotFoundException) {
                        ui.snacks.show("No app on this phone opens this kind of file. Save it instead.")
                    } catch (x: ApiException) {
                        if (x.signedOut) ui.app.session.signedOut(x.status == 428) else ui.snacks.show(x.message ?: "Download failed")
                    } catch (x: IOException) {
                        ui.snacks.show(x.message ?: "Download failed")
                    }
                }
            },
        )
    }
    ops.info?.let { e -> InfoSheet(e, onDismiss = { ops.info = null }) }
}

/** Details for one file or folder, with an on-demand SHA-256 (it can take a while on big files). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InfoSheet(entry: Entry, onDismiss: () -> Unit) {
    val ui = LocalUi.current
    val p = LocalPalette.current
    var info by remember { mutableStateOf<Info?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var checksum by remember { mutableStateOf<String?>(null) }
    var hashing by remember { mutableStateOf(false) }
    LaunchedEffect(entry.path) {
        try { info = ui.app.session.api.info(entry.path) } catch (e: IOException) { error = e.message }
    }
    FrostedBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.navigationBarsPadding().verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
            Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                KindBadge(entry.type, 44.dp)
                Text(entry.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 12.dp))
            }
            Spacer(Modifier.height(12.dp))
            HorizontalDivider(color = p.lineSoft)
            Spacer(Modifier.height(8.dp))
            val i = info
            InfoLine("Location", Format.location(Paths.parent(entry.path)), mono = true)
            if (i != null) {
                if (!i.isDir) InfoLine("Size", "${Format.bytes(i.size)}  (${"%,d".format(i.size)} bytes)")
                if (i.isDir) InfoLine("Contains", "${i.items} items")
                if (i.type.isNotEmpty()) InfoLine("Type", i.type)
                if (i.width > 0) InfoLine("Dimensions", "${i.width} × ${i.height}")
                InfoLine("Modified", Format.dateTime(parseTime(i.modified)))
            } else if (error != null) {
                Text(error!!, color = p.crit, modifier = Modifier.padding(16.dp))
            }
            if (!entry.isDir) {
                Spacer(Modifier.height(8.dp))
                when {
                    checksum != null -> Column(Modifier.padding(horizontal = 16.dp)) {
                        Text("SHA-256", style = MaterialTheme.typography.labelMedium, color = p.inkDim)
                        Text(checksum!!, fontFamily = PlexMono, style = MaterialTheme.typography.bodySmall)
                    }
                    hashing -> Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                        Text("Computing SHA-256…", modifier = Modifier.padding(start = 8.dp), color = p.inkDim)
                    }
                    else -> TextButton(onClick = {
                        hashing = true
                        ui.app.scope.launch {
                            try {
                                val id = ui.app.session.api.checksum(entry.path)
                                ui.app.jobs.watch(id, "SHA-256 of ${entry.name}") { j ->
                                    hashing = false
                                    if (j.state == "done") checksum = j.resultText else ui.snacks.show("Checksum failed: ${j.error}")
                                }
                            } catch (e: IOException) {
                                hashing = false
                                ui.snacks.show(e.message ?: "Checksum failed")
                            }
                        }
                    }, modifier = Modifier.padding(horizontal = 8.dp)) { Text("Compute SHA-256") }
                }
            }
            if (!entry.isDir) {
                TextButton(onClick = { onDismiss(); ui.nav.push(Screen.Versions(entry)) }, modifier = Modifier.padding(horizontal = 8.dp)) {
                    Text("Version history")
                }
            }
        }
    }
}

/** Kept here so list screens share one definition of "can this be extracted". */
fun isArchive(e: Entry): Boolean {
    val n = e.name.lowercase()
    return !e.isDir && (n.endsWith(".zip") || n.endsWith(".tar") || n.endsWith(".tar.gz") || n.endsWith(".tgz"))
}
