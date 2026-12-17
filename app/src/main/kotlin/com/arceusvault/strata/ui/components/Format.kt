package com.arceusvault.strata.ui.components

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow

/** Pure formatting helpers, kept free of Android types so they are unit-tested on the JVM. */
object Format {
    private val units = listOf("B", "KB", "MB", "GB", "TB", "PB")

    /** 1536 → "1.5 KB". Binary steps with decimal-looking units, like the web UI. */
    fun bytes(n: Long): String {
        if (n < 1024) return "$n B"
        val exp = (ln(n.toDouble()) / ln(1024.0)).toInt().coerceAtMost(units.lastIndex)
        val v = n / 1024.0.pow(exp)
        return if (v >= 100) String.format(Locale.ROOT, "%.0f %s", v, units[exp])
        else String.format(Locale.ROOT, "%.1f %s", v, units[exp])
    }

    /** Transfer speed, e.g. "12.3 MB/s". */
    fun rate(bytesPerSecond: Double): String = if (bytesPerSecond <= 0) "" else bytes(bytesPerSecond.toLong()) + "/s"

    /** Time left as "3 min" / "45 s"; empty when unknown. */
    fun eta(remaining: Long, bytesPerSecond: Double): String {
        if (bytesPerSecond <= 1 || remaining <= 0) return ""
        val s = (remaining / bytesPerSecond).toLong()
        return when {
            s < 60 -> "$s s"
            s < 3600 -> "${s / 60} min"
            else -> "${s / 3600} h ${(s % 3600) / 60} min"
        }
    }

    /** "just now", "5 min ago", "3 h ago", "yesterday", then a short date. */
    fun relative(t: Instant?, now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault()): String {
        if (t == null) return ""
        val s = abs(now.epochSecond - t.epochSecond)
        return when {
            s < 60 -> "just now"
            s < 3600 -> "${s / 60} min ago"
            s < 86_400 -> "${s / 3600} h ago"
            s < 172_800 -> "yesterday"
            else -> DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withZone(zone).format(t)
        }
    }

    fun dateTime(t: Instant?, zone: ZoneId = ZoneId.systemDefault()): String =
        if (t == null) "" else DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withZone(zone).format(t)

    /** Share-relative path for display: "." is the share root. */
    fun location(path: String): String = if (path == "." || path.isEmpty()) "Home" else path
}

/** Path helpers for Strata's share-relative, forward-slash paths ("." is the root). */
object Paths {
    fun join(dir: String, name: String): String = if (dir == "." || dir.isEmpty()) name else "$dir/$name"
    fun parent(path: String): String = path.substringBeforeLast('/', ".").ifEmpty { "." }
    fun name(path: String): String = if (path == ".") "Home" else path.substringAfterLast('/')

    /** "a/b/c" → [".", "a", "a/b", "a/b/c"], for breadcrumbs. */
    fun crumbs(path: String): List<String> {
        if (path == "." || path.isEmpty()) return listOf(".")
        val parts = path.split('/')
        return listOf(".") + parts.indices.map { parts.subList(0, it + 1).joinToString("/") }
    }

    /** True when [path] is [dir] or inside it, so a folder can't be moved into itself. */
    fun isWithin(path: String, dir: String): Boolean = path == dir || path.startsWith("$dir/")
}
