package com.arceusvault.strata.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.arceusvault.strata.ui.barPadding
import com.arceusvault.strata.AppContainer
import com.arceusvault.strata.data.DupeGroup
import com.arceusvault.strata.data.Job
import com.arceusvault.strata.data.Kind
import com.arceusvault.strata.data.SizeEntry
import com.arceusvault.strata.data.SizeReport
import com.arceusvault.strata.data.Usage
import com.arceusvault.strata.data.parseTime
import com.arceusvault.strata.ui.LocalUi
import com.arceusvault.strata.ui.Route
import com.arceusvault.strata.ui.Screen
import com.arceusvault.strata.ui.ScreenModel
import com.arceusvault.strata.ui.Snacks
import com.arceusvault.strata.ui.browser.plural
import com.arceusvault.strata.ui.components.CapacityBar
import com.arceusvault.strata.ui.components.EmptyState
import com.arceusvault.strata.ui.components.ErrorState
import com.arceusvault.strata.ui.components.Format
import com.arceusvault.strata.ui.components.KindBadge
import com.arceusvault.strata.ui.components.Loading
import com.arceusvault.strata.ui.components.Mono
import com.arceusvault.strata.ui.components.Paths
import com.arceusvault.strata.ui.components.SectionLabel
import com.arceusvault.strata.ui.theme.LocalPalette
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.builtins.ListSerializer

// ─── storage dashboard ───────────────────────────────────────────────────────

class StorageModel(app: AppContainer, snacks: Snacks) : ScreenModel(app, snacks) {
    var path by mutableStateOf(".")
        private set
    var report by mutableStateOf<SizeReport?>(null)
        private set
    var usage by mutableStateOf<Usage?>(null)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    init { load() }

    fun open(p: String) { path = p; report = null; load() }

    /** Polls while Strata scans, like the web dashboard: fast at first, slower on a rescan. */
    fun load(rescan: Boolean = false) = scope.launch {
        error = null
        try {
            usage = api.usage()
            var r = api.usageTree(path, rescan)
            report = r
            while (r.scanning) {
                delay(if (r.ready) 2500 else 800)
                r = api.usageTree(path)
                report = r
            }
        } catch (e: Exception) {
            error = describe(e)
        }
    }
}

/** What fills the pool: folders by size, largest files, file kinds, trash and versions. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StorageScreen(route: Route) {
    val ui = LocalUi.current
    val p = LocalPalette.current
    val model = ui.nav.model(route) { StorageModel(ui.app, ui.snacks) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Storage") },
                navigationIcon = {
                    if (model.path != ".") IconButton(onClick = { model.open(Paths.parent(model.path)) }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Up") }
                },
                actions = {
                    IconButton(onClick = { model.load(rescan = true) }, enabled = model.report?.scanning != true) { Icon(Icons.Outlined.Refresh, "Rescan") }
                },
            )
        },
    ) { pad ->
        val r = model.report
        when {
            model.error != null -> ErrorState(model.error!!, onRetry = { model.load() }, modifier = Modifier.padding(pad))
            r == null -> Loading(Modifier.padding(pad))
            !r.ready -> Column(Modifier.padding(pad).fillMaxSize().padding(24.dp), verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center) {
                Text("Adding up every file", style = MaterialTheme.typography.titleMedium)
                Text("Scanning… ${"%,d".format(r.seen)} items. This can take a few minutes on a large share; you can leave and come back.", color = p.inkDim)
                LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 16.dp))
            }
            else -> LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = barPadding()) {
                item {
                    Column(Modifier.padding(16.dp)) {
                        model.usage?.let { u ->
                            CapacityBar(u.used, u.total)
                            Text("${Format.bytes(u.used)} used of ${Format.bytes(u.total)}  ·  ${Format.bytes(u.free)} free", style = MaterialTheme.typography.bodySmall, color = p.inkDim, modifier = Modifier.padding(top = 6.dp))
                        }
                        Spacer(Modifier.height(12.dp))
                        Mono(Format.location(r.path))
                        Text("${Format.bytes(r.size)} in ${"%,d".format(r.files)} files", style = MaterialTheme.typography.titleMedium)
                        Text(
                            (if (r.scanning) "Rescanning…" else "Scanned ${Format.relative(parseTime(r.scanned))}") +
                                "  ·  Trash ${Format.bytes(r.trash)}  ·  Versions ${Format.bytes(r.versions)}",
                            style = MaterialTheme.typography.bodySmall, color = p.inkDim,
                        )
                        Spacer(Modifier.height(12.dp))
                        KindsBar(r.kinds)
                        Spacer(Modifier.height(12.dp))
                        OutlinedButton(onClick = { ui.nav.push(Screen.Duplicates(r.path)) }) {
                            Icon(Icons.Outlined.ContentCopy, null, Modifier.size(18.dp)); Text("  Find duplicates here")
                        }
                    }
                }
                if (r.children.isNotEmpty()) {
                    item { SectionLabel("In this folder") }
                    items(r.children, key = { "c:" + it.path }) { c -> SizeRow(c, r.size) { if (c.isDir) model.open(c.path) else ui.nav.openFolder(Paths.parent(c.path)) } }
                }
                if (r.largest.isNotEmpty()) {
                    item { SectionLabel("Largest files") }
                    items(r.largest, key = { "l:" + it.path }) { c -> SizeRow(c, r.size, showPath = true) { ui.nav.openFolder(Paths.parent(c.path)) } }
                }
            }
        }
    }
}

@Composable
private fun SizeRow(e: SizeEntry, parent: Long, showPath: Boolean = false, onClick: () -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        KindBadge(e.type, 32.dp)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(e.name, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
            if (showPath) Mono(Format.location(Paths.parent(e.path)))
            val f = if (parent > 0) (e.size.toFloat() / parent).coerceIn(0f, 1f) else 0f
            Box(Modifier.padding(top = 4.dp).fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(p.raised)) {
                Box(Modifier.fillMaxWidth(f).fillMaxHeight().background(p.kind(e.type)))
            }
        }
        Text(Format.bytes(e.size), style = MaterialTheme.typography.bodySmall, color = p.inkDim)
    }
}

/** Share-wide bytes per file kind as one stacked bar with a legend. */
@Composable
private fun KindsBar(kinds: Map<String, Long>) {
    val p = LocalPalette.current
    val total = kinds.values.sum().takeIf { it > 0 } ?: return
    val sorted = kinds.entries.sortedByDescending { it.value }
    Row(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp))) {
        sorted.forEach { (k, v) ->
            Box(Modifier.weight((v.toFloat() / total).coerceAtLeast(0.001f)).fillMaxHeight().background(p.kind(Kind.of(k, k == "folder"))))
        }
    }
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 6.dp)) {
        sorted.forEach { (k, v) ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(end = 12.dp)) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(p.kind(Kind.of(k, k == "folder"))))
                Text(" ${k.replaceFirstChar { it.uppercase() }} ${Format.bytes(v)}", style = MaterialTheme.typography.bodySmall, color = p.inkDim)
            }
        }
    }
}

