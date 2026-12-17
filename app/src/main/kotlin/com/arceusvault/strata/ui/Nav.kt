package com.arceusvault.strata.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.arceusvault.strata.AppContainer
import com.arceusvault.strata.data.ApiException
import com.arceusvault.strata.data.Entry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import java.io.IOException

/** Every place the app can show. Tabs keep their own back stack of these. */
sealed interface Screen {
    data class Folder(val path: String) : Screen
    data object Home : Screen
    data object Transfers : Screen
    data object Storage : Screen
    data object More : Screen
    data object Trash : Screen
    data object Settings : Screen
    /** Opens [entries][index]; swiping moves through the other viewable files of the folder. */
    data class Viewer(val entries: List<Entry>, val index: Int) : Screen
    data class TextEditor(val path: String) : Screen
    data class SheetEditor(val path: String) : Screen
    data class Versions(val entry: Entry) : Screen
    data class Search(val dir: String) : Screen
    data class Duplicates(val dir: String) : Screen

    /** Viewers and editors use the whole screen, without the tab bar. */
    val fullScreen: Boolean get() = this is Viewer || this is TextEditor || this is SheetEditor
}

enum class Tab(val root: Screen, val label: String) {
    FILES(Screen.Folder("."), "Files"),
    HOME(Screen.Home, "Recent"),
    TRANSFERS(Screen.Transfers, "Transfers"),
    STORAGE(Screen.Storage, "Storage"),
    MORE(Screen.More, "More"),
}

/** A screen on a stack, with the id its state holder is stored under. */
data class Route(val screen: Screen, val id: Long)

/**
 * Tab-aware back stacks. Each route owns at most one [ScreenModel], created on first use and
 * closed (its coroutines cancelled) when the route leaves the stack.
 */
class Navigator {
    private var nextId = 0L
    private val stacks = Tab.entries.associateWith { mutableStateListOf(Route(it.root, nextId++)) }
    private val models = mutableMapOf<Long, ScreenModel>()

    var tab by mutableStateOf(Tab.FILES)
        private set

    val current: Route get() = stacks.getValue(tab).last()
    val depth: Int get() = stacks.getValue(tab).size

    fun push(screen: Screen) {
        stacks.getValue(tab).add(Route(screen, nextId++))
    }

    /** Replaces the top route, e.g. moving to a sibling folder from a breadcrumb. */
    fun replace(screen: Screen) {
        val s = stacks.getValue(tab)
        close(s.removeAt(s.lastIndex))
        s.add(Route(screen, nextId++))
    }

    /** Pops back to the nearest route matching [match], or pushes [screen] if there is none. */
    fun popToOrPush(screen: Screen, match: (Screen) -> Boolean) {
        val s = stacks.getValue(tab)
        val i = s.indexOfLast { match(it.screen) }
        if (i < 0) { push(screen); return }
        while (s.lastIndex > i) close(s.removeAt(s.lastIndex))
        if (s.last().screen != screen) replace(screen)
    }

    /** Returns false when already at a tab root (the system then handles back). */
    fun pop(): Boolean {
        val s = stacks.getValue(tab)
        if (s.size > 1) {
            close(s.removeAt(s.lastIndex))
            return true
        }
        if (tab != Tab.FILES) {
            tab = Tab.FILES
            return true
        }
        return false
    }

    /** Selecting the current tab again goes back to its root. */
    fun select(t: Tab) {
        if (t == tab) {
            val s = stacks.getValue(t)
            while (s.size > 1) close(s.removeAt(s.lastIndex))
        }
        tab = t
    }

    /** Opens a folder in the Files tab from anywhere (favorites, search, storage). */
    fun openFolder(path: String) {
        tab = Tab.FILES
        val s = stacks.getValue(Tab.FILES)
        while (s.size > 1) close(s.removeAt(s.lastIndex))
        if (path != ".") push(Screen.Folder(path))
    }

    @Suppress("UNCHECKED_CAST")
    fun <T : ScreenModel> model(route: Route, create: () -> T): T = models.getOrPut(route.id, create) as T

    /** Drops every stack and model (sign-out, lock with a server change). */
    fun reset() {
        models.values.forEach { it.close() }
        models.clear()
        stacks.forEach { (t, s) -> s.clear(); s.add(Route(t.root, nextId++)) }
        tab = Tab.FILES
    }

    private fun close(r: Route) {
        models.remove(r.id)?.close()
    }
}

/** A short message at the bottom of the screen, with an optional action such as Undo. */
data class Snack(val message: String, val action: String? = null, val onAction: (() -> Unit)? = null)

/** App-wide snackbar queue, so any screen or model can report an outcome. */
class Snacks {
    private val flow = MutableSharedFlow<Snack>(extraBufferCapacity = 8)
    val events: SharedFlow<Snack> = flow
    fun show(s: Snack) { flow.tryEmit(s) }
    fun show(message: String) = show(Snack(message))
}

/**
 * State holder for one screen. Owns a coroutine scope that ends with the screen, and turns
 * failures into a snackbar or a sign-in prompt so screens don't repeat that handling.
 */
abstract class ScreenModel(protected val app: AppContainer, protected val snacks: Snacks) : AutoCloseable {
    protected val scope: CoroutineScope = MainScope()

    protected val api get() = app.session.api

    /** Runs [block]; a 401/428 sends the user to sign in, other errors show [failure] plus the reason. */
    protected fun run(failure: String? = null, block: suspend CoroutineScope.() -> Unit): Job = scope.launch {
        try {
            block()
        } catch (e: ApiException) {
            if (e.signedOut) app.session.signedOut(e.status == 428)
            else snacks.show(listOfNotNull(failure, e.message).joinToString(": "))
        } catch (e: IOException) {
            snacks.show(listOfNotNull(failure, e.message ?: "Network error").joinToString(": "))
        }
    }

    /** Maps a load failure to a message for an error state, handling sign-out the same way. */
    protected fun describe(e: Throwable): String {
        if (e is ApiException && e.signedOut) app.session.signedOut(e.status == 428)
        return e.message ?: "Couldn't reach Strata"
    }

    override fun close() = scope.cancel()
}
