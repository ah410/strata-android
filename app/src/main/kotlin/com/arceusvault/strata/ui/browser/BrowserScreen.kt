package com.arceusvault.strata.ui.browser

import android.Manifest
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.DriveFileMove
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.FileCopy
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material.icons.outlined.ViewList
import androidx.compose.material.icons.outlined.DriveFolderUpload
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.arceusvault.strata.ui.LocalBarClearance
import com.arceusvault.strata.ui.barPadding
import com.arceusvault.strata.data.Entry
import com.arceusvault.strata.data.SortKey
import com.arceusvault.strata.data.ViewMode
import com.arceusvault.strata.data.transfer.UploadItem
import com.arceusvault.strata.ui.LocalUi
import com.arceusvault.strata.ui.Route
import com.arceusvault.strata.ui.Screen
import com.arceusvault.strata.ui.components.FrostedBottomSheet
import com.arceusvault.strata.ui.components.FrostedAlertDialog
import com.arceusvault.strata.ui.components.CapacityBar
import com.arceusvault.strata.ui.components.ConfirmDialog
import com.arceusvault.strata.ui.components.EmptyState
import com.arceusvault.strata.ui.components.ErrorState
import com.arceusvault.strata.ui.components.FileCard
import com.arceusvault.strata.ui.components.FileRow
import com.arceusvault.strata.ui.components.Format
import com.arceusvault.strata.ui.components.KindBadge
import com.arceusvault.strata.ui.components.Loading
import com.arceusvault.strata.ui.components.NameDialog
import com.arceusvault.strata.ui.components.Paths
import com.arceusvault.strata.ui.components.nameProblem
import com.arceusvault.strata.ui.theme.LocalPalette
import kotlinx.coroutines.launch

/** Minimum card widths for the four grid sizes, as in the web UI's CARD_SIZES. */
private val CARD_DP = listOf(104, 132, 176, 236)

