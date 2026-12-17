package com.arceusvault.strata.ui.browser

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.arceusvault.strata.AppContainer
import com.arceusvault.strata.data.ApiException
import com.arceusvault.strata.data.Entry
import com.arceusvault.strata.data.Kind
import com.arceusvault.strata.data.Prefs
import com.arceusvault.strata.data.SortKey
import com.arceusvault.strata.data.Usage
import com.arceusvault.strata.ui.ScreenModel
import com.arceusvault.strata.ui.Snack
import com.arceusvault.strata.ui.Snacks
import com.arceusvault.strata.ui.components.Paths
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/** Files cut or copied, waiting to be pasted. Shared across folders and tabs. */
data class Clip(val paths: List<String>, val cut: Boolean)

class FileClipboard {
    private val _clip = MutableStateFlow<Clip?>(null)
    val clip: StateFlow<Clip?> = _clip.asStateFlow()
    fun set(c: Clip?) { _clip.value = c }
}

/** What a folder screen shows while loading, on failure and once loaded. */
sealed interface FolderState {
    data object Loading : FolderState
    data class Failed(val message: String) : FolderState
    data class Loaded(val entries: List<Entry>) : FolderState
}

/** Where tapping a file goes: matches the web UI, plus text previews for documents. */
enum class OpenWith { FOLDER, VIEWER, TEXT_EDITOR, SHEET_EDITOR, PREVIEW, DOWNLOAD }

fun openWith(e: Entry): OpenWith = when (e.type) {
    Kind.FOLDER -> OpenWith.FOLDER
    Kind.IMAGE, Kind.PDF, Kind.VIDEO, Kind.AUDIO -> OpenWith.VIEWER
    Kind.TEXT, Kind.CSV -> OpenWith.TEXT_EDITOR
    Kind.SHEET -> OpenWith.SHEET_EDITOR
    Kind.DOC, Kind.SLIDES -> OpenWith.PREVIEW
    Kind.ARCHIVE, Kind.FILE -> OpenWith.DOWNLOAD
}

/** Folders first, then by the chosen key; names compare naturally ("file2" before "file10"). */
fun sortEntries(list: List<Entry>, key: SortKey, descending: Boolean): List<Entry> {
    val byKey: Comparator<Entry> = when (key) {
        SortKey.NAME -> Comparator { a, b -> naturalCompare(a.name, b.name) }
        SortKey.MODIFIED -> compareBy<Entry> { it.modified }.thenComparator { a, b -> naturalCompare(a.name, b.name) }
        SortKey.SIZE -> compareBy<Entry> { it.size }.thenComparator { a, b -> naturalCompare(a.name, b.name) }
        SortKey.KIND -> compareBy<Entry> { it.kind }.thenComparator { a, b -> naturalCompare(a.name, b.name) }
    }
    val ordered = if (descending) byKey.reversed() else byKey
    return list.sortedWith(compareBy<Entry> { !it.isDir }.then(ordered))
}

/** Case-insensitive compare that treats digit runs as numbers. */
fun naturalCompare(a: String, b: String): Int {
    var i = 0
    var j = 0
    while (i < a.length && j < b.length) {
        val ca = a[i]
        val cb = b[j]
        if (ca.isDigit() && cb.isDigit()) {
            val si = i; val sj = j
            while (i < a.length && a[i].isDigit()) i++
            while (j < b.length && b[j].isDigit()) j++
            val na = a.substring(si, i).trimStart('0')
            val nb = b.substring(sj, j).trimStart('0')
            if (na.length != nb.length) return na.length - nb.length
            val c = na.compareTo(nb)
            if (c != 0) return c
        } else {
            val c = ca.lowercaseChar().compareTo(cb.lowercaseChar())
            if (c != 0) return c
            i++; j++
        }
    }
    return (a.length - i) - (b.length - j)
}

