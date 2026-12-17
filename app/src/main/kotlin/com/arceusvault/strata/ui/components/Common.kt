package com.arceusvault.strata.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.automirrored.outlined.TextSnippet
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Audiotrack
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Slideshow
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.arceusvault.strata.data.Kind
import com.arceusvault.strata.ui.theme.LocalPalette
import com.arceusvault.strata.ui.theme.PlexMono

/** The outline icon for a file kind. */
fun kindIcon(k: Kind): ImageVector = when (k) {
    Kind.FOLDER -> Icons.Outlined.Folder
    Kind.SHEET, Kind.CSV -> Icons.Outlined.TableChart
    Kind.IMAGE -> Icons.Outlined.Image
    Kind.PDF -> Icons.Outlined.PictureAsPdf
    Kind.VIDEO -> Icons.Outlined.Movie
    Kind.AUDIO -> Icons.Outlined.Audiotrack
    Kind.TEXT -> Icons.AutoMirrored.Outlined.TextSnippet
    Kind.ARCHIVE -> Icons.Outlined.Archive
    Kind.DOC -> Icons.Outlined.Description
    Kind.SLIDES -> Icons.Outlined.Slideshow
    Kind.FILE -> Icons.AutoMirrored.Outlined.InsertDriveFile
}

/** A kind icon on a faint tile of its own colour. */
@Composable
fun KindBadge(kind: Kind, size: Dp = 36.dp) {
    val c = LocalPalette.current.kind(kind)
    Box(
        Modifier.size(size).clip(RoundedCornerShape(6.dp)).background(c.copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(kindIcon(kind), contentDescription = null, tint = c, modifier = Modifier.size(size * 0.56f))
    }
}

/** Small uppercase section label, like the web UI's rail headings. */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        color = LocalPalette.current.inkFaint,
        modifier = modifier.padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

@Composable
fun Mono(text: String, modifier: Modifier = Modifier, dim: Boolean = true) {
    Text(
        text,
        fontFamily = PlexMono,
        style = MaterialTheme.typography.bodySmall,
        color = if (dim) LocalPalette.current.inkDim else LocalPalette.current.ink,
        modifier = modifier,
        maxLines = 1,
        overflow = TextOverflow.MiddleEllipsis,
    )
}

/** Used/total bar; amber from 80 %, red from 90 %, like Strata's capacity meter. */
@Composable
fun CapacityBar(used: Long, total: Long, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    val f = if (total > 0) (used.toFloat() / total).coerceIn(0f, 1f) else 0f
    val c = when {
        f >= 0.9f -> p.crit
        f >= 0.8f -> p.warn
        else -> p.ok
    }
    LinearProgressIndicator(
        progress = { f },
        modifier = modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
        color = c,
        trackColor = p.raised,
        strokeCap = StrokeCap.Round,
        gapSize = 0.dp,
        drawStopIndicator = {},
    )
}

@Composable
fun Loading(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
    }
}

/** Centered message for empty folders, no results and the like. */
@Composable
fun EmptyState(icon: ImageVector, title: String, body: String? = null, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    val p = LocalPalette.current
    Column(
        modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, null, tint = p.inkFaint, modifier = Modifier.size(40.dp))
        Spacer(Modifier.height(12.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        if (body != null) {
            Spacer(Modifier.height(6.dp))
            Text(body, style = MaterialTheme.typography.bodyMedium, color = p.inkDim, textAlign = TextAlign.Center)
        }
        if (action != null) {
            Spacer(Modifier.height(16.dp))
            action()
        }
    }
}

@Composable
fun ErrorState(message: String, onRetry: (() -> Unit)?, modifier: Modifier = Modifier) {
    EmptyState(Icons.Outlined.ErrorOutline, "Something went wrong", message, modifier) {
        if (onRetry != null) OutlinedButton(onClick = onRetry) { Text("Try again") }
    }
}

/** A thin red line of text for inline errors in forms and sheets. */
@Composable
fun InlineError(message: String?) {
    if (message == null) return
    Text(message, color = LocalPalette.current.crit, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
}

/** Yes/no dialog. [destructive] paints the confirm button red. */
@Composable
fun ConfirmDialog(
    title: String,
    body: String,
    confirm: String,
    destructive: Boolean = false,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    FrostedAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(body) },
        confirmButton = {
            TextButton(onClick = { onConfirm(); onDismiss() }) {
                Text(confirm, color = if (destructive) LocalPalette.current.crit else MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/**
 * One-field dialog for names. The part before the extension starts selected, so typing a new
 * name keeps ".pdf". [validate] returns an error message or null.
 */
@Composable
fun NameDialog(
    title: String,
    initial: String,
    confirm: String,
    onDismiss: () -> Unit,
    validate: (String) -> String? = { null },
    onConfirm: (String) -> Unit,
) {
    val dot = initial.lastIndexOf('.').takeIf { it > 0 } ?: initial.length
    var value by remember { mutableStateOf(TextFieldValue(initial, TextRange(0, dot))) }
    val focus = remember { FocusRequester() }
    val error = value.text.takeIf { it.isNotBlank() }?.let(validate)
    val ok = value.text.isNotBlank() && error == null
    FrostedAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    singleLine = true,
                    isError = error != null,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { if (ok) { onConfirm(value.text.trim()); onDismiss() } }),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
                InlineError(error)
            }
        },
        confirmButton = {
            TextButton(enabled = ok, onClick = { onConfirm(value.text.trim()); onDismiss() }) { Text(confirm) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
    LaunchedEffect(Unit) { focus.requestFocus() }
}

/** Server rules for a single name, checked before the request so the message is clearer. */
fun nameProblem(name: String): String? = when {
    name.contains('/') || name.contains('\\') -> "Names can't contain / or \\"
    name == "." || name == ".." -> "That name is reserved"
    name == ".strata" -> "That name is reserved for Strata"
    name.toByteArray().size > 255 -> "That name is too long"
    else -> null
}

/** A row of key/value lines, used in the info sheet and settings. */
@Composable
fun InfoLine(label: String, value: String, mono: Boolean = false) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.Top) {
        Text(label, color = p.inkDim, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(110.dp))
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            fontFamily = if (mono) PlexMono else null,
            modifier = Modifier.weight(1f),
        )
    }
}

val ScreenPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
