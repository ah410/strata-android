package com.arceusvault.strata.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import com.arceusvault.strata.ui.components.Backdrop
import com.arceusvault.strata.ui.components.GlassSurface
import com.arceusvault.strata.ui.components.backdropSource
import com.arceusvault.strata.ui.components.rememberBackdrop
import com.arceusvault.strata.ui.theme.LocalPalette
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.PieChart
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.arceusvault.strata.AppContainer
import com.arceusvault.strata.data.AuthState
import com.arceusvault.strata.data.transfer.TransferState
import com.arceusvault.strata.ui.auth.CheckingScreen
import com.arceusvault.strata.ui.auth.ConnectScreen
import com.arceusvault.strata.ui.auth.LockScreen
import com.arceusvault.strata.ui.auth.SignInScreen
import com.arceusvault.strata.ui.auth.UnreachableScreen
import com.arceusvault.strata.ui.browser.BrowserScreen
import com.arceusvault.strata.ui.components.FileArt
import com.arceusvault.strata.ui.components.LocalFileArt
import com.arceusvault.strata.ui.editor.SheetEditorScreen
import com.arceusvault.strata.ui.editor.TextEditorScreen
import com.arceusvault.strata.ui.screens.DuplicatesScreen
import com.arceusvault.strata.ui.screens.HomeScreen
import com.arceusvault.strata.ui.screens.MoreScreen
import com.arceusvault.strata.ui.screens.SearchScreen
import com.arceusvault.strata.ui.screens.SettingsScreen
import com.arceusvault.strata.ui.screens.StorageScreen
import com.arceusvault.strata.ui.screens.TransfersScreen
import com.arceusvault.strata.ui.screens.TrashScreen
import com.arceusvault.strata.ui.screens.VersionsScreen
import com.arceusvault.strata.ui.viewer.ViewerScreen
import kotlinx.coroutines.launch

/** Asks the user to confirm it's them (strong biometric or device credential). */
fun interface Authenticator {
    suspend fun authenticate(title: String): Boolean
}

val LocalAuthenticator = staticCompositionLocalOf<Authenticator> { error("No authenticator") }

/** Picks the screen for the current [AuthState]; the file UI only exists once signed in and unlocked. */
@Composable
fun AppRoot(container: AppContainer) {
    val ui = remember { Ui(container) }
    val state by container.session.state.collectAsState()
    val prefs by container.settings.prefs.collectAsState()
    val scope = rememberCoroutineScope()

    // Transfers paused by a server restart continue once the user is back in.
    LaunchedEffect(state) { if (state == AuthState.Ready) container.transfers.resumeAfterSignIn() }

    CompositionLocalProvider(LocalUi provides ui) {
        AnimatedContent(state, contentKey = { it::class }, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "auth") { s ->
            when (s) {
                AuthState.NoServer -> ConnectScreen(container.session)
                AuthState.Locked -> LockScreen(container.session)
                AuthState.Checking -> CheckingScreen()
                AuthState.NeedsSetup, AuthState.SignedOut -> SignInScreen(
                    container.session, setup = s == AuthState.NeedsSetup, origin = prefs.origin.orEmpty().removeSuffix("/"),
                    onForget = { ui.nav.reset(); container.session.forgetServer() },
                )
                is AuthState.Unreachable -> UnreachableScreen(
                    s.message,
                    onRetry = { scope.launch { container.session.refresh() } },
                    onForget = { ui.nav.reset(); container.session.forgetServer() },
                )
                AuthState.Ready -> MainUi(ui)
            }
        }
    }
}

