package com.arceusvault.strata.ui.auth

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.GppBad
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.arceusvault.strata.R
import com.arceusvault.strata.core.network.ServerCertificate
import com.arceusvault.strata.core.security.DeviceAuth
import com.arceusvault.strata.data.ApiException
import com.arceusvault.strata.data.ConnectResult
import com.arceusvault.strata.data.SessionManager
import com.arceusvault.strata.ui.LocalAuthenticator
import com.arceusvault.strata.ui.LocalUi
import com.arceusvault.strata.ui.components.FrostedAlertDialog
import com.arceusvault.strata.ui.components.InlineError
import com.arceusvault.strata.ui.theme.LocalPalette
import com.arceusvault.strata.ui.theme.PlexMono
import kotlinx.coroutines.launch
import java.io.IOException
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Centered single column used by every screen before the file browser. */
@Composable
private fun AuthFrame(title: String, subtitle: String?, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().imePadding().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Column(Modifier.widthIn(max = 420.dp).fillMaxWidth()) {
            Image(
                painterResource(R.drawable.ic_launcher_foreground), contentDescription = null,
                modifier = Modifier.size(72.dp).clip(RoundedCornerShape(16.dp)).background(LocalPalette.current.surface),
            )
            Spacer(Modifier.height(16.dp))
            Text(title, style = MaterialTheme.typography.headlineSmall)
            if (subtitle != null) {
                Spacer(Modifier.height(6.dp))
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = LocalPalette.current.inkDim)
            }
            Spacer(Modifier.height(24.dp))
            content()
        }
    }
}

@Composable
private fun BusyButton(text: String, busy: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    Button(onClick = onClick, enabled = enabled && !busy, modifier = Modifier.fillMaxWidth().height(48.dp)) {
        if (busy) CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(18.dp)) else Text(text)
    }
}

// ─── connect ─────────────────────────────────────────────────────────────────

/** First run: the server address, and the certificate check for self-signed servers. */
@Composable
fun ConnectScreen(session: SessionManager) {
    val scope = rememberCoroutineScope()
    var address by remember { mutableStateOf("") }
    var localOnly by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var verify by remember { mutableStateOf<ServerCertificate?>(null) }

    fun handle(r: ConnectResult) {
        when (r) {
            ConnectResult.Ok -> Unit
            is ConnectResult.VerifyCertificate -> verify = r.certificate
            is ConnectResult.Failed -> error = r.message
        }
    }

    fun submit() {
        if (address.isBlank() || busy) return
        busy = true; error = null
        scope.launch { handle(session.connect(address, localOnly)); busy = false }
    }

    AuthFrame("Connect to Strata", "The address of your Strata app, as you open it in a browser.") {
        OutlinedTextField(
            value = address,
            onValueChange = { address = it; error = null },
            label = { Text("Server address") },
            placeholder = { Text("nas.local:30533") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false, imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { submit() }),
            modifier = Modifier.fillMaxWidth(),
        )
        InlineError(error)
        Spacer(Modifier.height(12.dp))
        Row(Modifier.toggleable(localOnly, role = Role.Switch) { localOnly = it }, verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Local network only", style = MaterialTheme.typography.bodyLarge)
                Text(
                    "Refuse public addresses. Use this when Strata is reached over your LAN, a VPN or Tailscale.",
                    style = MaterialTheme.typography.bodySmall, color = LocalPalette.current.inkDim,
                )
            }
            Switch(checked = localOnly, onCheckedChange = null)
        }
        Spacer(Modifier.height(20.dp))
        BusyButton("Connect", busy, enabled = address.isNotBlank()) { submit() }
    }

    verify?.let { cert ->
        CertificateDialog(
            cert,
            onDismiss = { verify = null },
            onTrust = {
                verify = null; busy = true
                scope.launch { handle(session.trustAndConnect(address, localOnly, cert)); busy = false }
            },
        )
    }
}

/**
 * Shown for a self-signed certificate. Strata prints its certificate's SHA-256 fingerprint in the
 * app log at startup; matching it here is what makes trusting the certificate safe.
 */
