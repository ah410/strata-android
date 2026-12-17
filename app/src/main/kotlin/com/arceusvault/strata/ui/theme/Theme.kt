package com.arceusvault.strata.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arceusvault.strata.R

// IBM Plex: Sans for text, Mono for paths, sizes and fingerprints.
val PlexSans = FontFamily(
    Font(R.font.ibm_plex_sans_regular, FontWeight.Normal),
    Font(R.font.ibm_plex_sans_medium, FontWeight.Medium),
    Font(R.font.ibm_plex_sans_semibold, FontWeight.SemiBold),
)
val PlexMono = FontFamily(Font(R.font.ibm_plex_mono_regular, FontWeight.Normal))

private val typography: Typography = run {
    val base = Typography()
    fun TextStyle.head() = copy(fontFamily = PlexSans, fontWeight = FontWeight.SemiBold)
    fun TextStyle.body() = copy(fontFamily = PlexSans)
    Typography(
        displayLarge = base.displayLarge.head(), displayMedium = base.displayMedium.head(), displaySmall = base.displaySmall.head(),
        headlineLarge = base.headlineLarge.head(), headlineMedium = base.headlineMedium.head(), headlineSmall = base.headlineSmall.head(),
        titleLarge = base.titleLarge.head().copy(fontSize = 20.sp), titleMedium = base.titleMedium.head().copy(fontSize = 16.sp),
        titleSmall = base.titleSmall.head().copy(fontSize = 14.sp),
        bodyLarge = base.bodyLarge.body().copy(fontSize = 15.sp), bodyMedium = base.bodyMedium.body(), bodySmall = base.bodySmall.body(),
        labelLarge = base.labelLarge.body().copy(fontWeight = FontWeight.Medium),
        labelMedium = base.labelMedium.body().copy(fontWeight = FontWeight.Medium),
        labelSmall = base.labelSmall.body().copy(fontWeight = FontWeight.Medium),
    )
}

// Tight corners like the web UI's 5 px radius; sheets and dialogs a little rounder.
private val shapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(6.dp),
    medium = RoundedCornerShape(8.dp),
    large = RoundedCornerShape(12.dp),
    extraLarge = RoundedCornerShape(16.dp),
)

private fun scheme(p: Palette): ColorScheme {
    val base = if (p.dark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = p.select, onPrimary = p.onSelect,
        primaryContainer = p.selectBg, onPrimaryContainer = p.ink,
        secondary = p.inkDim, onSecondary = p.bg,
        secondaryContainer = p.raised, onSecondaryContainer = p.ink,
        tertiary = p.sheet, onTertiary = p.bg,
        background = p.bg, onBackground = p.ink,
        surface = p.bg, onSurface = p.ink,
        surfaceVariant = p.raised, onSurfaceVariant = p.inkDim,
        surfaceContainerLowest = p.bg, surfaceContainerLow = p.surface, surfaceContainer = p.surface,
        surfaceContainerHigh = p.surface, surfaceContainerHighest = p.raised,
        surfaceBright = p.surface, surfaceDim = p.bg,
        inverseSurface = p.ink, inverseOnSurface = p.bg, inversePrimary = p.select,
        error = p.crit, onError = p.bg,
        errorContainer = p.crit.copy(alpha = 0.15f), onErrorContainer = p.ink,
        outline = p.line, outlineVariant = p.lineSoft,
    )
}

val LocalPalette = staticCompositionLocalOf { Palette.Dark }

/** Material 3 driven by Strata's palette; read the raw palette with [LocalPalette]. */
@Composable
fun StrataTheme(palette: Palette, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalPalette provides palette) {
        MaterialTheme(colorScheme = remember(palette) { scheme(palette) }, typography = typography, shapes = shapes, content = content)
    }
}
