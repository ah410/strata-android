package com.arceusvault.strata.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.activity.compose.rememberLauncherForActivityResult
import com.arceusvault.strata.ui.barPadding
import com.arceusvault.strata.AppContainer
import com.arceusvault.strata.data.Entry
import com.arceusvault.strata.data.Kind
import com.arceusvault.strata.data.TrashItem
import com.arceusvault.strata.data.Version
import com.arceusvault.strata.data.parseTime
import com.arceusvault.strata.ui.LocalUi
import com.arceusvault.strata.ui.Route
import com.arceusvault.strata.ui.SaveDocument
import com.arceusvault.strata.ui.ScreenModel
import com.arceusvault.strata.ui.Snacks
import com.arceusvault.strata.ui.components.ConfirmDialog
import com.arceusvault.strata.ui.components.EmptyState
import com.arceusvault.strata.ui.components.ErrorState
import com.arceusvault.strata.ui.components.Format
import com.arceusvault.strata.ui.components.KindBadge
import com.arceusvault.strata.ui.components.Loading
import com.arceusvault.strata.ui.components.Mono
import com.arceusvault.strata.ui.components.Paths
import com.arceusvault.strata.ui.mimeOf
import com.arceusvault.strata.ui.theme.LocalPalette
import kotlinx.coroutines.launch

// ─── trash ───────────────────────────────────────────────────────────────────

class TrashModel(app: AppContainer, snacks: Snacks) : ScreenModel(app, snacks) {
    var items by mutableStateOf<List<TrashItem>?>(null)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var refreshing by mutableStateOf(false)
        private set

    init { load() }

    fun load() = scope.launch {
        refreshing = items != null; error = null
        try { items = api.trash().sortedByDescending { it.deleted } } catch (e: Exception) { error = describe(e) } finally { refreshing = false }
    }

    fun restore(t: TrashItem) = run("Couldn't restore") {
        val to = api.restore(t.id)
        snacks.show(com.arceusvault.strata.ui.Snack("Restored ${Paths.name(to)}", "Open") { openFolder(Paths.parent(to)) })
        load()
    }

    var openFolder: (String) -> Unit = {}

    fun purge(t: TrashItem) = run("Couldn't delete") { api.purge(t.id); load() }
    fun empty() = run("Couldn't empty the trash") { api.emptyTrash(); snacks.show("Trash emptied"); load() }
}

/** Deleted items, newest first. Strata empties old items itself after its retention period. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrashScreen(route: Route) {
    val ui = LocalUi.current
    val p = LocalPalette.current
    val model = ui.nav.model(route) { TrashModel(ui.app, ui.snacks).also { it.openFolder = ui.nav::openFolder } }
    var confirmEmpty by remember { mutableStateOf(false) }
    var confirmPurge by remember { mutableStateOf<TrashItem?>(null) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Trash") },
                navigationIcon = { IconButton(onClick = { ui.nav.pop() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = { if (!model.items.isNullOrEmpty()) TextButton(onClick = { confirmEmpty = true }) { Text("Empty", color = p.crit) } },
            )
        },
    ) { pad ->
        val list = model.items
        PullToRefreshBox(model.refreshing, onRefresh = { model.load() }, modifier = Modifier.padding(pad).fillMaxSize()) {
            when {
                model.error != null -> ErrorState(model.error!!, onRetry = { model.load() })
                list == null -> Loading()
                list.isEmpty() -> EmptyState(Icons.Outlined.DeleteOutline, "Trash is empty", "Deleted files wait here before Strata removes them for good.")
                else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = barPadding()) {
                    items(list, key = { it.id }) { t ->
                        val e = Entry(Paths.name(t.path), t.path, t.isDir, t.size)
                        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            KindBadge(if (t.isDir) Kind.FOLDER else Kind.of(guessKind(e.name), false))
                            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                Text(e.name, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                                Mono(Format.location(Paths.parent(t.path)))
                                Text("Deleted ${Format.relative(parseTime(t.deleted))}  ·  ${Format.bytes(t.size)}", style = MaterialTheme.typography.bodySmall, color = p.inkDim)
                            }
                            TextButton(onClick = { model.restore(t) }) { Text("Restore") }
                            IconButton(onClick = { confirmPurge = t }) { Icon(Icons.Outlined.DeleteOutline, "Delete forever", tint = p.crit) }
                        }
                    }
                }
            }
        }
    }
    if (confirmEmpty) ConfirmDialog("Empty the trash?", "Everything in the trash is deleted for good. This can't be undone.", "Empty", destructive = true, onDismiss = { confirmEmpty = false }) { model.empty() }
    confirmPurge?.let { t ->
        ConfirmDialog("Delete forever?", "${Paths.name(t.path)} is deleted for good. This can't be undone.", "Delete", destructive = true, onDismiss = { confirmPurge = null }) { model.purge(t) }
    }
}

/** Trash entries carry no kind, so guess one from the extension for the icon. */
private fun guessKind(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
    "jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "svg" -> "image"
    "pdf" -> "pdf"
    "mp4", "mkv", "mov", "webm" -> "video"
    "mp3", "flac", "wav", "m4a", "ogg", "opus" -> "audio"
    "xlsx", "xlsm", "xls", "ods" -> "sheet"
    "csv", "tsv" -> "csv"
    "doc", "docx", "odt", "rtf" -> "doc"
    "ppt", "pptx", "odp" -> "slides"
    "zip", "tar", "gz", "tgz", "7z", "rar" -> "archive"
    "txt", "md", "json", "yml", "yaml", "log" -> "text"
    else -> "file"
}

