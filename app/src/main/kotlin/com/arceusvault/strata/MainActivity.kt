package com.arceusvault.strata

import android.graphics.Color
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.fragment.app.FragmentActivity
import com.arceusvault.strata.core.security.DeviceAuth
import com.arceusvault.strata.ui.AppRoot
import com.arceusvault.strata.ui.Authenticator
import com.arceusvault.strata.ui.LocalAuthenticator
import com.arceusvault.strata.ui.theme.Palette
import com.arceusvault.strata.ui.theme.StrataTheme

// FragmentActivity because BiometricPrompt hosts itself in a fragment.
class MainActivity : FragmentActivity() {
    private val container get() = (application as StrataApp).container
    private var backgroundedAt = 0L
    private var authInProgress = false

    private val authenticator = Authenticator { title ->
        authInProgress = true
        try {
            DeviceAuth.authenticate(this, title) == DeviceAuth.Result.Success
        } finally {
            authInProgress = false
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        secureWindow(this)
        setContent {
            val prefs by container.settings.prefs.collectAsState()
            val palette = Palette.resolve(prefs.theme, isSystemInDarkTheme())
            LaunchedEffect(palette) { systemBars(this@MainActivity, palette) }
            StrataTheme(palette) {
                Surface(color = palette.bg) {
                    CompositionLocalProvider(LocalAuthenticator provides authenticator) {
                        AppRoot(container)
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        if (backgroundedAt != 0L) {
            val away = SystemClock.elapsedRealtime() - backgroundedAt
            if (away >= container.settings.prefs.value.lockTimeoutSeconds * 1000L) lock()
            backgroundedAt = 0L
        }
    }

    override fun onStop() {
        super.onStop()
        // The PIN/password screen is a separate activity, so it stops us; that isn't leaving the app.
        if (isChangingConfigurations || authInProgress) return
        if (container.settings.prefs.value.lockTimeoutSeconds == 0) lock()
        else backgroundedAt = SystemClock.elapsedRealtime()
    }

    private fun lock() {
        container.session.lock()
        container.localFiles.wipe()
    }

    companion object {
        /** Transparent system bars with icons that contrast with the theme. */
        fun systemBars(activity: ComponentActivity, palette: Palette) {
            val bars = if (palette.dark) SystemBarStyle.dark(Color.TRANSPARENT)
            else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
            activity.enableEdgeToEdge(bars, bars)
        }

        /** No screenshots, screen recording or recent-apps thumbnails of your files. */
        fun secureWindow(activity: android.app.Activity) {
            if (BuildConfig.ALLOW_SCREENSHOTS) return
            activity.window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
            if (android.os.Build.VERSION.SDK_INT >= 33) activity.setRecentsScreenshotEnabled(false)
        }
    }
}
