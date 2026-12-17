package com.arceusvault.strata.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.arceusvault.strata.ui.barPadding
import com.arceusvault.strata.BuildConfig
import com.arceusvault.strata.core.network.CertTrust
import com.arceusvault.strata.data.ThemeChoice
import com.arceusvault.strata.ui.LocalUi
import com.arceusvault.strata.ui.Screen
import com.arceusvault.strata.ui.browser.SheetAction
import com.arceusvault.strata.ui.components.ConfirmDialog
import com.arceusvault.strata.ui.components.InfoLine
import com.arceusvault.strata.ui.components.SectionLabel
import com.arceusvault.strata.ui.theme.LocalPalette
import kotlinx.coroutines.launch

/** The fifth tab: trash, settings, lock and sign out. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoreScreen() {
    val ui = LocalUi.current
    val scope = rememberCoroutineScope()
    var signOut by remember { mutableStateOf(false) }
    Scaffold(topBar = { TopAppBar(title = { Text("More") }) }) { pad ->
        Column(Modifier.padding(pad).padding(barPadding(0.dp))) {
            SheetAction(Icons.Outlined.DeleteOutline, "Trash") { ui.nav.push(Screen.Trash) }
            SheetAction(Icons.Outlined.Settings, "Settings") { ui.nav.push(Screen.Settings) }
            HorizontalDivider(color = LocalPalette.current.lineSoft, modifier = Modifier.padding(vertical = 6.dp))
            SheetAction(Icons.Outlined.Lock, "Lock now") { ui.app.session.lock(); ui.app.localFiles.wipe() }
            SheetAction(Icons.AutoMirrored.Outlined.Logout, "Sign out", danger = true) { signOut = true }
        }
    }
    if (signOut) {
        ConfirmDialog(
            "Sign out?", "This ends the session on the server and forgets it on this phone. You'll need the passphrase to sign in again.",
            "Sign out", destructive = true, onDismiss = { signOut = false },
        ) {
            scope.launch {
                ui.app.session.signOut()
                ui.app.localFiles.wipe()
                ui.nav.reset()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen() {
    val ui = LocalUi.current
    val p = LocalPalette.current
    val prefs by ui.app.settings.prefs.collectAsState()
    var forget by remember { mutableStateOf(false) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = { IconButton(onClick = { ui.nav.pop() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(barPadding())) {
            SectionLabel("Appearance")
            Row(Modifier.padding(horizontal = 16.dp)) {
                ThemeChoice.entries.forEach { t ->
                    FilterChip(
                        selected = prefs.theme == t, onClick = { ui.app.settings.update { it.copy(theme = t) } },
                        label = { Text(t.name.lowercase().replaceFirstChar { it.uppercase() }) }, modifier = Modifier.padding(end = 8.dp),
                    )
                }
            }

            SectionLabel("Security")
            Text("Lock after leaving the app", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(horizontal = 16.dp))
            Row(Modifier.padding(horizontal = 16.dp)) {
                listOf(0 to "Immediately", 60 to "1 min", 300 to "5 min", 900 to "15 min").forEach { (s, l) ->
                    FilterChip(
                        selected = prefs.lockTimeoutSeconds == s, onClick = { ui.app.settings.update { it.copy(lockTimeoutSeconds = s) } },
                        label = { Text(l) }, modifier = Modifier.padding(end = 8.dp),
                    )
                }
            }
            Toggle(
                "Stay signed in",
                "Keep the session in this phone's hardware keystore, unlocked by your fingerprint or PIN. Off: sign in with the passphrase every time the app restarts. The passphrase itself is never stored.",
                prefs.rememberSession,
            ) { ui.app.session.setRemember(it) }
            Toggle(
                "Local network only",
                "Refuse to connect when the server's address is public. For Strata reached over your LAN, a VPN or Tailscale.",
                prefs.localOnly,
            ) { ui.app.session.setLocalOnly(it) }

            SectionLabel("Server")
            InfoLine("Address", prefs.origin.orEmpty().removeSuffix("/"), mono = true)
            when (val t = prefs.trust) {
                is CertTrust.Pinned -> InfoLine("Certificate", "Pinned (self-signed)\n${t.certSha256}", mono = true)
                CertTrust.CaVerified -> InfoLine("Certificate", "Verified by a public authority")
                null -> Unit
            }
            TextButton(onClick = { forget = true }, modifier = Modifier.padding(horizontal = 8.dp)) { Text("Forget this server", color = p.crit) }

            SectionLabel("About")
            InfoLine("Version", BuildConfig.VERSION_NAME)
            Text(
                "Strata for Android talks only to your server. No analytics, no crash reports, no Google services. " +
                    "Screenshots are blocked and nothing is backed up off the phone.",
                style = MaterialTheme.typography.bodySmall, color = p.inkDim, modifier = Modifier.padding(16.dp),
            )
        }
    }
    if (forget) {
        ConfirmDialog(
            "Forget this server?", "Signs out and removes the address, the certificate pin and the saved session from this phone. Transfers in progress are canceled.",
            "Forget", destructive = true, onDismiss = { forget = false },
        ) {
            ui.app.transfers.items.value.filter { it.active }.forEach { ui.app.transfers.cancel(it.id) }
            ui.app.localFiles.wipe()
            ui.nav.reset()
            ui.app.session.forgetServer()
        }
    }
}

@Composable
private fun Toggle(title: String, body: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(body, style = MaterialTheme.typography.bodySmall, color = LocalPalette.current.inkDim)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
