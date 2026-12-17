package com.arceusvault.strata.ui.screens

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.arceusvault.strata.ui.barPadding
import com.arceusvault.strata.AppContainer
import com.arceusvault.strata.data.AppState
import com.arceusvault.strata.data.Entry
import com.arceusvault.strata.data.SearchResult
import com.arceusvault.strata.data.parseTime
import com.arceusvault.strata.ui.LocalUi
import com.arceusvault.strata.ui.Route
import com.arceusvault.strata.ui.ScreenModel
import com.arceusvault.strata.ui.Snacks
import com.arceusvault.strata.ui.browser.FileOpsDialogs
import com.arceusvault.strata.ui.browser.rememberFileOps
import com.arceusvault.strata.ui.components.EmptyState
import com.arceusvault.strata.ui.components.ErrorState
import com.arceusvault.strata.ui.components.FileRow
import com.arceusvault.strata.ui.components.Format
import com.arceusvault.strata.ui.components.Loading
import com.arceusvault.strata.ui.components.Paths
import com.arceusvault.strata.ui.components.SectionLabel
import com.arceusvault.strata.ui.theme.LocalPalette
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// ─── search ──────────────────────────────────────────────────────────────────

class SearchModel(app: AppContainer, snacks: Snacks, val dir: String) : ScreenModel(app, snacks) {
    var query by mutableStateOf("")
        private set
    var result by mutableStateOf<SearchResult?>(null)
        private set
    var searching by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    private var pending: Job? = null

    /** Searches as you type, after a short pause, like the web UI's Ctrl+K palette. */
    fun update(q: String) {
        query = q
        pending?.cancel()
        if (q.isBlank()) { result = null; return }
        pending = scope.launch {
            delay(250)
            searching = true; error = null
            try { result = api.search(dir, q.trim()) } catch (e: Exception) { error = describe(e) } finally { searching = false }
        }
    }
}

/** Finds files by name below [dir]; tapping a result opens it, the menu jumps to its folder. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(route: Route, dir: String) {
    val ui = LocalUi.current
    val model = ui.nav.model(route) { SearchModel(ui.app, ui.snacks, dir) }
    val ops = rememberFileOps()
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    OutlinedTextField(
                        value = model.query, onValueChange = model::update, singleLine = true,
                        placeholder = { Text("Search in ${Paths.name(dir)}") },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search, autoCorrectEnabled = false),
                        keyboardActions = KeyboardActions(onSearch = { model.update(model.query) }),
                        modifier = Modifier.fillMaxWidth().padding(end = 8.dp).focusRequester(focus),
                    )
                },
                navigationIcon = { IconButton(onClick = { ui.nav.pop() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
    ) { pad ->
        val r = model.result
        when {
            model.error != null -> ErrorState(model.error!!, onRetry = { model.update(model.query) }, modifier = Modifier.padding(pad))
            model.searching && r == null -> Loading(Modifier.padding(pad))
            r == null -> EmptyState(Icons.Outlined.FolderOpen, "Search by name", "Finds files and folders below ${Format.location(dir)}.", Modifier.padding(pad))
            r.entries.isEmpty() -> EmptyState(Icons.Outlined.SearchOff, "Nothing found", "No names below ${Format.location(dir)} match \"${model.query}\".", Modifier.padding(pad))
            else -> LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = barPadding()) {
                items(r.entries, key = { it.path }) { e ->
                    FileRow(
                        e, selected = false, favorite = false, selecting = false,
                        subtitle = Format.location(Paths.parent(e.path)),
                        onClick = { ops.open(e, r.entries) },
                        onLongClick = { ui.nav.openFolder(if (e.isDir) e.path else Paths.parent(e.path)) },
                        onMenu = { ui.nav.openFolder(if (e.isDir) e.path else Paths.parent(e.path)) },
                        menuIcon = Icons.Outlined.FolderOpen, menuLabel = "Show in folder",
                    )
                }
                if (r.truncated) item {
                    Text("Showing the first ${r.entries.size} matches. Type more to narrow it down.", style = MaterialTheme.typography.bodySmall,
                        color = LocalPalette.current.inkDim, modifier = Modifier.padding(16.dp))
                }
            }
        }
    }
    FileOpsDialogs(ops)
}

// ─── recent and favorites ────────────────────────────────────────────────────

class HomeModel(app: AppContainer, snacks: Snacks) : ScreenModel(app, snacks) {
    var state by mutableStateOf<AppState?>(null)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var refreshing by mutableStateOf(false)
        private set

    init { load() }

    fun load() = scope.launch {
        refreshing = state != null; error = null
        try { state = api.state() } catch (e: Exception) { error = describe(e) } finally { refreshing = false }
    }
}

/** Favorites and recently opened files, from Strata's config volume. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(route: Route) {
    val ui = LocalUi.current
    val model = ui.nav.model(route) { HomeModel(ui.app, ui.snacks) }
    val ops = rememberFileOps()
    LaunchedEffect(Unit) { model.load() }
    Scaffold(topBar = { TopAppBar(title = { Text("Recent") }) }) { pad ->
        val s = model.state
        PullToRefreshBox(isRefreshing = model.refreshing, onRefresh = { model.load() }, modifier = Modifier.padding(pad).fillMaxSize()) {
            when {
                model.error != null -> ErrorState(model.error!!, onRetry = { model.load() })
                s == null -> Loading()
                !s.enabled -> EmptyState(Icons.Outlined.History, "Not available on this server", "Strata needs a config volume to remember favorites and recent files.")
                s.favorites.isEmpty() && s.recent.isEmpty() -> EmptyState(Icons.Outlined.StarBorder, "Nothing here yet", "Files you open show up here, and so do favorites you add from a file's menu.")
                else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = barPadding()) {
                    if (s.favorites.isNotEmpty()) {
                        item { SectionLabel("Favorites") }
                        items(s.favorites, key = { "f:" + it.path }) { e -> Row(e, s.favorites, ops::open, ui.nav::openFolder) }
                    }
                    if (s.recent.isNotEmpty()) {
                        item { SectionLabel("Recent") }
                        val recent = s.recent.map { it.toEntry() }
                        items(s.recent, key = { "r:" + it.path }) { r ->
                            val e = r.toEntry()
                            FileRow(
                                e, selected = false, favorite = false, selecting = false,
                                subtitle = "${Format.location(Paths.parent(e.path))}  ·  opened ${Format.relative(parseTime(r.opened))}",
                                onClick = { ops.open(e, recent) }, onLongClick = {}, onMenu = { ui.nav.openFolder(Paths.parent(e.path)) },
                                menuIcon = Icons.Outlined.FolderOpen, menuLabel = "Show in folder",
                            )
                        }
                    }
                }
            }
        }
    }
    FileOpsDialogs(ops)
}

@Composable
private fun Row(e: Entry, all: List<Entry>, open: (Entry, List<Entry>) -> Unit, openFolder: (String) -> Unit) {
    FileRow(
        e, selected = false, favorite = true, selecting = false,
        subtitle = Format.location(Paths.parent(e.path)),
        onClick = { open(e, all) }, onLongClick = {}, onMenu = { openFolder(if (e.isDir) e.path else Paths.parent(e.path)) },
        menuIcon = Icons.Outlined.FolderOpen, menuLabel = "Show in folder",
    )
}
