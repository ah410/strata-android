package com.arceusvault.strata.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.arceusvault.strata.ui.barPadding
import com.arceusvault.strata.data.WatchedJob
import com.arceusvault.strata.data.transfer.Direction
import com.arceusvault.strata.data.transfer.Transfer
import com.arceusvault.strata.data.transfer.TransferState
import com.arceusvault.strata.ui.LocalUi
import com.arceusvault.strata.ui.components.EmptyState
import com.arceusvault.strata.ui.components.Format
import com.arceusvault.strata.ui.components.SectionLabel
import com.arceusvault.strata.ui.theme.LocalPalette

/** Uploads, downloads and server jobs (extract, compress, checksum, duplicates). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransfersScreen() {
    val ui = LocalUi.current
    val transfers by ui.app.transfers.items.collectAsState()
    val jobs by ui.app.jobs.jobs.collectAsState()
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Transfers") },
                actions = {
                    if (transfers.any { !it.active } || jobs.any { it.job.finished }) {
                        TextButton(onClick = {
                            ui.app.transfers.clearFinished()
                            jobs.filter { it.job.finished }.forEach { ui.app.jobs.dismiss(it.job.id) }
                        }) { Text("Clear finished") }
                    }
                },
            )
        },
    ) { pad ->
        if (transfers.isEmpty() && jobs.isEmpty()) {
            EmptyState(Icons.Outlined.SwapVert, "No transfers", "Uploads, downloads and server jobs show up here.", Modifier.padding(pad))
            return@Scaffold
        }
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = barPadding()) {
            if (transfers.any { it.state == TransferState.WAITING_SIGN_IN }) item {
                Text(
                    "Strata ended the session. Sign in again and these continue where they stopped.",
                    color = LocalPalette.current.warn, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(16.dp),
                )
            }
            if (transfers.isNotEmpty()) {
                item { SectionLabel("Files") }
                items(transfers.reversed(), key = { it.id }) { t -> TransferRow(t) }
            }
            if (jobs.isNotEmpty()) {
                item { SectionLabel("On the server") }
                items(jobs.reversed(), key = { it.job.id }) { j -> JobRow(j) }
            }
        }
    }
}

@Composable
private fun TransferRow(t: Transfer) {
    val ui = LocalUi.current
    val p = LocalPalette.current
    val icon = when (t.state) {
        TransferState.DONE -> Icons.Outlined.CheckCircle
        TransferState.FAILED -> Icons.Outlined.ErrorOutline
        else -> if (t.direction == Direction.UP) Icons.Outlined.CloudUpload else Icons.Outlined.CloudDownload
    }
    val tint = when (t.state) {
        TransferState.DONE -> p.ok
        TransferState.FAILED -> p.crit
        TransferState.WAITING_SIGN_IN -> p.warn
        else -> p.inkDim
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(24.dp))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(t.name, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
            val total = t.total
            val line = when (t.state) {
                TransferState.QUEUED -> "Waiting"
                TransferState.RUNNING -> listOfNotNull(
                    if (total != null) "${Format.bytes(t.done)} of ${Format.bytes(total)}" else Format.bytes(t.done),
                    Format.rate(t.bytesPerSecond).ifEmpty { null },
                    if (total != null) Format.eta(total - t.done, t.bytesPerSecond).ifEmpty { null }?.let { "$it left" } else null,
                ).joinToString("  ·  ")
                TransferState.WAITING_SIGN_IN -> "Paused until you sign in"
                TransferState.DONE -> (if (t.direction == Direction.UP) "Uploaded to " + Format.location(t.remote) else "Saved")
                TransferState.FAILED -> t.error ?: "Failed"
                TransferState.CANCELED -> "Canceled"
            }
            Text(line, style = MaterialTheme.typography.bodySmall, color = if (t.state == TransferState.FAILED) p.crit else p.inkDim, maxLines = 2)
            if (t.state == TransferState.RUNNING) {
                val f = if (total != null && total > 0) (t.done.toFloat() / total).coerceIn(0f, 1f) else null
                if (f != null) LinearProgressIndicator(progress = { f }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
                else LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
            }
        }
        when (t.state) {
            TransferState.QUEUED, TransferState.RUNNING, TransferState.WAITING_SIGN_IN ->
                IconButton(onClick = { ui.app.transfers.cancel(t.id) }) { Icon(Icons.Outlined.Close, "Cancel") }
            TransferState.FAILED -> IconButton(onClick = { ui.app.transfers.resume(t.id) }) { Icon(Icons.Outlined.Refresh, "Retry") }
            else -> Unit
        }
    }
}

@Composable
private fun JobRow(w: WatchedJob) {
    val ui = LocalUi.current
    val p = LocalPalette.current
    val j = w.job
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(
            when (j.state) { "done" -> Icons.Outlined.CheckCircle; "failed" -> Icons.Outlined.ErrorOutline; else -> Icons.Outlined.Sync },
            null,
            tint = when (j.state) { "done" -> p.ok; "failed" -> p.crit; else -> p.inkDim },
        )
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(w.label, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
            val line = when (j.state) {
                "queued" -> "Waiting"
                "running" -> if (j.total > 0) "${(j.fraction!! * 100).toInt()}%" else "Working…"
                "done" -> "Done"
                "canceled" -> "Canceled"
                else -> j.error ?: "Failed"
            }
            Text(line, style = MaterialTheme.typography.bodySmall, color = if (j.state == "failed") p.crit else p.inkDim)
            if (j.state == "running") {
                val f = j.fraction
                if (f != null) LinearProgressIndicator(progress = { f }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
                else LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
            }
        }
        if (!j.finished) IconButton(onClick = { ui.app.jobs.cancel(j.id) }) { Icon(Icons.Outlined.Close, "Cancel") }
    }
}
