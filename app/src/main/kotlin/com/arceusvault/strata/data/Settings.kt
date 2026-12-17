package com.arceusvault.strata.data

import androidx.core.util.AtomicFile
import com.arceusvault.strata.core.network.CertTrust
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

enum class ThemeChoice { SYSTEM, LIGHT, DARK }
enum class ViewMode { LIST, GRID }
enum class SortKey { NAME, MODIFIED, SIZE, KIND }

/**
 * Non-secret preferences. Kept in noBackupFilesDir, so like everything else in the app they
 * never leave the device. The session itself lives in the [com.arceusvault.strata.core.security.Vault].
 */
@Serializable
data class Prefs(
    /** The server's https origin, or null before the first connect. */
    val origin: String? = null,
    val trust: CertTrust? = null,
    /** Only connect to private, VPN or Tailscale addresses. */
    val localOnly: Boolean = false,
    val theme: ThemeChoice = ThemeChoice.SYSTEM,
    /** Seconds in the background before the app locks; 0 locks as soon as you leave. */
    val lockTimeoutSeconds: Int = 60,
    /** Keep the session in the Keystore vault so a closed app doesn't ask for the passphrase. */
    val rememberSession: Boolean = true,
    val view: ViewMode = ViewMode.LIST,
    /** Grid card size, 0 (small) to 3 (largest), like the web UI's four steps. */
    val gridSize: Int = 1,
    val sort: SortKey = SortKey.NAME,
    val sortDescending: Boolean = false,
    /** First-page previews of documents in the grid (off by default, as in the web UI). */
    val docPreviews: Boolean = false,
)

/** Reads and writes [Prefs] as one small JSON file; changes are published on [prefs]. */
class Settings(dir: File, private val json: Json) {
    private val file = AtomicFile(File(dir, "settings.json"))
    private val state = MutableStateFlow(load())
    val prefs: StateFlow<Prefs> = state.asStateFlow()

    /** Applies [change] and saves the result. */
    @Synchronized
    fun update(change: (Prefs) -> Prefs) {
        val next = change(state.value)
        if (next == state.value) return
        val out = file.startWrite()
        try {
            out.write(json.encodeToString(Prefs.serializer(), next).toByteArray())
            file.finishWrite(out)
        } catch (e: Exception) {
            file.failWrite(out)
            throw e
        }
        state.value = next
    }

    private fun load(): Prefs = runCatching {
        json.decodeFromString(Prefs.serializer(), file.readFully().decodeToString())
    }.getOrDefault(Prefs())
}
