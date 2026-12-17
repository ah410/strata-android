package com.arceusvault.strata.ui.viewer

import android.graphics.Bitmap
import androidx.annotation.OptIn
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.compose.PlayerSurface
import androidx.media3.ui.compose.SURFACE_TYPE_SURFACE_VIEW
import coil3.compose.AsyncImage
import com.arceusvault.strata.data.Entry
import com.arceusvault.strata.data.Kind
import com.arceusvault.strata.data.Preview
import com.arceusvault.strata.pdf.PdfClient
import com.arceusvault.strata.ui.LocalUi
import com.arceusvault.strata.ui.browser.FileOpsDialogs
import com.arceusvault.strata.ui.browser.rememberFileOps
import com.arceusvault.strata.ui.components.EmptyState
import com.arceusvault.strata.ui.components.ErrorState
import com.arceusvault.strata.ui.components.KindBadge
import com.arceusvault.strata.ui.components.Loading
import com.arceusvault.strata.ui.components.LocalFileArt
import com.arceusvault.strata.ui.theme.LocalPalette
import com.arceusvault.strata.ui.theme.PlexMono
import kotlinx.coroutines.delay
import java.io.File
import java.io.IOException

/** Full-screen viewer; swipe sideways through the other viewable files of the folder. */
@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ViewerScreen(entries: List<Entry>, start: Int) {
    val ui = LocalUi.current
    val ops = rememberFileOps()
    val pager = rememberPagerState(initialPage = start) { entries.size }
    val current = entries.getOrNull(pager.currentPage) ?: return
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(current.name, maxLines = 1, overflow = TextOverflow.MiddleEllipsis) },
                navigationIcon = { IconButton(onClick = { ui.nav.pop() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = {
                    IconButton(onClick = { ops.save(listOf(current)) }) { Icon(Icons.Outlined.FileDownload, "Save to device") }
                    IconButton(onClick = { ops.handOff = current }) { Icon(Icons.AutoMirrored.Outlined.OpenInNew, "Open in another app") }
                    IconButton(onClick = { ops.info = current }) { Icon(Icons.Outlined.Info, "Info") }
                },
            )
        },
    ) { pad ->
        HorizontalPager(pager, Modifier.padding(pad).fillMaxSize(), key = { entries[it].path }, beyondViewportPageCount = 0) { i ->
            val e = entries[i]
            // Media keeps playing only on the visible page.
            val visible = pager.currentPage == i
            when (e.type) {
                Kind.IMAGE -> ImagePage(e)
                Kind.PDF -> PdfPage(e)
                Kind.VIDEO, Kind.AUDIO -> if (visible) MediaPage(e) else Box(Modifier.fillMaxSize())
                Kind.DOC, Kind.SLIDES -> DocPage(e) { ops.handOff = e }
                else -> EmptyState(Icons.Outlined.VisibilityOff, "No preview for this file type", "Save it or open it in another app.")
            }
        }
    }
    FileOpsDialogs(ops)
}

// ─── images ──────────────────────────────────────────────────────────────────

/** Pinch to zoom, drag to pan, double-tap to toggle 2×. Coil downsamples to the screen size. */
@Composable
private fun ImagePage(e: Entry) {
    val ui = LocalUi.current
    val loader = LocalFileArt.current?.imageLoader ?: return Loading()
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    var failed by remember { mutableStateOf(false) }
    val state = rememberTransformableState { zoom, pan, _ ->
        scale = (scale * zoom).coerceIn(1f, 8f)
        offset = if (scale == 1f) androidx.compose.ui.geometry.Offset.Zero else offset + pan
    }
    if (failed) return EmptyState(Icons.Outlined.VisibilityOff, "This image can't be shown", "Save it or open it in another app.")
    AsyncImage(
        model = ui.app.session.api.rawUrl(e.path).toString(),
        imageLoader = loader,
        contentDescription = e.name,
        contentScale = ContentScale.Fit,
        onError = { failed = true },
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) { detectTapGestures(onDoubleTap = { scale = if (scale > 1f) 1f else 2f; offset = androidx.compose.ui.geometry.Offset.Zero }) }
            // Only claim gestures while zoomed, so swiping between pages still works at 1×.
            .transformable(state, canPan = { scale > 1f })
            .graphicsLayer { scaleX = scale; scaleY = scale; translationX = offset.x; translationY = offset.y },
    )
}

// ─── PDF ─────────────────────────────────────────────────────────────────────

/**
 * Downloads the PDF into the private viewer cache, then renders pages one at a time in the
 * isolated [com.arceusvault.strata.pdf.PdfRenderService].
 */
@Composable
private fun PdfPage(e: Entry) {
    val ui = LocalUi.current
    val context = LocalContext.current
    val client = remember { PdfClient(context) }
    var pages by remember { mutableStateOf<Int?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    DisposableEffect(Unit) { onDispose { client.close() } }
    LaunchedEffect(e.path) {
        try {
            val file: File = ui.app.localFiles.forViewing(ui.app.session.api, e.path)
            pages = client.open(file)
        } catch (x: Exception) {
            error = x.message ?: "This PDF can't be shown"
        }
    }
    when {
        error != null -> ErrorState(error!!, onRetry = null)
        pages == null -> Loading()
        else -> BoxWithConstraints(Modifier.fillMaxSize().background(LocalPalette.current.raised)) {
            val widthPx = with(LocalDensity.current) { maxWidth.toPx() }.toInt()
            LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(pages!!) { n -> PdfPageImage(client, n, widthPx) }
            }
        }
    }
}