/** "name (copy).ext", "name (copy 2).ext"… as the web UI names pasted duplicates. */
fun freeCopyName(name: String, taken: Set<String>, isDir: Boolean): String {
    if (name !in taken) return name
    val dot = if (isDir) -1 else name.lastIndexOf('.')
    val stem = if (dot > 0) name.substring(0, dot) else name
    val ext = if (dot > 0) name.substring(dot) else ""
    var n = 1
    while (true) {
        val cand = "$stem (copy${if (n > 1) " $n" else ""})$ext"
        if (cand !in taken) return cand
        n++
    }
}

/** State and actions for one open folder. */
class BrowserModel(
    app: AppContainer,
    snacks: Snacks,
    val path: String,
    private val clipboard: FileClipboard,
) : ScreenModel(app, snacks) {
    var state by mutableStateOf<FolderState>(FolderState.Loading)
        private set
    var selection by mutableStateOf<Set<String>>(emptySet())
        private set
    var favorites by mutableStateOf<Set<String>>(emptySet())
        private set
    var favoritesEnabled by mutableStateOf(false)
        private set
    var usage by mutableStateOf<Usage?>(null)
        private set
    var refreshing by mutableStateOf(false)
        private set

    val clip get() = clipboard.clip

    private var raw: List<Entry> = emptyList()

    init {
        load()
        // An upload that lands in this folder (or below) shows up without a manual refresh.
        scope.launch { app.transfers.landed.drop(1).collect { load(quiet = true) } }
    }

    fun load(quiet: Boolean = false) {
        if (!quiet) refreshing = state is FolderState.Loaded
        scope.launch {
            try {
                raw = api.list(path).entries
                applySort(app.settings.prefs.value)
                runCatching { api.state() }.getOrNull()?.let { s ->
                    favoritesEnabled = s.enabled
                    favorites = s.favorites.map { it.path }.toSet()
                }
                if (path == ".") usage = runCatching { api.usage() }.getOrNull()
                selection = selection.filterTo(mutableSetOf()) { p -> raw.any { it.path == p } }
            } catch (e: Exception) {
                if (state !is FolderState.Loaded || e is ApiException) state = FolderState.Failed(describe(e))
            } finally {
                refreshing = false
            }
        }
    }

    fun applySort(p: Prefs) {
        state = FolderState.Loaded(sortEntries(raw, p.sort, p.sortDescending))
    }

    val entries: List<Entry> get() = (state as? FolderState.Loaded)?.entries.orEmpty()
    val selected: List<Entry> get() = entries.filter { it.path in selection }

    // ─── selection ───────────────────────────────────────────────────────────

    fun toggle(e: Entry) {
        selection = if (e.path in selection) selection - e.path else selection + e.path
    }

    fun selectAll() { selection = entries.map { it.path }.toSet() }
    fun clearSelection() { selection = emptySet() }

    // ─── actions ─────────────────────────────────────────────────────────────

    fun opened(e: Entry) = scope.launch { runCatching { api.touchRecent(e.path) } }

    fun mkdir(name: String) = run("Couldn't create the folder") {
        api.mkdir(Paths.join(path, name))
        snacks.show("Created $name")
        load(quiet = true)
    }

    fun rename(e: Entry, name: String) = run("Couldn't rename") {
        if (name == e.name) return@run
        api.move(e.path, Paths.join(Paths.parent(e.path), name))
        snacks.show("Renamed to $name")
        load(quiet = true)
    }

    /** Moves to the trash at once and offers Undo, like the web UI. Calls [askPermanent] for locations without a trash. */
    fun delete(targets: List<Entry>, askPermanent: (List<Entry>) -> Unit) = run {
        val ids = mutableListOf<String>()
        val noTrash = mutableListOf<Entry>()
        for (t in targets) {
            try {
                api.delete(t.path)?.let(ids::add)
            } catch (e: ApiException) {
                if (e.status == 409) noTrash += t else if (e.signedOut) throw e else snacks.show("${t.name}: ${e.message}")
            }
        }
        clearSelection()
        load(quiet = true)
        if (ids.isNotEmpty()) {
            snacks.show(Snack("Moved ${plural(ids.size, "item")} to trash", "Undo") {
                run("Couldn't restore") {
                    ids.forEach { runCatching { api.restore(it) } }
                    snacks.show("Restored")
                    load(quiet = true)
                }
            })
        }
        if (noTrash.isNotEmpty()) askPermanent(noTrash)
    }

    fun deletePermanently(targets: List<Entry>) = run("Couldn't delete") {
        targets.forEach { api.delete(it.path, permanent = true) }
        snacks.show("Deleted ${plural(targets.size, "item")}")
        load(quiet = true)
    }

    /** Move or copy into [dest], keeping names. Stops a folder from going into itself. */
    fun transfer(targets: List<Entry>, dest: String, copy: Boolean) = run {
        var ok = 0
        for (t in targets) {
            if (!copy && Paths.parent(t.path) == dest) continue
            if (t.isDir && Paths.isWithin(dest, t.path)) { snacks.show("${t.name}: can't go into itself"); continue }
            try {
                val to = Paths.join(dest, t.name)
                if (copy) api.copy(t.path, to) else api.move(t.path, to)
                ok++
            } catch (e: ApiException) {
                if (e.signedOut) throw e
                snacks.show("${t.name}: ${e.message}")
            }
        }
        clearSelection()
        if (ok > 0) snacks.show(Snack("${if (copy) "Copied" else "Moved"} ${plural(ok, "item")}", "Open") { open(dest) })
        load(quiet = true)
    }

    var open: (String) -> Unit = {}

    fun cut(targets: List<Entry>, cut: Boolean) {
        clipboard.set(Clip(targets.map { it.path }, cut))
        snacks.show("${plural(targets.size, "item")} ${if (cut) "cut" else "copied"}. Open a folder and paste.")
        clearSelection()
    }

    /** Pastes here; taken names get " (copy)" like the web UI. */
    fun paste() = run {
        val c = clipboard.clip.value ?: return@run
        val taken = entries.map { it.name }.toMutableSet()
        var ok = 0
        for (p in c.paths) {
            if (c.cut && Paths.parent(p) == path) continue
            if (Paths.isWithin(path, p)) { snacks.show("${Paths.name(p)}: can't go into itself"); continue }
            val isDir = runCatching { api.info(p).isDir }.getOrDefault(false)
            val name = freeCopyName(Paths.name(p), taken, isDir)
            try {
                if (c.cut) api.move(p, Paths.join(path, name)) else api.copy(p, Paths.join(path, name))
                taken += name
                ok++
            } catch (e: ApiException) {
                if (e.signedOut) throw e
                snacks.show("${Paths.name(p)}: ${e.message}")
            }
        }
        if (c.cut) clipboard.set(null)
        if (ok > 0) snacks.show("Pasted ${plural(ok, "item")}")
        load(quiet = true)
    }

    fun setFavorite(e: Entry, on: Boolean) = run("Couldn't update favorites") {
        api.setFavorite(e.path, on)
        favorites = if (on) favorites + e.path else favorites - e.path
    }

    fun compress(targets: List<Entry>) = run("Couldn't start compressing") {
        val label = if (targets.size == 1) "Compressing ${targets[0].name}" else "Compressing ${plural(targets.size, "item")}"
        val id = api.compress(targets.map { it.path }, path)
        clearSelection()
        app.jobs.watch(id, label) { j ->
            if (j.state == "done") { snacks.show("Saved ${j.resultText?.substringAfterLast('/')}"); load(quiet = true) }
            else if (j.state == "failed") snacks.show("Compress failed: ${j.error}")
        }
    }

    fun extract(e: Entry) = run("Couldn't start extracting") {
        val id = api.extract(e.path)
        app.jobs.watch(id, "Extracting ${e.name}") { j ->
            val dest = j.resultText
            if (j.state == "done" && dest != null) {
                load(quiet = true)
                snacks.show(Snack("Extracted to ${Paths.name(dest)}", "Open") { open(dest) })
            } else if (j.state == "failed") snacks.show("Extract failed: ${j.error}")
        }
    }
}

fun plural(n: Int, word: String) = if (n == 1) "1 $word" else "$n ${word}s"
