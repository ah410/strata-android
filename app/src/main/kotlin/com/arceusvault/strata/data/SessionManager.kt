package com.arceusvault.strata.data

import android.security.keystore.UserNotAuthenticatedException
import com.arceusvault.strata.core.network.CertTrust
import com.arceusvault.strata.core.network.Connection
import com.arceusvault.strata.core.network.HttpFactory
import com.arceusvault.strata.core.network.ServerCertificate
import com.arceusvault.strata.core.network.SessionCookieJar
import com.arceusvault.strata.core.network.TofuTrustManager
import com.arceusvault.strata.core.network.UntrustedCertificateException
import com.arceusvault.strata.core.network.parseOrigin
import com.arceusvault.strata.core.security.SavedSession
import com.arceusvault.strata.core.security.Vault
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import java.io.IOException
import javax.net.ssl.SSLException

/** The client objects for one server: built together so they share one TLS policy and cookie jar. */
class ServerSession(val connection: Connection, json: Json) {
    val jar = SessionCookieJar(connection.origin)
    val tofu = TofuTrustManager(TofuTrustManager.systemDefault(), connection.trust)
    val http: OkHttpClient = HttpFactory.build(connection, jar, tofu)
    val api = StrataApi(http, connection.origin, json)

    /** The certificate decision the last failed handshake needs, if that is why it failed. */
    fun rejection(e: Throwable): UntrustedCertificateException? =
        generateSequence(e) { it.cause }.filterIsInstance<UntrustedCertificateException>().firstOrNull()
            ?: tofu.lastRejection.takeIf { e is SSLException }
}

/** Where the app is in connecting and signing in. The UI shows one screen per state. */
sealed interface AuthState {
    data object NoServer : AuthState
    data object Locked : AuthState
    data object Checking : AuthState
    data object NeedsSetup : AuthState
    data object SignedOut : AuthState
    data object Ready : AuthState
    data class Unreachable(val message: String) : AuthState
}

/** Outcome of trying a server address on the connect screen. */
sealed interface ConnectResult {
    data object Ok : ConnectResult
    /** A self-signed certificate the user must compare against Strata's log before trusting. */
    data class VerifyCertificate(val certificate: ServerCertificate) : ConnectResult
    data class Failed(val message: String) : ConnectResult
}

/**
 * Owns the connection and the session's life: connect, unlock, sign in, sign out, lock.
 * The passphrase passes through as a CharArray and is never kept.
 */
