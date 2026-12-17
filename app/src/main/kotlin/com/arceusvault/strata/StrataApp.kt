package com.arceusvault.strata

import android.app.Application
import com.arceusvault.strata.core.security.KeystoreKeyProvider
import com.arceusvault.strata.core.security.SavedSession
import com.arceusvault.strata.core.security.Vault
import com.arceusvault.strata.data.JobWatcher
import com.arceusvault.strata.data.LocalFiles
import com.arceusvault.strata.data.SessionManager
import com.arceusvault.strata.data.Settings
import com.arceusvault.strata.data.transfer.TransferManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.serialization.json.Json
import java.io.File

/** Manual DI: few enough objects that a framework would only add attack surface. */
class AppContainer(app: Application) {
    val json: Json = Json { ignoreUnknownKeys = true; explicitNulls = false; coerceInputValues = true }
    val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val settings: Settings = Settings(app.noBackupFilesDir, json)
    val keyProvider: KeystoreKeyProvider = KeystoreKeyProvider(app)
    val vault: Vault<SavedSession> = Vault.session(File(app.noBackupFilesDir, "session.bin"), keyProvider, json)
    val session: SessionManager = SessionManager(settings, vault, json, scope)
    val transfers: TransferManager = TransferManager(app, session, scope)
    val jobs: JobWatcher = JobWatcher(session, scope)
    val localFiles: LocalFiles = LocalFiles(app)
}

class StrataApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        // Copies left by a previous run (a crash, a kill) go before anything else happens.
        container.localFiles.wipe()
    }
}
