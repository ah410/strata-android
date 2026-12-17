package com.arceusvault.strata.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.ImageLoader
import coil3.compose.AsyncImage
import com.arceusvault.strata.data.Entry
import com.arceusvault.strata.data.Kind
import com.arceusvault.strata.data.Preview
import com.arceusvault.strata.ui.theme.LocalPalette
import com.arceusvault.strata.ui.theme.PlexMono
import okhttp3.HttpUrl

/**
 * What a file list needs from the server, passed down so rows stay previewable without a server.
 * [thumb] is null for files without a thumbnail; [peek] loads a document's text preview.
 */
class FileArt(
    val imageLoader: ImageLoader?,
    val thumb: (Entry, Boolean) -> HttpUrl?,
    val peek: suspend (Entry) -> Preview?,
    val docPreviews: Boolean,
)

val LocalFileArt = staticCompositionLocalOf<FileArt?> { null }

private val THUMBED = Regex("""\.(jpe?g|png|gif|webp|bmp)$""", RegexOption.IGNORE_CASE)

// Same list as the web UI's DocPreview, minus PDF: a PDF peek would download the whole file.
private val PEEKABLE = Regex(
    """\.(docx?|odt|rtf|pptx|xlsx|xlsm|csv|tsv|txt|md|log|json|ya?ml|toml|ini|conf|sh|go|js|ts|tsx|jsx|py|java|kt|rs|c|h|cpp|sql|html|css|xml)$""",
    RegexOption.IGNORE_CASE,
)

fun hasThumb(e: Entry) = !e.isDir && THUMBED.containsMatchIn(e.name)

/** One line in list view: badge or thumbnail, name, size and date, a menu button. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FileRow(
    entry: Entry,
    selected: Boolean,
    favorite: Boolean,
    selecting: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onMenu: () -> Unit,
    subtitle: String? = null,
    /** Lists without a full actions menu put "Show in folder" here instead. */
    menuIcon: androidx.compose.ui.graphics.vector.ImageVector = Icons.Outlined.MoreVert,
    menuLabel: String = "Actions for ${entry.name}",
) {
    val p = LocalPalette.current
    Row(
        Modifier
            .fillMaxWidth()
            .background(if (selected) p.selectBg else Color.Transparent)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Thumb(entry, Modifier.size(40.dp), large = false)
            if (selected) {
                Icon(
                    Icons.Filled.CheckCircle, null, tint = p.select,
                    modifier = Modifier.align(Alignment.BottomEnd).size(16.dp).background(p.bg, CircleShape),
                )
            }
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    entry.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1,
                    overflow = TextOverflow.MiddleEllipsis, modifier = Modifier.weight(1f, fill = false),
                )
                if (favorite) Icon(Icons.Filled.Star, "Favorite", tint = p.folder, modifier = Modifier.padding(start = 4.dp).size(14.dp))
            }
            val meta = subtitle ?: listOfNotNull(
                if (entry.isDir) null else Format.bytes(entry.size),
                Format.relative(entry.modifiedAt).ifEmpty { null },
            ).joinToString("  ·  ")
            if (meta.isNotEmpty()) Text(meta, style = MaterialTheme.typography.bodySmall, color = p.inkDim, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
        }
        if (!selecting) {
            IconButton(onClick = onMenu) { Icon(menuIcon, menuLabel, tint = p.inkDim) }
        }
    }
}

