package com.arceusvault.strata.core.security

/**
 * Cleans file names that come from other apps (share sheet, SAF) before they reach Strata.
 * Mirrors the server's `uploadName`/`safepath` rules, so a hostile name fails here first.
 */
object SafeName {
    /** Strata's own folder for trash and versions; the server refuses it at any depth. */
    const val INTERNAL = ".strata"
    private const val MAX_NAME_BYTES = 255
    private const val MAX_DEPTH = 64

    /**
     * One path component: slashes, control characters and reserved names are replaced, and the
     * result fits in 255 UTF-8 bytes. Never returns an empty string.
     */
    fun component(raw: String?, fallback: String = "file"): String {
        var s = raw.orEmpty()
            .replace('/', '_').replace('\\', '_')
            .filter { it >= ' ' && it != '\u007f' }
            .trim()
        if (s.isEmpty() || s == "." || s == ".." || s == INTERNAL) s = fallback
        return truncateUtf8(s, MAX_NAME_BYTES)
    }

    /** A relative path for a folder upload, each component cleaned; null if it is too deep. */
    fun relative(parts: List<String>): String? {
        if (parts.isEmpty() || parts.size > MAX_DEPTH) return null
        return parts.joinToString("/") { component(it) }
    }

    /** `name (2).ext` style alternative for "keep both". */
    fun numbered(name: String, n: Int): String {
        val dot = name.lastIndexOf('.')
        return if (dot > 0) "${name.substring(0, dot)} ($n)${name.substring(dot)}" else "$name ($n)"
    }

    // Keeps the extension when it has to shorten, so the file still opens with the right app.
    private fun truncateUtf8(s: String, max: Int): String {
        if (s.toByteArray().size <= max) return s
        val dot = s.lastIndexOf('.')
        val ext = if (dot > 0 && s.length - dot <= 16) s.substring(dot) else ""
        var base = s.substring(0, s.length - ext.length)
        while ((base + ext).toByteArray().size > max) {
            base = base.dropLast(1)
            // Never leave half of a surrogate pair behind.
            if (base.isNotEmpty() && base.last().isHighSurrogate()) base = base.dropLast(1)
        }
        return base + ext
    }
}