// ─── duplicates ──────────────────────────────────────────────────────────────

class DuplicatesModel(app: AppContainer, snacks: Snacks, val dir: String) : ScreenModel(app, snacks) {
    var minSize by mutableStateOf(1L shl 20)
    var groups by mutableStateOf<List<DupeGroup>?>(null)
        private set
    var job by mutableStateOf<Job?>(null)
        private set

    fun start() = run("Couldn't start the search") {
        groups = null
        val id = api.duplicates(dir, minSize)
        while (true) {
            val j = api.job(id)
            job = j
            if (j.finished) {
                if (j.state == "done") groups = j.result?.let { app.json.decodeFromJsonElement(ListSerializer(DupeGroup.serializer()), it) }.orEmpty()
                else if (j.state == "failed") snacks.show("Duplicate search failed: ${j.error}")
                break
            }
            delay(700)
        }
    }

    /** Moves one copy to the trash (with Undo), keeping the others. */
    fun trash(path: String) = run("Couldn't delete") {
        val id = api.delete(path)
        groups = groups?.mapNotNull { g ->
            val rest = g.paths - path
            if (rest.size < 2) null else g.copy(paths = rest, wasted = g.size * (rest.size - 1))
        }
        if (id != null) snacks.show(com.arceusvault.strata.ui.Snack("Moved ${Paths.name(path)} to trash", "Undo") {
            run("Couldn't restore") { api.restore(id); snacks.show("Restored"); start() }
        })
    }
}

/** Identical files below a folder; keep one copy and send the rest to the trash. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DuplicatesScreen(route: Route, dir: String) {
    val ui = LocalUi.current
    val p = LocalPalette.current
    val model = ui.nav.model(route) { DuplicatesModel(ui.app, ui.snacks, dir) }
    val running = model.job?.finished == false
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Column { Text("Duplicates"); Mono(Format.location(dir)) } },
                navigationIcon = { IconButton(onClick = { ui.nav.pop() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
    ) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = barPadding()) {
            item {
                Column(Modifier.padding(16.dp)) {
                    Text("Files at least", style = MaterialTheme.typography.labelMedium, color = p.inkDim)
                    Row(Modifier.padding(vertical = 6.dp)) {
                        listOf(0L to "Any size", (1L shl 20) to "1 MB", (10L shl 20) to "10 MB", (100L shl 20) to "100 MB").forEach { (v, l) ->
                            FilterChip(selected = model.minSize == v, onClick = { model.minSize = v }, label = { Text(l) }, enabled = !running, modifier = Modifier.padding(end = 6.dp))
                        }
                    }
                    Button(onClick = { model.start() }, enabled = !running) { Text(if (model.groups == null) "Find duplicates" else "Search again") }
                    if (running) {
                        val f = model.job?.fraction
                        if (f != null) LinearProgressIndicator(progress = { f }, modifier = Modifier.fillMaxWidth().padding(top = 12.dp))
                        else LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 12.dp))
                        Text("Comparing file contents. Large shares take a while.", style = MaterialTheme.typography.bodySmall, color = p.inkDim)
                    }
                }
            }
            val g = model.groups
            if (g != null && g.isEmpty()) item { EmptyState(Icons.Outlined.TaskAlt, "No duplicates", "Every file here is unique.") }
            if (g != null && g.isNotEmpty()) {
                item { SectionLabel("${plural(g.size, "group")} · ${Format.bytes(g.sumOf { it.wasted })} reclaimable") }
                g.forEach { grp ->
                    item(key = grp.paths.first()) {
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp).clip(RoundedCornerShape(8.dp)).background(p.surface).padding(12.dp)) {
                            Text("${grp.paths.size} copies of ${Format.bytes(grp.size)}", style = MaterialTheme.typography.titleSmall)
                            grp.paths.forEach { path ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f).clickable { ui.nav.openFolder(Paths.parent(path)) }.padding(vertical = 6.dp)) {
                                        Text(Paths.name(path), maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                                        Mono(Format.location(Paths.parent(path)))
                                    }
                                    androidx.compose.material3.TextButton(onClick = { model.trash(path) }) { Text("Trash", color = p.crit) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