@Composable
private fun PdfPageImage(client: PdfClient, page: Int, width: Int) {
    var bmp by remember { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(page, width) { bmp = runCatching { client.render(page, width) }.getOrNull() }
    val b = bmp
    if (b == null) {
        Box(Modifier.fillMaxWidth().aspectRatio(0.707f).background(Color.White))
    } else {
        Image(b.asImageBitmap(), "Page ${page + 1}", Modifier.fillMaxWidth().aspectRatio(b.width.toFloat() / b.height), contentScale = ContentScale.FillWidth)
    }
}

// ─── video and audio ─────────────────────────────────────────────────────────

/** Media3 streams through the server's pinned client, with Range requests for seeking. Nothing is cached to disk. */
@OptIn(UnstableApi::class)
@Composable
private fun MediaPage(e: Entry) {
    val ui = LocalUi.current
    val context = LocalContext.current
    val server = ui.app.session.server.value ?: return
    val player = remember(e.path) {
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(OkHttpDataSource.Factory(server.http)))
            .build()
            .apply {
                setMediaItem(MediaItem.fromUri(server.api.rawUrl(e.path).toString()))
                prepare()
                playWhenReady = true
            }
    }
    DisposableEffect(player) { onDispose { player.release() } }
    var playing by remember { mutableStateOf(true) }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var error by remember { mutableStateOf<String?>(null) }
    DisposableEffect(player) {
        val l = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
            override fun onPlayerError(err: androidx.media3.common.PlaybackException) { error = err.message ?: "Can't play this file" }
        }
        player.addListener(l)
        onDispose { player.removeListener(l) }
    }
    LaunchedEffect(player) {
        while (true) {
            position = player.currentPosition
            duration = player.duration.coerceAtLeast(0)
            delay(500)
        }
    }
    if (error != null) return ErrorState(error!!, onRetry = null)
    Column(Modifier.fillMaxSize().background(Color.Black)) {
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            if (e.type == Kind.VIDEO) {
                PlayerSurface(player, surfaceType = SURFACE_TYPE_SURFACE_VIEW, modifier = Modifier.fillMaxSize())
            } else {
                KindBadge(Kind.AUDIO, 96.dp)
            }
        }
        Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            FilledIconButton(onClick = { if (player.isPlaying) player.pause() else player.play() }) {
                Icon(if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (playing) "Pause" else "Play")
            }
            Slider(
                value = if (duration > 0) position.toFloat() / duration else 0f,
                onValueChange = { f -> if (duration > 0) { position = (f * duration).toLong(); player.seekTo(position) } },
                modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
            )
            Text("${clock(position)} / ${clock(duration)}", color = Color.White, fontFamily = PlexMono, style = MaterialTheme.typography.bodySmall)
        }
    }
}

private fun clock(ms: Long): String {
    val s = ms / 1000
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, (s % 3600) / 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}

// ─── documents ───────────────────────────────────────────────────────────────

/** Word, ODT, RTF and slides: the server's text extract, shown as plain text. Never a WebView. */
@Composable
private fun DocPage(e: Entry, onOpenElsewhere: () -> Unit) {
    val ui = LocalUi.current
    val p = LocalPalette.current
    var preview by remember { mutableStateOf<Preview?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var loaded by remember { mutableStateOf(false) }
    LaunchedEffect(e.path) {
        try { preview = ui.app.session.api.preview(e.path) } catch (x: IOException) { error = x.message }
        loaded = true
    }
    when {
        error != null -> ErrorState(error!!, onRetry = null)
        !loaded -> Loading()
        preview == null -> EmptyState(Icons.Outlined.VisibilityOff, "No preview for this file", "Open it in another app to read it.") {
            OutlinedButton(onClick = onOpenElsewhere) { Text("Open in another app") }
        }
        else -> Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                Modifier.widthIn(max = 720.dp).fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(Color(0xFFFBFBF9)).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val pv = preview!!
                val ink = Color(0xFF2A2C2B)
                pv.blocks.forEach { b ->
                    Text(
                        b.text, color = ink,
                        style = if (b.heading) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium,
                        fontWeight = if (b.heading) FontWeight.SemiBold else FontWeight.Normal,
                    )
                }
                pv.lines.forEach { Text(it, color = ink, fontFamily = PlexMono, style = MaterialTheme.typography.bodySmall) }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "A text preview: layout, images and formatting are left out." + if (preview!!.type == "slides") " ${preview!!.slides} slides." else "",
                style = MaterialTheme.typography.bodySmall, color = p.inkDim,
            )
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onOpenElsewhere) { Text("Open in another app") }
            Spacer(Modifier.size(24.dp))
        }
    }
}