@Composable
fun CertificateDialog(cert: ServerCertificate, onDismiss: () -> Unit, onTrust: () -> Unit) {
    var compared by remember { mutableStateOf(false) }
    val p = LocalPalette.current
    FrostedAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Check this certificate") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("This server uses a certificate no public authority vouches for, which is normal for Strata's own certificate. Compare the fingerprint with the one in Strata's logs (TrueNAS: Apps → Strata → Logs).")
                Text("SHA-256 fingerprint", style = MaterialTheme.typography.labelMedium, color = p.inkDim)
                Text(
                    cert.certSha256, fontFamily = PlexMono, style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(p.raised).padding(10.dp),
                )
                Text(
                    "Issued to ${cert.subject}\nValid until ${DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withZone(ZoneId.systemDefault()).format(cert.notAfter.toInstant())}",
                    style = MaterialTheme.typography.bodySmall, color = p.inkDim,
                )
                Row(Modifier.fillMaxWidth().toggleable(compared, role = Role.Checkbox) { compared = it }, verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = compared, onCheckedChange = null)
                    Text("It matches the fingerprint in Strata's logs", style = MaterialTheme.typography.bodyMedium)
                }
            }
        },
        confirmButton = { TextButton(enabled = compared, onClick = onTrust) { Text("Trust") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

// ─── sign in / setup ─────────────────────────────────────────────────────────

/** Copies a field into a CharArray and clears the field, so the passphrase isn't kept in UI state. */
private fun TextFieldState.take(): CharArray {
    val out = CharArray(text.length) { text[it] }
    clearText()
    return out
}

/**
 * Sign in with the passphrase, or (when [setup] is true) finish Strata's first-run setup with the
 * code from the logs. Afterwards, offers to keep the session in the device's Keystore.
 */
@Composable
fun SignInScreen(session: SessionManager, setup: Boolean, origin: String, onForget: () -> Unit) {
    val scope = rememberCoroutineScope()
    val auth = LocalAuthenticator.current
    val appScope = LocalUi.current.app.scope
    val passphrase = rememberTextFieldState()
    val confirm = rememberTextFieldState()
    var code by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun submit() {
        if (busy || passphrase.text.isEmpty()) return
        if (setup && !passphrase.text.contentEquals(confirm.text)) {
            error = "The passphrases don't match"; return
        }
        if (setup && passphrase.text.length < 12) {
            error = "Use at least 12 characters"; return
        }
        busy = true; error = null
        val secret = passphrase.take()
        confirm.clearText()
        scope.launch {
            try {
                val needsSave = session.signIn(secret, if (setup) code else null)
                // The Keystore key opens for 30 s after an unlock; if that passed, ask once more.
                // App scope: signing in swaps this screen out, which would cancel its own scope.
                if (needsSave) appScope.launch { if (auth.authenticate("Keep this session on this device")) session.persist() }
            } catch (e: ApiException) {
                error = when {
                    e.status == 401 && setup -> "Wrong setup code"
                    e.status == 401 -> "Wrong passphrase"
                    e.status == 429 -> "Too many attempts. Try again in ${e.retryAfterSeconds ?: 60} seconds."
                    e.status == 409 -> "Strata is already set up. Sign in instead."
                    else -> e.message
                }
                if (e.status == 409) session.refresh()
            } catch (e: IOException) {
                error = e.message ?: "Couldn't reach Strata"
            } finally {
                busy = false
            }
        }
    }

    val title = if (setup) "Set up Strata" else "Sign in"
    val subtitle = if (setup) "Enter the setup code from Strata's logs and choose a passphrase of at least 12 characters." else origin
    AuthFrame(title, subtitle) {
        if (setup) {
            OutlinedTextField(
                value = code, onValueChange = { code = it; error = null },
                label = { Text("Setup code") }, placeholder = { Text("ABCD-EFGH-IJKL-MNOP-QRST") }, singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false, keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(12.dp))
        }
        // Password fields tell the keyboard not to learn, suggest or sync what's typed.
        OutlinedSecureTextField(
            state = passphrase, label = { Text("Passphrase") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = if (setup) ImeAction.Next else ImeAction.Done),
            onKeyboardAction = if (setup) null else KeyboardActionHandler { submit() },
            modifier = Modifier.fillMaxWidth(),
        )
        if (setup) {
            Spacer(Modifier.height(12.dp))
            OutlinedSecureTextField(
                state = confirm, label = { Text("Passphrase again") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                onKeyboardAction = { submit() },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        InlineError(error)
        Spacer(Modifier.height(20.dp))
        BusyButton(if (setup) "Set passphrase" else "Sign in", busy, enabled = passphrase.text.isNotEmpty()) { submit() }
        Spacer(Modifier.height(8.dp))
        TextButton(onClick = onForget, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Use a different server") }
    }
}

// ─── lock ────────────────────────────────────────────────────────────────────

/** The app's lock screen. Unlocks with a strong biometric or the device PIN/password. */
@Composable
fun LockScreen(session: SessionManager) {
    val context = LocalContext.current
    val auth = LocalAuthenticator.current
    val scope = rememberCoroutineScope()
    val secure = remember { DeviceAuth.isDeviceSecure(context) }

    if (!secure) {
        AuthFrame("Set a screen lock first", "Strata protects your files with the phone's screen lock. Add a PIN, pattern or password in Settings, then come back.") {
            Button(onClick = { context.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS)) }, modifier = Modifier.fillMaxWidth()) {
                Text("Open security settings")
            }
        }
        return
    }

    fun unlock() = scope.launch {
        if (auth.authenticate("Unlock Strata")) session.afterUnlock()
    }
    LaunchedEffect(Unit) { unlock() }
    AuthFrame("Strata is locked", null) {
        Button(onClick = { unlock() }, modifier = Modifier.fillMaxWidth().height(48.dp)) {
            Icon(Icons.Outlined.Fingerprint, null)
            Spacer(Modifier.size(8.dp))
            Text("Unlock")
        }
    }
}

/** Couldn't reach the server, or its certificate changed. */
@Composable
fun UnreachableScreen(message: String, onRetry: () -> Unit, onForget: () -> Unit) {
    val changed = message == SessionManager.CERT_CHANGED
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            if (changed) Icons.Outlined.GppBad else Icons.Outlined.WifiOff, null,
            tint = if (changed) LocalPalette.current.crit else LocalPalette.current.inkDim, modifier = Modifier.size(48.dp),
        )
        Spacer(Modifier.height(16.dp))
        Text(if (changed) "Certificate changed" else "Can't reach Strata", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(8.dp))
        Text(message, textAlign = TextAlign.Center, color = LocalPalette.current.inkDim, modifier = Modifier.widthIn(max = 420.dp))
        Spacer(Modifier.height(20.dp))
        if (!changed) Button(onClick = onRetry) { Text("Try again") }
        OutlinedButton(onClick = onForget, modifier = Modifier.padding(top = 8.dp)) { Text("Forget this server") }
    }
}

/** Shown briefly while the app asks the server about the session. */
@Composable
fun CheckingScreen() {
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Icon(Icons.Outlined.Lock, null, tint = LocalPalette.current.inkFaint)
        Spacer(Modifier.height(12.dp))
        CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
    }
}