// ─── versions ────────────────────────────────────────────────────────────────

class VersionsModel(app: AppContainer, snacks: Snacks, val entry: Entry) : ScreenModel(app, snacks) {
    var versions by mutableStateOf<List<Version>?>(null)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    init { load() }

    fun load() = scope.launch {
        error = null
        try { versions = api.versions(entry.path).sortedByDescending { it.time } } catch (e: Exception) { error = describe(e) }
    }

    /** Restoring is itself a change: the current file becomes a version too, so it can be undone. */
    fun restore(v: Version) = run("Couldn't restore") {
        api.restoreVersion(entry.path, v.id)
        snacks.show("Restored the version from ${Format.dateTime(parseTime(v.time))}")
        load()
    }
}

/** Earlier copies Strata kept each time it replaced this file. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VersionsScreen(route: Route, entry: Entry) {
    val ui = LocalUi.current
    val p = LocalPalette.current
    val model = ui.nav.model(route) { VersionsModel(ui.app, ui.snacks, entry) }
    var pending by remember { mutableStateOf<Version?>(null) }
    var confirm by remember { mutableStateOf<Version?>(null) }
    val save = rememberLauncherForActivityResult(SaveDocument()) { uri ->
        val v = pending ?: return@rememberLauncherForActivityResult
        pending = null
        if (uri != null) {
            ui.app.transfers.download(entry.name, entry.path, ui.app.session.api.versionUrl(entry.path, v.id), uri, v.size, resumable = true)
            ui.snacks.show("Saving to your device. Progress is in Transfers.")
        }
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Column { Text("Version history"); Text(entry.name, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.MiddleEllipsis) } },
                navigationIcon = { IconButton(onClick = { ui.nav.pop() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
    ) { pad ->
        val list = model.versions
        when {
            model.error != null -> ErrorState(model.error!!, onRetry = { model.load() }, modifier = Modifier.padding(pad))
            list == null -> Loading(Modifier.padding(pad))
            list.isEmpty() -> EmptyState(Icons.Outlined.History, "No earlier versions", "Strata keeps a copy each time it replaces this file.", Modifier.padding(pad))
            else -> LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = barPadding()) {
                item {
                    Text(
                        "Earlier copies are kept each time Strata replaces this file (the last 20, for up to 90 days).",
                        style = MaterialTheme.typography.bodySmall, color = p.inkDim, modifier = Modifier.padding(16.dp),
                    )
                }
                items(list, key = { it.id }) { v ->
                    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(Format.dateTime(parseTime(v.time)))
                            Text(Format.bytes(v.size), style = MaterialTheme.typography.bodySmall, color = p.inkDim)
                        }
                        IconButton(onClick = { pending = v; save.launch(entry.name to mimeOf(entry.name)) }) { Icon(Icons.Outlined.FileDownload, "Save this version") }
                        TextButton(onClick = { confirm = v }) { Text("Restore") }
                    }
                }
            }
        }
    }
    confirm?.let { v ->
        ConfirmDialog(
            "Restore this version?",
            "${entry.name} goes back to how it was on ${Format.dateTime(parseTime(v.time))}. The current file is kept as a version, so you can undo this.",
            "Restore", onDismiss = { confirm = null },
        ) { model.restore(v) }
    }
}
