package com.arceusvault.strata.ui.editor

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Preview
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arceusvault.strata.AppContainer
import com.arceusvault.strata.data.ApiException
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

/** Loads, edits and saves one text file. Saving sends the version it loaded, so stale saves get a 409. */
class TextEditorModel(app: AppContainer, snacks: Snacks, val path: String) : ScreenModel(app, snacks) {
    var text by mutableStateOf("")
    var original by mutableStateOf("")
        private set
    var version by mutableStateOf("")
        private set
    var truncated by mutableStateOf(false)
        private set
    var loading by mutableStateOf(true)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var saving by mutableStateOf(false)
        private set
    var conflict by mutableStateOf(false)

    val dirty get() = text != original
    val markdown get() = path.endsWith(".md", true) || path.endsWith(".markdown", true)

    init { load() }

    fun load() = scope.launch {
        loading = true; error = null
        try {
            val t = api.readText(path)
            text = t.content; original = t.content; version = t.version; truncated = t.truncated
        } catch (e: Exception) {
            error = describe(e)
        } finally {
            loading = false
        }
    }

    fun save(onSaved: () -> Unit = {}) = run("Couldn't save") {
        saving = true
        try {
            version = api.writeText(path, version, text)
            original = text
            snacks.show("Saved")
            onSaved()
        } catch (e: ApiException) {
            if (e.status == 409) conflict = true else throw e
        } finally {
            saving = false
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TextEditorScreen(route: Route, path: String) {
    val ui = LocalUi.current
    val p = LocalPalette.current
    val model = ui.nav.model(route) { TextEditorModel(ui.app, ui.snacks, path) }
    var preview by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }
    BackHandler(enabled = model.dirty) { leaving = true }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(Paths.name(path) + if (model.dirty) " •" else "", maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                        if (model.truncated) Text("Too large to edit here: showing the first 2 MB", style = MaterialTheme.typography.bodySmall, color = p.warn)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = { if (model.dirty) leaving = true else ui.nav.pop() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                },
                actions = {
                    if (model.markdown) IconButton(onClick = { preview = !preview }) {
                        Icon(if (preview) Icons.Outlined.Edit else Icons.Outlined.Preview, if (preview) "Edit" else "Preview")
                    }
                    IconButton(onClick = { model.save() }, enabled = model.dirty && !model.saving && !model.truncated) {
                        Icon(Icons.Outlined.Save, "Save")
                    }
                },
            )
        },
    ) { pad ->
        when {
            model.loading -> Loading(Modifier.padding(pad))
            model.error != null -> ErrorState(model.error!!, onRetry = { model.load() }, modifier = Modifier.padding(pad))
            preview -> Text(
                Markdown.render(model.text, p.ink, p.inkDim, p.select, p.raised),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            )
            else -> BasicTextField(
                value = model.text,
                onValueChange = { model.text = it },
                readOnly = model.truncated,
                textStyle = TextStyle(fontFamily = PlexMono, fontSize = 14.sp, lineHeight = 20.sp, color = p.ink),
                cursorBrush = SolidColor(p.select),
                // Files are code and notes: no autocorrect, no capitalisation, nothing learned by the keyboard.
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, capitalization = KeyboardCapitalization.None),
                modifier = Modifier.padding(pad).imePadding().fillMaxWidth().fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            )
        }
    }

    if (leaving) {
        FrostedAlertDialog(
            onDismissRequest = { leaving = false },
            title = { Text("Save changes?") },
            text = { Text("${Paths.name(path)} has changes that aren't saved.") },
            confirmButton = { TextButton(onClick = { leaving = false; model.save { ui.nav.pop() } }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { leaving = false; ui.nav.pop() }) { Text("Discard", color = p.crit) } },
        )
    }
    if (model.conflict) {
        FrostedAlertDialog(
            onDismissRequest = { model.conflict = false },
            title = { Text("Changed on the server") },
            text = { Text("Someone changed this file since you opened it. Reload to see their version (your edits here are lost), or keep editing and copy your text somewhere first.") },
            confirmButton = { TextButton(onClick = { model.conflict = false; model.load() }) { Text("Reload") } },
            dismissButton = { TextButton(onClick = { model.conflict = false }) { Text("Keep editing") } },
        )
    }
}
