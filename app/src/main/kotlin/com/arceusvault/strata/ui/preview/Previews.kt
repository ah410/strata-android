package com.arceusvault.strata.ui.preview

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.arceusvault.strata.core.network.ServerCertificate
import com.arceusvault.strata.data.Entry
import com.arceusvault.strata.data.Kind
import com.arceusvault.strata.ui.auth.CertificateDialog
import com.arceusvault.strata.ui.components.CapacityBar
import com.arceusvault.strata.ui.components.ConfirmDialog
import com.arceusvault.strata.ui.components.EmptyState
import com.arceusvault.strata.ui.components.ErrorState
import com.arceusvault.strata.ui.components.FileCard
import com.arceusvault.strata.ui.components.FileRow
import com.arceusvault.strata.ui.components.InfoLine
import com.arceusvault.strata.ui.components.KindBadge
import com.arceusvault.strata.ui.components.SectionLabel
import com.arceusvault.strata.ui.editor.Markdown
import com.arceusvault.strata.ui.theme.LocalPalette
import com.arceusvault.strata.ui.theme.Palette
import com.arceusvault.strata.ui.theme.StrataTheme
import java.util.Date

// Previews of the building blocks, in both themes. Screens are drawn on the design board
// (docs/design), since they need a live server session to render.

/** Sample listing used by the previews. */
object Fakes {
    val entries = listOf(
        Entry("Documents", "Documents", isDir = true, modified = "2026-12-01T09:12:00Z", kind = "folder"),
        Entry("Projects", "Projects", isDir = true, modified = "2026-11-28T18:40:00Z", kind = "folder"),
        Entry("budget-2026.xlsx", "budget-2026.xlsx", size = 48_211, modified = "2026-12-14T08:03:00Z", kind = "sheet"),
        Entry("lease.pdf", "lease.pdf", size = 1_204_332, modified = "2026-10-02T12:00:00Z", kind = "pdf"),
        Entry("notes.md", "notes.md", size = 2_310, modified = "2026-12-16T21:45:00Z", kind = "text"),
        Entry("backup-config.tar.gz", "backup-config.tar.gz", size = 88_120_000, modified = "2026-09-30T03:00:00Z", kind = "archive"),
    )

    val certificate = ServerCertificate(
        spkiSha256 = "",
        certSha256 = "00:D7:8D:3C:4E:72:4F:4B:47:1E:FA:E2:D1:B7:63:E6:16:F7:87:4D:C9:1E:77:B9:CB:04:25:83:D9:73:2C:07",
        subject = "CN=Strata",
        issuer = "CN=Strata",
        notAfter = Date(1_955_000_000_000),
    )

    const val markdown = "# Shopping\n\nThings to get **this week**:\n\n- milk\n- eggs\n\n> Use `bread,1` in stock.csv\n"
}

@Composable
private fun Themed(dark: Boolean, content: @Composable () -> Unit) {
    val palette = if (dark) Palette.Dark else Palette.Light
    StrataTheme(palette) { Surface(color = palette.bg) { content() } }
}

@Preview(name = "File list, light", widthDp = 380)
@Preview(name = "File list, dark", widthDp = 380, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun FileListPreview() = Themed(dark = isDark()) {
    Column {
        SectionLabel("Documents")
        Fakes.entries.forEachIndexed { i, e ->
            FileRow(e, selected = i == 2, favorite = i == 3, selecting = false, onClick = {}, onLongClick = {}, onMenu = {})
        }
    }
}

@Preview(name = "File grid", widthDp = 380, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun FileGridPreview() = Themed(dark = true) {
    Column(Modifier.padding(8.dp)) {
        Fakes.entries.chunked(3).forEach { row ->
            Row { row.forEach { e -> Column(Modifier.width(120.dp)) { FileCard(e, selected = false, favorite = false, size = 1, onClick = {}, onLongClick = {}) } } }
        }
    }
}

@Preview(name = "Kinds and capacity", widthDp = 380)
@Composable
private fun KindsPreview() = Themed(dark = false) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Kind.entries.take(6).forEach { KindBadge(it) } }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Kind.entries.drop(6).forEach { KindBadge(it) } }
        CapacityBar(used = 4_000_000_000, total = 10_000_000_000)
        CapacityBar(used = 8_500_000_000, total = 10_000_000_000)
        CapacityBar(used = 9_600_000_000, total = 10_000_000_000)
        InfoLine("Address", "https://nas.local:30533", mono = true)
    }
}

@Preview(name = "Empty and error states", widthDp = 380, heightDp = 520)
@Composable
private fun StatesPreview() = Themed(dark = false) {
    Column {
        EmptyState(Icons.Outlined.DeleteOutline, "Trash is empty", "Deleted files wait here before Strata removes them for good.", Modifier.height(260.dp))
        ErrorState("Couldn't reach Strata", onRetry = {}, modifier = Modifier.height(260.dp))
    }
}

@Preview(name = "Markdown preview", widthDp = 380)
@Composable
private fun MarkdownPreview() = Themed(dark = false) {
    val p = LocalPalette.current
    Text(Markdown.render(Fakes.markdown, p.ink, p.inkDim, p.select, p.raised), Modifier.padding(16.dp))
}

@Preview(name = "Certificate check", widthDp = 380, heightDp = 640)
@Composable
private fun CertificatePreview() = Themed(dark = false) {
    CertificateDialog(Fakes.certificate, onDismiss = {}, onTrust = {})
}

@Preview(name = "Confirm, destructive", widthDp = 380, heightDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ConfirmPreview() = Themed(dark = true) {
    Spacer(Modifier.height(1.dp))
    ConfirmDialog("Empty the trash?", "Everything in the trash is deleted for good. This can't be undone.", "Empty", destructive = true, onDismiss = {}, onConfirm = {})
}

@Composable
private fun isDark(): Boolean = androidx.compose.foundation.isSystemInDarkTheme()