/** One folder: list or grid, selection, actions, uploads and paste. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowserScreen(route: Route, path: String) {
    val ui = LocalUi.current
    val app = ui.app
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val model = ui.nav.model(route) { BrowserModel(app, ui.snacks, path, ui.clipboard).also { it.open = ui.nav::openFolder } }
    val prefs by app.settings.prefs.collectAsState()
    val clip by model.clip.collectAsState()
    val ops = rememberFileOps()

    LaunchedEffect(prefs.sort, prefs.sortDescending) { model.applySort(prefs) }

    var menuFor by remember { mutableStateOf<List<Entry>?>(null) }
    var renaming by remember { mutableStateOf<Entry?>(null) }
    var creatingFolder by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf<Pair<List<Entry>, Boolean>?>(null) } // entries, copy
    var askPermanent by remember { mutableStateOf<List<Entry>?>(null) }
    var addSheet by remember { mutableStateOf(false) }
    var pendingUpload by remember { mutableStateOf<List<UploadItem>?>(null) }
    var clashes by remember { mutableStateOf<Set<String>>(emptySet()) }

    // ─── uploads ─────────────────────────────────────────────────────────────

    val notifyPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    fun startUpload(items: List<UploadItem>) {
        if (items.isEmpty()) return
        if (Build.VERSION.SDK_INT >= 33) notifyPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        val taken = model.entries.map { it.name }.toSet()
        val clash = Pickers.topNames(items).intersect(taken)
        if (clash.isEmpty()) {
            app.transfers.upload(path, items)
            ui.snacks.show("Uploading ${plural(items.size, "file")}. Progress is in Transfers.")
        } else {
            pendingUpload = items; clashes = clash
        }
    }
    val pickFiles = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris: List<Uri> ->
        scope.launch { startUpload(Pickers.files(context, uris)) }
    }
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri != null) scope.launch {
            ui.snacks.show("Reading the folder…")
            startUpload(Pickers.tree(context, uri))
        }
    }

    val selecting = model.selection.isNotEmpty()
    BackHandler(enabled = selecting) { model.clearSelection() }
    // The selection bar takes the bottom edge, so the floating tabs step aside.
    LaunchedEffect(selecting) { ui.tabsHidden = selecting }
    DisposableEffect(Unit) { onDispose { ui.tabsHidden = false } }

    Scaffold(
        topBar = {
            if (selecting) {
                TopAppBar(
                    title = { Text("${model.selection.size} selected") },
                    navigationIcon = { IconButton(onClick = model::clearSelection) { Icon(Icons.Outlined.Close, "Clear selection") } },
                    actions = { IconButton(onClick = model::selectAll) { Icon(Icons.Outlined.SelectAll, "Select all") } },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = LocalPalette.current.selectBg),
                )
            } else {
                FolderBar(path, model, prefs.view, onToggleView = {
                    app.settings.update { it.copy(view = if (it.view == ViewMode.LIST) ViewMode.GRID else ViewMode.LIST) }
                })
            }
        },
        bottomBar = {
            if (selecting) SelectionBar(
                onSave = { ops.save(model.selected) },
                onMove = { picking = model.selected to false },
                onDelete = { model.delete(model.selected) { askPermanent = it } },
                onMore = { menuFor = model.selected },
            )
        },
        floatingActionButton = {
            if (!selecting) FloatingActionButton(
                onClick = { addSheet = true },
                modifier = Modifier.padding(bottom = LocalBarClearance.current.calculateBottomPadding()),
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) { Icon(Icons.Outlined.Add, "Add") }
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            Breadcrumbs(path) { target -> ui.nav.popToOrPush(Screen.Folder(target)) { it is Screen.Folder && it.path == target } }
            if (path == ".") model.usage?.let { u ->
                Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp).clickable { ui.nav.select(com.arceusvault.strata.ui.Tab.STORAGE) }) {
                    CapacityBar(u.used, u.total)
                    Text(
                        "${Format.bytes(u.used)} used of ${Format.bytes(u.total)}  ·  ${Format.bytes(u.free)} free",
                        style = MaterialTheme.typography.bodySmall, color = LocalPalette.current.inkDim, modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
            PullToRefreshBox(isRefreshing = model.refreshing, onRefresh = { model.load() }, modifier = Modifier.weight(1f)) {
                when (val s = model.state) {
                    FolderState.Loading -> Loading()
                    is FolderState.Failed -> ErrorState(s.message, onRetry = { model.load() })
                    is FolderState.Loaded -> if (s.entries.isEmpty()) {
                        EmptyState(Icons.Outlined.FolderOpen, "This folder is empty", "Tap + to upload files or create a folder.")
                    } else if (prefs.view == ViewMode.LIST) {
                        LazyColumn(Modifier.fillMaxSize(), contentPadding = barPadding(96.dp)) {
                            items(s.entries, key = { it.path }) { e ->
                                FileRow(
                                    e, selected = e.path in model.selection, favorite = e.path in model.favorites, selecting = selecting,
                                    onClick = { if (selecting) model.toggle(e) else ops.open(e, s.entries) },
                                    onLongClick = { model.toggle(e) },
                                    onMenu = { menuFor = listOf(e) },
                                )
                            }
                        }
                    } else {
                        LazyVerticalGrid(
                            GridCells.Adaptive(CARD_DP[prefs.gridSize.coerceIn(0, 3)].dp),
                            Modifier.fillMaxSize().padding(horizontal = 8.dp),
                            contentPadding = barPadding(96.dp),
                        ) {
                            items(s.entries, key = { it.path }) { e ->
                                FileCard(
                                    e, selected = e.path in model.selection, favorite = e.path in model.favorites, size = prefs.gridSize,
                                    onClick = { if (selecting) model.toggle(e) else ops.open(e, s.entries) },
                                    onLongClick = { if (selecting) model.toggle(e) else menuFor = listOf(e) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // ─── sheets and dialogs ──────────────────────────────────────────────────

    if (addSheet) {
        FrostedBottomSheet(onDismissRequest = { addSheet = false }) {
            Column(Modifier.navigationBarsPadding().padding(bottom = 12.dp)) {
                SheetAction(Icons.Outlined.UploadFile, "Upload files") { addSheet = false; pickFiles.launch(arrayOf("*/*")) }
                SheetAction(Icons.Outlined.DriveFolderUpload, "Upload a folder") { addSheet = false; pickFolder.launch(null) }
                SheetAction(Icons.Outlined.CreateNewFolder, "New folder") { addSheet = false; creatingFolder = true }
                clip?.let { c ->
                    SheetAction(Icons.Outlined.ContentPaste, "Paste ${plural(c.paths.size, "item")} here") { addSheet = false; model.paste() }
                }
            }
        }
    }

    menuFor?.let { targets ->
        ActionsSheet(
            targets = targets,
            favorite = targets.singleOrNull()?.path in model.favorites,
            favoritesEnabled = model.favoritesEnabled,
            onDismiss = { menuFor = null },
            onAction = { a ->
                menuFor = null
                val one = targets.first()
                when (a) {
                    Action.OPEN -> ops.open(one, model.entries)
                    Action.OPEN_ELSEWHERE -> ops.handOff = one
                    Action.SAVE -> ops.save(targets)
                    Action.RENAME -> renaming = one
                    Action.MOVE -> picking = targets to false
                    Action.COPY_TO -> picking = targets to true
                    Action.CUT -> model.cut(targets, cut = true)
                    Action.COPY -> model.cut(targets, cut = false)
                    Action.FAVORITE -> model.setFavorite(one, true)
                    Action.UNFAVORITE -> model.setFavorite(one, false)
                    Action.COMPRESS -> model.compress(targets)
                    Action.EXTRACT -> model.extract(one)
                    Action.INFO -> ops.info = one
                    Action.VERSIONS -> ui.nav.push(Screen.Versions(one))
                    Action.DELETE -> model.delete(targets) { askPermanent = it }
                }
            },
        )
    }

    renaming?.let { e ->
        NameDialog("Rename", e.name, "Rename", onDismiss = { renaming = null }, validate = ::nameProblem) { model.rename(e, it) }
    }
    if (creatingFolder) {
        NameDialog("New folder", "", "Create", onDismiss = { creatingFolder = false }, validate = { n ->
            nameProblem(n) ?: if (model.entries.any { it.name == n }) "That name is taken" else null
        }) { model.mkdir(it) }
    }
    picking?.let { (targets, copy) ->
        FolderPicker(
            title = if (copy) "Copy to" else "Move to",
            confirm = if (copy) "Copy here" else "Move here",
            start = path,
            exclude = targets.filter { it.isDir }.map { it.path }.toSet(),
            onDismiss = { picking = null },
        ) { dest -> model.transfer(targets, dest, copy) }
    }
    askPermanent?.let { list ->
        ConfirmDialog(
            title = "Delete permanently?",
            body = "${if (list.size == 1) list[0].name else plural(list.size, "item")} can't go to the trash in this location. Deleting can't be undone.",
            confirm = "Delete", destructive = true,
            onDismiss = { askPermanent = null },
        ) { model.deletePermanently(list) }
    }
    pendingUpload?.let { items ->
        ClashDialog(clashes, onDismiss = { pendingUpload = null }) { choice ->
            val resolved = Pickers.resolve(items, model.entries.map { it.name }.toSet(), choice)
            if (resolved.isNotEmpty()) {
                app.transfers.upload(path, resolved)
                ui.snacks.show("Uploading ${plural(resolved.size, "file")}. Progress is in Transfers.")
            }
        }
    }
    FileOpsDialogs(ops)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FolderBar(path: String, model: BrowserModel, view: ViewMode, onToggleView: () -> Unit) {
    val ui = LocalUi.current
    val app = ui.app
    val prefs by app.settings.prefs.collectAsState()
    var sortMenu by remember { mutableStateOf(false) }
    var more by remember { mutableStateOf(false) }
    TopAppBar(
        title = { Text(Paths.name(path), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        navigationIcon = {
            if (ui.nav.depth > 1) IconButton(onClick = { ui.nav.pop() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
        },
        actions = {
            IconButton(onClick = { ui.nav.push(Screen.Search(path)) }) { Icon(Icons.Outlined.Search, "Search") }
            IconButton(onClick = onToggleView) {
                Icon(if (view == ViewMode.LIST) Icons.Outlined.GridView else Icons.Outlined.ViewList, if (view == ViewMode.LIST) "Grid view" else "List view")
            }
            Box {
                IconButton(onClick = { sortMenu = true }) { Icon(Icons.AutoMirrored.Outlined.Sort, "Sort") }
                DropdownMenu(sortMenu, onDismissRequest = { sortMenu = false }) {
                    SortKey.entries.forEach { k ->
                        DropdownMenuItem(
                            text = { Text(k.name.lowercase().replaceFirstChar { it.uppercase() } + if (prefs.sort == k) (if (prefs.sortDescending) "  ↓" else "  ↑") else "") },
                            onClick = {
                                app.settings.update { it.copy(sort = k, sortDescending = if (it.sort == k) !it.sortDescending else false) }
                                sortMenu = false
                            },
                        )
                    }
                }
            }
            Box {
                IconButton(onClick = { more = true }) { Icon(Icons.Outlined.MoreVert, "More options") }
                DropdownMenu(more, onDismissRequest = { more = false }) {
                    DropdownMenuItem(text = { Text("Select all") }, onClick = { more = false; model.selectAll() })
                    DropdownMenuItem(text = { Text("Refresh") }, onClick = { more = false; model.load() })
                    if (view == ViewMode.GRID) {
                        DropdownMenuItem(
                            text = { Text(if (prefs.docPreviews) "Hide document previews" else "Show document previews") },
                            onClick = { more = false; app.settings.update { it.copy(docPreviews = !it.docPreviews) } },
                        )
                        Column(Modifier.padding(horizontal = 16.dp).size(width = 200.dp, height = 64.dp)) {
                            Text("Card size", style = MaterialTheme.typography.labelMedium)
                            Slider(
                                value = prefs.gridSize.toFloat(), valueRange = 0f..3f, steps = 2,
                                onValueChange = { v -> app.settings.update { it.copy(gridSize = v.toInt()) } },
                            )
                        }
                    }
                }
            }
        },
    )
}

@Composable
private fun Breadcrumbs(path: String, onOpen: (String) -> Unit) {
    if (path == ".") return
    val p = LocalPalette.current
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Paths.crumbs(path).forEachIndexed { i, c ->
            if (i > 0) Text("/", color = p.inkFaint, modifier = Modifier.padding(horizontal = 2.dp))
            val last = c == path
            Text(
                Paths.name(c),
                style = MaterialTheme.typography.bodySmall,
                color = if (last) p.ink else p.inkDim,
                modifier = Modifier.clip(RoundedCornerShape(4.dp)).clickable(enabled = !last) { onOpen(c) }.padding(horizontal = 4.dp, vertical = 6.dp),
            )
        }
    }
}

@Composable
private fun SelectionBar(onSave: () -> Unit, onMove: () -> Unit, onDelete: () -> Unit, onMore: () -> Unit) {
    BottomAppBar {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            IconButton(onClick = onSave) { Icon(Icons.Outlined.FileDownload, "Save to device") }
            IconButton(onClick = onMove) { Icon(Icons.AutoMirrored.Outlined.DriveFileMove, "Move to") }
            IconButton(onClick = onDelete) { Icon(Icons.Outlined.Delete, "Delete") }
            IconButton(onClick = onMore) { Icon(Icons.Outlined.MoreVert, "More actions") }
        }
    }
}

enum class Action { OPEN, OPEN_ELSEWHERE, SAVE, RENAME, MOVE, COPY_TO, CUT, COPY, FAVORITE, UNFAVORITE, COMPRESS, EXTRACT, INFO, VERSIONS, DELETE }

/** The actions available for [targets], in the web UI's context-menu order. */
fun actionsFor(targets: List<Entry>, favorite: Boolean, favoritesEnabled: Boolean): List<Action> {
    val one = targets.singleOrNull()
    return buildList {
        if (one != null) {
            add(Action.OPEN)
            if (!one.isDir) add(Action.OPEN_ELSEWHERE)
        }
        add(Action.SAVE)
        if (one != null) add(Action.RENAME)
        add(Action.MOVE); add(Action.COPY_TO); add(Action.CUT); add(Action.COPY)
        if (one != null && favoritesEnabled) add(if (favorite) Action.UNFAVORITE else Action.FAVORITE)
        add(Action.COMPRESS)
        if (one != null && isArchive(one)) add(Action.EXTRACT)
        if (one != null) add(Action.INFO)
        if (one != null && !one.isDir) add(Action.VERSIONS)
        add(Action.DELETE)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActionsSheet(targets: List<Entry>, favorite: Boolean, favoritesEnabled: Boolean, onDismiss: () -> Unit, onAction: (Action) -> Unit) {
    val p = LocalPalette.current
    FrostedBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 12.dp)) {
            val one = targets.singleOrNull()
            Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                if (one != null) KindBadge(one.type, 36.dp)
                Text(
                    one?.name ?: plural(targets.size, "item"), style = MaterialTheme.typography.titleSmall,
                    maxLines = 1, overflow = TextOverflow.MiddleEllipsis, modifier = Modifier.padding(start = 12.dp),
                )
            }
            HorizontalDivider(color = p.lineSoft, modifier = Modifier.padding(vertical = 6.dp))
            actionsFor(targets, favorite, favoritesEnabled).forEach { a ->
                val (icon, label) = when (a) {
                    Action.OPEN -> (if (one?.isDir == true) Icons.Outlined.FolderOpen else Icons.Outlined.Visibility) to "Open"
                    Action.OPEN_ELSEWHERE -> Icons.AutoMirrored.Outlined.OpenInNew to "Open in another app"
                    Action.SAVE -> Icons.Outlined.FileDownload to if (one != null && !one.isDir) "Save to device" else "Save to device as zip"
                    Action.RENAME -> Icons.Outlined.DriveFileRenameOutline to "Rename"
                    Action.MOVE -> Icons.AutoMirrored.Outlined.DriveFileMove to "Move to…"
                    Action.COPY_TO -> Icons.Outlined.FileCopy to "Copy to…"
                    Action.CUT -> Icons.Outlined.ContentCut to "Cut"
                    Action.COPY -> Icons.Outlined.ContentCopy to "Copy"
                    Action.FAVORITE -> Icons.Outlined.StarBorder to "Add to favorites"
                    Action.UNFAVORITE -> Icons.Outlined.Star to "Remove from favorites"
                    Action.COMPRESS -> Icons.Outlined.FolderZip to "Compress to zip"
                    Action.EXTRACT -> Icons.Outlined.Unarchive to "Extract here"
                    Action.INFO -> Icons.Outlined.Info to "Info"
                    Action.VERSIONS -> Icons.Outlined.History to "Version history"
                    Action.DELETE -> Icons.Outlined.Delete to "Move to trash"
                }
                SheetAction(icon, label, danger = a == Action.DELETE) { onAction(a) }
            }
        }
    }
}

@Composable
fun SheetAction(icon: ImageVector, label: String, danger: Boolean = false, onClick: () -> Unit) {
    val p = LocalPalette.current
    ListItem(
        headlineContent = { Text(label, color = if (danger) p.crit else p.ink) },
        leadingContent = { Icon(icon, null, tint = if (danger) p.crit else p.inkDim) },
        colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
        modifier = Modifier.clickable(onClick = onClick),
    )
}

@Composable
private fun ClashDialog(names: Set<String>, onDismiss: () -> Unit, onChoose: (Clash) -> Unit) {
    FrostedAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Already here") },
        text = {
            Text(
                (if (names.size == 1) "${names.first()} already exists in this folder." else "${names.size} items already exist in this folder.") +
                    " Replacing keeps the old version in Version history.",
            )
        },
        confirmButton = {
            Row {
                TextButton(onClick = { onChoose(Clash.SKIP); onDismiss() }) { Text("Skip") }
                TextButton(onClick = { onChoose(Clash.KEEP_BOTH); onDismiss() }) { Text("Keep both") }
                TextButton(onClick = { onChoose(Clash.REPLACE); onDismiss() }) { Text("Replace") }
            }
        },
    )
}
