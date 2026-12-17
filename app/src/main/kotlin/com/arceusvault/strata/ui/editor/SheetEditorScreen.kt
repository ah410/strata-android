package com.arceusvault.strata.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arceusvault.strata.AppContainer
import com.arceusvault.strata.data.ApiException
import com.arceusvault.strata.data.Cell
import com.arceusvault.strata.data.SheetEdit
import com.arceusvault.strata.data.SheetGrid
import com.arceusvault.strata.ui.LocalUi
import com.arceusvault.strata.ui.Route
import com.arceusvault.strata.ui.ScreenModel
import com.arceusvault.strata.ui.Snacks
import com.arceusvault.strata.ui.components.FrostedAlertDialog
import com.arceusvault.strata.ui.components.ErrorState
import com.arceusvault.strata.ui.components.Loading
import com.arceusvault.strata.ui.components.Paths
import com.arceusvault.strata.ui.theme.LocalPalette
import com.arceusvault.strata.ui.theme.PlexMono
import kotlinx.coroutines.launch

/** "A", "B", … "Z", "AA" for 1-based column numbers. */
fun columnName(col: Int): String {
    var n = col
    val sb = StringBuilder()
    while (n > 0) {
        val r = (n - 1) % 26
        sb.append('A' + r)
        n = (n - 1) / 26
    }
    return sb.reverse().toString()
}

/**
 * One workbook. Each cell edit is sent on its own: Strata recalculates the workbook (formulas stay
 * formulas) and returns the new grid, and a 409 means the file changed since it was loaded.
 */
class SheetModel(app: AppContainer, snacks: Snacks, val path: String) : ScreenModel(app, snacks) {
    var grid by mutableStateOf<SheetGrid?>(null)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var busy by mutableStateOf(false)
        private set
    var conflict by mutableStateOf(false)

    init { load(null) }

    fun load(sheet: String?) = scope.launch {
        error = null
        try { grid = api.readSheet(path, sheet) } catch (e: Exception) { error = describe(e) }
    }

