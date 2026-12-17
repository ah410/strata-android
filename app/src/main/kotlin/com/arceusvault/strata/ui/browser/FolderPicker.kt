package com.arceusvault.strata.ui.browser

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.FolderOff
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.arceusvault.strata.data.Entry
import com.arceusvault.strata.data.SortKey
import com.arceusvault.strata.ui.LocalUi
import com.arceusvault.strata.ui.components.EmptyState
import com.arceusvault.strata.ui.components.ErrorState
import com.arceusvault.strata.ui.components.FileRow
import com.arceusvault.strata.ui.components.Format
import com.arceusvault.strata.ui.components.Loading
import com.arceusvault.strata.ui.components.NameDialog
import com.arceusvault.strata.ui.components.Paths
import com.arceusvault.strata.ui.components.nameProblem
import kotlinx.coroutines.launch
import java.io.IOException

/**
 * Full-screen folder chooser for "Move to" and "Copy to". Folders being moved are hidden, so a
 * folder can't be picked as its own destination.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolderPicker(title: String, confirm: String, start: String, exclude: Set<String>, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val ui = LocalUi.current
    val scope = rememberCoroutineScope()
    var path by remember { mutableStateOf(start) }
    var folders by remember { mutableStateOf<List<Entry>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var creating by remember { mutableStateOf(false) }
    var reload by remember { mutableStateOf(0) }

    LaunchedEffect(path, reload) {
        folders = null; error = null
        try {
            folders = sortEntries(ui.app.session.api.list(path).entries.filter { it.isDir && it.path !in exclude }, SortKey.NAME, false)
        } catch (e: IOException) {
            error = e.message
        }
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(title)
                            Text(Format.location(path), style = androidx.compose.material3.MaterialTheme.typography.bodySmall)
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = { if (path == ".") onDismiss() else path = Paths.parent(path) }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
                        }
                    },
                    actions = { IconButton(onClick = { creating = true }) { Icon(Icons.Outlined.CreateNewFolder, "New folder") } },
                )
            },
            bottomBar = {
                BottomAppBar {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = onDismiss) { Text("Cancel") }
                        Row(Modifier.weight(1f)) {}
                        Button(onClick = { onPick(path); onDismiss() }) { Text(confirm) }
                    }
                }
            },
        ) { pad ->
            val list = folders
            when {
                error != null -> ErrorState(error!!, onRetry = { reload++ }, modifier = Modifier.padding(pad))
                list == null -> Loading(Modifier.padding(pad))
                list.isEmpty() -> EmptyState(Icons.Outlined.FolderOff, "No folders here", "Use this folder, or create one.", Modifier.padding(pad))
                else -> LazyColumn(Modifier.fillMaxSize().padding(pad)) {
                    items(list, key = { it.path }) { f ->
                        Row(Modifier.clickable { path = f.path }) {
                            FileRow(f, selected = false, favorite = false, selecting = true, onClick = { path = f.path }, onLongClick = {}, onMenu = {})
                        }
                    }
                }
            }
        }
    }

    if (creating) {
        NameDialog("New folder", "", "Create", onDismiss = { creating = false }, validate = ::nameProblem) { name ->
            scope.launch {
                try {
                    ui.app.session.api.mkdir(Paths.join(path, name))
                    path = Paths.join(path, name)
                } catch (e: IOException) {
                    ui.snacks.show(e.message ?: "Couldn't create the folder")
                }
            }
        }
    }
}