/** Screens under a floating glass tab bar (bottom on phones, start edge on tablets), plus the app-wide snackbar. */
@Composable
private fun MainUi(ui: Ui) {
    val context = LocalContext.current
    val app = ui.app
    val server by app.session.server.collectAsState()
    val prefs by app.settings.prefs.collectAsState()
    val transfers by app.transfers.items.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    val loader = remember(server) { server?.let { imageLoaderFor(context, it) } }
    val art = remember(server, prefs.docPreviews, loader) {
        server?.let { s -> FileArt(loader, { e, large -> s.api.thumbUrl(e, large) }, { e -> s.api.preview(e.path) }, prefs.docPreviews) }
    }

    LaunchedEffect(Unit) {
        ui.snacks.events.collect { s ->
            val r = snackbar.showSnackbar(s.message, s.action, withDismissAction = s.action == null, duration = if (s.action != null) SnackbarDuration.Long else SnackbarDuration.Short)
            if (r == SnackbarResult.ActionPerformed) s.onAction?.invoke()
        }
    }

    val nav = ui.nav
    BackHandler(enabled = nav.depth > 1 || nav.tab != Tab.FILES) { nav.pop() }
    val route = nav.current
    val running = transfers.count { it.state == TransferState.RUNNING || it.state == TransferState.QUEUED }

    CompositionLocalProvider(LocalFileArt provides art) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            // The rail needs height too, so a phone in landscape keeps the bottom pill.
            val wide = maxWidth >= 600.dp && maxHeight >= 480.dp
            val showTabs = !route.screen.fullScreen && !ui.tabsHidden
            val backdrop = rememberBackdrop()
            // Phones draw lists to the bottom edge, under the glass; tablets shift the screen past the rail.
            val floating = showTabs && !wide
            val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            val clearance = if (floating) PaddingValues(bottom = navInset + PILL_SIZE + PILL_GAP + 8.dp) else PaddingValues()
            CompositionLocalProvider(LocalBarClearance provides clearance) {
                Box(
                    Modifier.fillMaxSize().backdropSource(backdrop)
                        .then(if (floating) Modifier.consumeWindowInsets(WindowInsets.navigationBars) else Modifier)
                        .padding(start = if (wide && showTabs) RAIL_WIDTH + PILL_GAP * 2 else 0.dp),
                ) { ScreenFor(route) }
            }

            val select: (Tab) -> Unit = { nav.select(it) }
            AnimatedVisibility(
                showTabs && !wide, Modifier.align(Alignment.BottomCenter),
                enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut(),
            ) {
                TabPill(
                    backdrop, vertical = false, nav.tab, running, select,
                    Modifier.navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = PILL_GAP)
                        .widthIn(max = 480.dp).fillMaxWidth().height(PILL_SIZE),
                )
            }
            AnimatedVisibility(
                showTabs && wide, Modifier.align(Alignment.CenterStart),
                enter = slideInHorizontally { -it } + fadeIn(), exit = slideOutHorizontally { -it } + fadeOut(),
            ) {
                TabPill(
                    backdrop, vertical = true, nav.tab, running, select,
                    Modifier.systemBarsPadding().padding(start = PILL_GAP).width(RAIL_WIDTH),
                )
            }
            SnackbarHost(
                snackbar,
                Modifier.align(Alignment.BottomCenter)
                    .then(if (floating) Modifier.padding(bottom = clearance.calculateBottomPadding()) else Modifier.navigationBarsPadding())
                    .padding(start = if (wide && showTabs) RAIL_WIDTH + PILL_GAP * 2 else 0.dp),
            )
        }
    }
}

private val PILL_SIZE = 64.dp
private val PILL_GAP = 12.dp
private val RAIL_WIDTH = 76.dp

/** The floating glass tab bar: a capsule along the bottom on phones, down the start edge on tablets. */
@Composable
private fun TabPill(backdrop: Backdrop, vertical: Boolean, current: Tab, running: Int, onSelect: (Tab) -> Unit, modifier: Modifier) {
    GlassSurface(backdrop, RoundedCornerShape(percent = 50), modifier.selectableGroup()) {
        if (vertical) Column(Modifier.padding(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Tab.entries.forEach { t -> TabItem(t, t == current, running, Modifier.fillMaxWidth().height(60.dp)) { onSelect(t) } }
        } else Row(Modifier.fillMaxSize().padding(6.dp)) {
            Tab.entries.forEach { t -> TabItem(t, t == current, running, Modifier.weight(1f).fillMaxHeight()) { onSelect(t) } }
        }
    }
}

@Composable
private fun TabItem(t: Tab, selected: Boolean, running: Int, modifier: Modifier, onClick: () -> Unit) {
    val p = LocalPalette.current
    val bg by animateColorAsState(if (selected) p.select.copy(alpha = if (p.dark) 0.2f else 0.14f) else Color.Transparent, label = "tab")
    val fg by animateColorAsState(if (selected) p.select else p.inkDim, label = "tabInk")
    Column(
        modifier.clip(RoundedCornerShape(percent = 50)).background(bg)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        CompositionLocalProvider(LocalContentColor provides fg) {
            TabIcon(t, if (t == Tab.TRANSFERS) running else 0)
            Text(t.label, style = MaterialTheme.typography.labelSmall, maxLines = 1, color = fg)
        }
    }
}

@Composable
private fun TabIcon(t: Tab, badge: Int) {
    val icon: ImageVector = when (t) {
        Tab.FILES -> Icons.Outlined.Folder
        Tab.HOME -> Icons.Outlined.History
        Tab.TRANSFERS -> Icons.Outlined.SwapVert
        Tab.STORAGE -> Icons.Outlined.PieChart
        Tab.MORE -> Icons.Outlined.MoreHoriz
    }
    if (badge > 0) BadgedBox(badge = { Badge { Text("$badge") } }) { Icon(icon, null) } else Icon(icon, null)
}

@Composable
private fun ScreenFor(route: Route) {
    when (val s = route.screen) {
        is Screen.Folder -> BrowserScreen(route, s.path)
        Screen.Home -> HomeScreen(route)
        Screen.Transfers -> TransfersScreen()
        Screen.Storage -> StorageScreen(route)
        Screen.More -> MoreScreen()
        Screen.Trash -> TrashScreen(route)
        Screen.Settings -> SettingsScreen()
        is Screen.Viewer -> ViewerScreen(s.entries, s.index)
        is Screen.TextEditor -> TextEditorScreen(route, s.path)
        is Screen.SheetEditor -> SheetEditorScreen(route, s.path)
        is Screen.Versions -> VersionsScreen(route, s.entry)
        is Screen.Search -> SearchScreen(route, s.dir)
        is Screen.Duplicates -> DuplicatesScreen(route, s.dir)
    }
}