    fun edit(ref: String, value: String) = run("Couldn't save") {
        val g = grid ?: return@run
        busy = true
        try {
            grid = api.writeSheet(path, g.active, g.version, listOf(SheetEdit(ref, value)))
        } catch (e: ApiException) {
            if (e.status == 409) conflict = true else throw e
        } finally {
            busy = false
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SheetEditorScreen(route: Route, path: String) {
    val ui = LocalUi.current
    val p = LocalPalette.current
    val model = ui.nav.model(route) { SheetModel(ui.app, ui.snacks, path) }
    var editing by remember { mutableStateOf<Pair<String, String>?>(null) } // ref, current text

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(Paths.name(path), maxLines = 1, overflow = TextOverflow.MiddleEllipsis) },
                navigationIcon = { IconButton(onClick = { ui.nav.pop() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
        bottomBar = {
            editing?.let { (ref, initial) ->
                CellEditor(ref, initial, onDone = { v -> editing = null; if (v != initial) model.edit(ref, v) }, onCancel = { editing = null })
            }
        },
    ) { pad ->
        val g = model.grid
        when {
            model.error != null -> ErrorState(model.error!!, onRetry = { model.load(null) }, modifier = Modifier.padding(pad))
            g == null -> Loading(Modifier.padding(pad))
            else -> Column(Modifier.padding(pad).fillMaxSize()) {
                if (g.sheets.size > 1) {
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp)) {
                        g.sheets.forEach { s ->
                            FilterChip(selected = s == g.active, onClick = { model.load(s) }, label = { Text(s) }, modifier = Modifier.padding(end = 6.dp))
                        }
                    }
                }
                if (g.truncated) Text("Large sheet: only the first part is shown.", color = p.warn, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 12.dp))
                Grid(g) { c, ref -> editing = ref to (c?.formula?.let { "=$it" } ?: c?.value.orEmpty()) }
            }
        }
    }

    if (model.conflict) {
        FrostedAlertDialog(
            onDismissRequest = { model.conflict = false },
            title = { Text("Changed on the server") },
            text = { Text("This workbook changed since you opened it. Reload it to continue editing.") },
            confirmButton = { TextButton(onClick = { model.conflict = false; model.load(model.grid?.active) }) { Text("Reload") } },
        )
    }
}

private val HEADER_W = 40.dp

@Composable
private fun Grid(g: SheetGrid, onTap: (Cell?, String) -> Unit) {
    val p = LocalPalette.current
    val cells = remember(g) { g.cells.associateBy { it.row to it.col } }
    // Hidden by merges: everything but each merge's top-left cell.
    val covered = remember(g) {
        g.merges.flatMap { m -> (m.row until m.row + m.rowSpan).flatMap { r -> (m.col until m.col + m.colSpan).map { c -> r to c } }.drop(1) }.toSet()
    }
    val cols = (g.maxCol + 2).coerceAtLeast(6)
    val rows = (g.maxRow + 10).coerceAtLeast(30)
    // Excel widths are in characters, heights in points.
    val widths = remember(g) {
        val w = g.columns.associate { it.index to it.width }
        (1..cols).map { c -> ((w[c] ?: 8.43) * 7.5).dp.coerceIn(36.dp, 320.dp) }
    }
    val heights = remember(g) { g.rows.associate { it.index to (it.height * 1.33).dp.coerceAtLeast(28.dp) } }
    val total = widths.fold(HEADER_W) { a, b -> a + b }
    val hScroll = rememberScrollState()

    Box(Modifier.fillMaxSize().horizontalScroll(hScroll)) {
        LazyColumn(Modifier.width(total).fillMaxSize()) {
            item {
                Row(Modifier.background(p.raised)) {
                    HeaderCell("", HEADER_W)
                    widths.forEachIndexed { i, w -> HeaderCell(columnName(i + 1), w) }
                }
            }
            items(rows) { i ->
                val r = i + 1
                Row(Modifier.height(heights[r] ?: 28.dp)) {
                    HeaderCell("$r", HEADER_W)
                    widths.forEachIndexed { ci, w ->
                        val c = ci + 1
                        val cell = cells[r to c]
                        val ref = "${columnName(c)}$r"
                        if ((r to c) in covered) {
                            Box(Modifier.width(w).fillMaxSize().background(p.surface))
                        } else {
                            DataCell(cell, w) { onTap(cell, ref) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HeaderCell(text: String, w: Dp) {
    val p = LocalPalette.current
    Box(Modifier.width(w).height(28.dp).border(0.5.dp, p.line).background(p.raised), contentAlignment = Alignment.Center) {
        Text(text, fontSize = 11.sp, color = p.inkDim)
    }
}

@Composable
private fun DataCell(cell: Cell?, w: Dp, onClick: () -> Unit) {
    val p = LocalPalette.current
    val st = cell?.style
    val fill = st?.fill?.let(::hex)
    val align = when (st?.align) {
        "center" -> TextAlign.Center
        "right" -> TextAlign.End
        "left" -> TextAlign.Start
        // Numbers line up on the right, like a spreadsheet app.
        else -> if (cell?.value?.toDoubleOrNull() != null) TextAlign.End else TextAlign.Start
    }
    Box(
        Modifier.width(w).fillMaxSize().background(fill ?: p.surface).border(0.5.dp, p.lineSoft).clickable(onClick = onClick).padding(horizontal = 4.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (cell != null) Text(
            cell.value,
            fontSize = 13.sp,
            fontWeight = if (st?.bold == true) FontWeight.SemiBold else FontWeight.Normal,
            fontStyle = if (st?.italic == true) FontStyle.Italic else FontStyle.Normal,
            // A filled cell keeps the workbook's own text colour; otherwise follow the theme.
            color = st?.color?.let(::hex) ?: if (fill != null) Color(0xFF1A1C1B) else p.ink,
            textAlign = align,
            maxLines = if (st?.wrap == true) 3 else 1,
            overflow = TextOverflow.Clip,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

private fun hex(s: String): Color? = s.removePrefix("#").takeIf { it.length == 6 }?.toLongOrNull(16)?.let { Color(0xFF000000 or it) }

/** Bottom bar for one cell. A value starting with "=" is a formula. */
@Composable
private fun CellEditor(ref: String, initial: String, onDone: (String) -> Unit, onCancel: () -> Unit) {
    var value by remember(ref) { mutableStateOf(initial) }
    Surface(tonalElevation = 3.dp, modifier = Modifier.imePadding()) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(ref, fontFamily = PlexMono, modifier = Modifier.padding(horizontal = 8.dp))
            OutlinedTextField(
                value = value, onValueChange = { value = it }, singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = PlexMono),
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onDone(value) }),
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { onDone(value) }) { Icon(Icons.Outlined.Check, "Apply") }
            TextButton(onClick = onCancel) { Text("Cancel") }
        }
    }
}
