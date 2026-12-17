package com.arceusvault.strata.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import com.arceusvault.strata.data.Kind
import com.arceusvault.strata.data.ThemeChoice

/**
 * Strata's colours, taken from the web UI (frontend/src/styles.css) so both look alike.
 * Design rule carried over: colour only where it means something (file kind, how full, selected);
 * everything else is graphite and type.
 */
@Immutable
data class Palette(
    val dark: Boolean,
    val bg: Color,
    val surface: Color,
    val raised: Color,
    val line: Color,
    val lineSoft: Color,
    val ink: Color,
    val inkDim: Color,
    val inkFaint: Color,
    val select: Color,
    val selectBg: Color,
    val onSelect: Color,
    val folder: Color,
    val sheet: Color,
    val image: Color,
    val pdf: Color,
    val video: Color,
    val audio: Color,
    val text: Color,
    val archive: Color,
    val doc: Color,
    val slides: Color,
    val file: Color,
    val ok: Color,
    val warn: Color,
    val crit: Color,
) {
    /** The colour that marks a file kind, as in the web UI's `--k-*` variables. */
    fun kind(k: Kind): Color = when (k) {
        Kind.FOLDER -> folder
        Kind.SHEET, Kind.CSV -> sheet
        Kind.IMAGE -> image
        Kind.PDF -> pdf
        Kind.VIDEO -> video
        Kind.AUDIO -> audio
        Kind.TEXT -> text
        Kind.ARCHIVE -> archive
        Kind.DOC -> doc
        Kind.SLIDES -> slides
        Kind.FILE -> file
    }

    companion object {
        val Dark = Palette(
            dark = true,
            bg = Color(0xFF16181A), surface = Color(0xFF1C1F21), raised = Color(0xFF23272A),
            line = Color(0xFF2C3135), lineSoft = Color(0xFF23272A),
            ink = Color(0xFFE6E7E4), inkDim = Color(0xFF9AA09C), inkFaint = Color(0xFF6B716D),
            select = Color(0xFF7FB2E5), selectBg = Color(0x1F7FB2E5), onSelect = Color(0xFF111111),
            folder = Color(0xFFD8C07A), sheet = Color(0xFF6FBF8E), image = Color(0xFFB99BD4), pdf = Color(0xFFD98A80),
            video = Color(0xFF7FB2E5), audio = Color(0xFFE0A86B), text = Color(0xFF9AA09C), archive = Color(0xFFA8906B),
            doc = Color(0xFF7FA8E5), slides = Color(0xFFE0A050), file = Color(0xFF6B716D),
            ok = Color(0xFF6FBF8E), warn = Color(0xFFE0A86B), crit = Color(0xFFD96E62),
        )

        val Light = Palette(
            dark = false,
            bg = Color(0xFFF7F7F5), surface = Color(0xFFFFFFFF), raised = Color(0xFFF0F0ED),
            line = Color(0xFFDEDEDA), lineSoft = Color(0xFFEAEAE6),
            ink = Color(0xFF1A1C1B), inkDim = Color(0xFF5E635F), inkFaint = Color(0xFF8A908B),
            select = Color(0xFF2C6FAF), selectBg = Color(0x1A2C6FAF), onSelect = Color(0xFFFFFFFF),
            folder = Color(0xFFA8842C), sheet = Color(0xFF2E7D4F), image = Color(0xFF7A52A3), pdf = Color(0xFFB6483C),
            video = Color(0xFF2C6FAF), audio = Color(0xFFA86A1E), text = Color(0xFF5E635F), archive = Color(0xFF7A6534),
            doc = Color(0xFF35609E), slides = Color(0xFFA06218), file = Color(0xFF8A908B),
            ok = Color(0xFF2E7D4F), warn = Color(0xFFA86A1E), crit = Color(0xFFB6483C),
        )

        fun resolve(choice: ThemeChoice, systemDark: Boolean): Palette = when (choice) {
            ThemeChoice.DARK -> Dark
            ThemeChoice.LIGHT -> Light
            ThemeChoice.SYSTEM -> if (systemDark) Dark else Light
        }
    }
}