/** A grid card. [size] is the web UI's four steps (0 to 3). */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FileCard(
    entry: Entry,
    selected: Boolean,
    favorite: Boolean,
    size: Int,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val p = LocalPalette.current
    Column(
        Modifier
            .padding(4.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) p.selectBg else p.surface)
            .border(1.dp, if (selected) p.select else p.lineSoft, RoundedCornerShape(8.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(6.dp),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(5.dp)).background(p.raised), contentAlignment = Alignment.Center) {
            Thumb(entry, Modifier.fillMaxSize(), large = size >= 2, badgeScale = 0.4f, peeks = true)
            if (selected) {
                Icon(Icons.Filled.CheckCircle, null, tint = p.select, modifier = Modifier.align(Alignment.TopStart).padding(4.dp).size(20.dp).background(p.bg, CircleShape))
            }
            if (favorite) Icon(Icons.Filled.Star, "Favorite", tint = p.folder, modifier = Modifier.align(Alignment.TopEnd).padding(4.dp).size(16.dp))
        }
        Text(
            entry.name, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.MiddleEllipsis,
            modifier = Modifier.padding(top = 6.dp, start = 2.dp, end = 2.dp).heightIn(min = 32.dp),
        )
    }
}

/**
 * The art for a file: a server thumbnail for images, a text peek for documents when enabled,
 * otherwise the kind badge. Falls back to the badge whenever loading fails.
 */
@Composable
fun Thumb(entry: Entry, modifier: Modifier, large: Boolean, badgeScale: Float = 1f, peeks: Boolean = false) {
    val art = LocalFileArt.current
    var failed by remember(entry.path, entry.modified) { mutableStateOf(false) }
    val url = if (!failed && art?.imageLoader != null && hasThumb(entry)) art.thumb(entry, large) else null
    when {
        url != null -> AsyncImage(
            model = url.toString(),
            imageLoader = art!!.imageLoader!!,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            onError = { failed = true },
            modifier = modifier.clip(RoundedCornerShape(5.dp)),
        )
        !failed && peeks && art != null && art.docPreviews && !entry.isDir && PEEKABLE.containsMatchIn(entry.name) ->
            Peek(entry, art, modifier) { failed = true }
        else -> Box(modifier, contentAlignment = Alignment.Center) {
            if (badgeScale < 1f) {
                Icon(kindIcon(entry.type), null, tint = LocalPalette.current.kind(entry.type), modifier = Modifier.fillMaxSize(badgeScale))
            } else {
                KindBadge(entry.type, size = 40.dp)
            }
        }
    }
}

@Composable
private fun Peek(entry: Entry, art: FileArt, modifier: Modifier, onFail: () -> Unit) {
    val p = LocalPalette.current
    var preview by remember(entry.path, entry.modified) { mutableStateOf<Preview?>(null) }
    LaunchedEffect(entry.path, entry.modified) {
        preview = runCatching { art.peek(entry) }.getOrNull()
        if (preview == null) onFail()
    }
    val pv = preview ?: return Box(modifier)
    // A paper-white page regardless of theme, like a document thumbnail.
    Column(modifier.background(Color(0xFFFBFBF9)).padding(6.dp), verticalArrangement = Arrangement.spacedBy(1.dp)) {
        val ink = Color(0xFF2A2C2B)
        when (pv.type) {
            "table" -> pv.rows.take(10).forEach { row ->
                Row {
                    row.take(4).forEach { c ->
                        Text(c, fontSize = 5.sp, lineHeight = 6.sp, color = ink, maxLines = 1, modifier = Modifier.width(28.dp).padding(end = 2.dp))
                    }
                }
            }
            "doc", "slides" -> pv.blocks.take(12).forEach { b ->
                Text(
                    b.text, fontSize = if (b.heading) 7.sp else 5.sp, lineHeight = if (b.heading) 8.sp else 6.5.sp,
                    fontWeight = if (b.heading) FontWeight.SemiBold else FontWeight.Normal, color = ink, maxLines = 3,
                )
            }
            else -> pv.lines.take(18).forEach { l ->
                Text(l, fontSize = 5.sp, lineHeight = 6.sp, fontFamily = PlexMono, color = ink, maxLines = 1)
            }
        }
        if (pv.type == "slides" && pv.slides > 1) {
            Spacer(Modifier.weight(1f))
            Text("${pv.slides} slides", fontSize = 6.sp, color = p.inkFaint)
        }
    }
}

/** Per-kind colour helper for Canvas-free places. */
@Composable
fun kindColor(k: Kind): Color = LocalPalette.current.kind(k)