class SessionManager(
    private val settings: Settings,
    private val vault: Vault<SavedSession>,
    private val json: Json,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow<AuthState>(
        if (settings.prefs.value.origin == null) AuthState.NoServer else AuthState.Locked,
    )
    val state: StateFlow<AuthState> = _state.asStateFlow()

    private val _server = MutableStateFlow(settings.prefs.value.let { p -> p.origin?.let { build(it.toHttpUrl(), p.trust, p.localOnly) } })

    /** The live server session; null until a server is configured. */
    val server: StateFlow<ServerSession?> = _server.asStateFlow()

    val api: StrataApi get() = checkNotNull(_server.value) { "No server configured" }.api

    // ─── connect ─────────────────────────────────────────────────────────────

    /**
     * Tries [input] as a server address. A CA-signed server is trusted at once; a self-signed one
     * returns [ConnectResult.VerifyCertificate] and is only trusted after [trustAndConnect].
     */
    suspend fun connect(input: String, localOnly: Boolean): ConnectResult {
        val origin = parseOrigin(input) ?: return ConnectResult.Failed("Enter an https:// address, like nas.local:30533")
        return probe(origin, null, localOnly)
    }

    /** Pins [certificate] (the user compared its fingerprint) and finishes connecting. */
    suspend fun trustAndConnect(input: String, localOnly: Boolean, certificate: ServerCertificate): ConnectResult {
        val origin = parseOrigin(input) ?: return ConnectResult.Failed("Invalid address")
        return probe(origin, CertTrust.Pinned(certificate.spkiSha256, certificate.certSha256), localOnly)
    }

    private suspend fun probe(origin: HttpUrl, trust: CertTrust?, localOnly: Boolean): ConnectResult {
        val s = build(origin, trust, localOnly)
        val status = try {
            if (!s.api.health()) return ConnectResult.Failed("That address answered, but it isn't Strata")
            s.api.sessionStatus()
        } catch (e: IOException) {
            val r = s.rejection(e)
            return when (r?.reason) {
                UntrustedCertificateException.Reason.FIRST_USE -> ConnectResult.VerifyCertificate(r.certificate)
                UntrustedCertificateException.Reason.CHANGED -> ConnectResult.Failed(CERT_CHANGED)
                null -> ConnectResult.Failed(e.message ?: "Couldn't reach the server")
            }
        }
        // No pin means the system CAs accepted it: remember that, so a later self-signed cert is a change.
        val saved = trust ?: CertTrust.CaVerified
        settings.update { it.copy(origin = origin.toString(), trust = saved, localOnly = localOnly) }
        _server.value = build(origin, saved, localOnly)
        vault.delete()
        _state.value = if (status == 428) AuthState.NeedsSetup else AuthState.SignedOut
        return ConnectResult.Ok
    }

    /** Forgets the server, its certificate pin and any saved session. */
    fun forgetServer() {
        _server.value?.jar?.value = null
        vault.delete()
        settings.update { it.copy(origin = null, trust = null) }
        _server.value = null
        _state.value = AuthState.NoServer
    }

    /** Applies a changed local-only setting by rebuilding the client. The session carries over. */
    fun setLocalOnly(on: Boolean) {
        val s = _server.value ?: return
        settings.update { it.copy(localOnly = on) }
        val next = build(s.connection.origin, s.connection.trust, on)
        next.jar.value = s.jar.value
        _server.value = next
    }

    // ─── lock and session ────────────────────────────────────────────────────

    /** Hides everything behind the lock screen. The session stays so background transfers continue. */
    fun lock() {
        if (_state.value != AuthState.NoServer) _state.value = AuthState.Locked
    }

    /**
     * Runs right after the user unlocked: restores a saved session (the Keystore key is usable for a
     * few seconds now) and asks the server whether it is still valid.
     */
    suspend fun afterUnlock() = detached {
        val s = _server.value ?: run { _state.value = AuthState.NoServer; return@detached }
        if (s.jar.value == null && settings.prefs.value.rememberSession) {
            runCatching { vault.read() }.getOrNull()
                ?.takeIf { it.origin == s.connection.origin.toString() }
                ?.let { s.jar.value = it.cookie }
        }
        check()
    }

    /** Asks the server where we stand and moves to the matching state. */
    suspend fun refresh() = detached { check() }

    private suspend fun check() {
        val s = _server.value ?: return
        _state.value = AuthState.Checking
        _state.value = try {
            when (s.api.sessionStatus()) {
                200 -> AuthState.Ready
                428 -> AuthState.NeedsSetup
                else -> { dropSession(); AuthState.SignedOut }
            }
        } catch (e: IOException) {
            if (s.rejection(e)?.reason == UntrustedCertificateException.Reason.CHANGED) AuthState.Unreachable(CERT_CHANGED)
            else AuthState.Unreachable(e.message ?: "Couldn't reach Strata")
        }
    }

    /**
     * Signs in and clears [passphrase]. Returns true when the session also needs saving to the vault,
     * which the caller does with [persist] after a fresh device unlock if the key window has passed.
     */
    suspend fun signIn(passphrase: CharArray, setupCode: String? = null): Boolean {
        try {
            if (setupCode != null) api.setup(setupCode, passphrase) else api.login(passphrase)
        } finally {
            passphrase.fill('\u0000')
        }
        _state.value = AuthState.Ready
        return settings.prefs.value.rememberSession && !persist()
    }

    /** Saves the current session to the vault. False if the Keystore wants a fresh unlock first. */
    fun persist(): Boolean {
        val s = _server.value ?: return true
        val cookie = s.jar.value ?: return true
        return try {
            vault.write(SavedSession(s.connection.origin.toString(), cookie, System.currentTimeMillis()))
            true
        } catch (e: UserNotAuthenticatedException) {
            false
        }
    }

    /** Called by any screen that got a 401/428: the server forgot us (restart or expiry). */
    fun signedOut(setup: Boolean = false) {
        dropSession()
        if (_state.value != AuthState.NoServer) _state.value = if (setup) AuthState.NeedsSetup else AuthState.SignedOut
    }

    suspend fun signOut() {
        runCatching { api.logout() }
        signedOut()
    }

    /** Turning "remember" off deletes the saved copy at once. */
    fun setRemember(on: Boolean) {
        settings.update { it.copy(rememberSession = on) }
        if (!on) vault.delete()
    }

    /**
     * Runs [block] in the app scope and waits for it. These calls change [state], which swaps out the
     * screen that started them; without this, that screen's scope would cancel them halfway.
     */
    private suspend fun detached(block: suspend () -> Unit) = scope.async { block() }.await()

    private fun dropSession() {
        _server.value?.jar?.value = null
        vault.delete()
    }

    private fun build(origin: HttpUrl, trust: CertTrust?, localOnly: Boolean) =
        ServerSession(Connection(origin, trust, localOnly), json)

    companion object {
        const val CERT_CHANGED = "The server's certificate changed since you trusted it. This can mean someone is " +
            "intercepting the connection. If you replaced Strata's certificate yourself, forget this server and connect again."
    }
}
