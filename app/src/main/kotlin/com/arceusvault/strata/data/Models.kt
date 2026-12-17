package com.arceusvault.strata.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.time.Instant
import java.time.OffsetDateTime

// JSON shapes of Strata's API. Field names match the Go struct tags in strata/backend;
// see docs/api.md for which endpoint returns which.

/** What kind of file an entry is; drives the icon colour and which viewer opens it. */
enum class Kind {
    FOLDER, SHEET, CSV, IMAGE, PDF, VIDEO, AUDIO, TEXT, ARCHIVE, DOC, SLIDES, FILE;

    companion object {
        fun of(raw: String, isDir: Boolean): Kind =
            if (isDir) FOLDER else entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: FILE
    }
}

/** One file or folder. [path] is relative to the share root, with forward slashes. */
@Serializable
data class Entry(
    val name: String,
    val path: String,
    val isDir: Boolean = false,
    val size: Long = 0,
    val modified: String = "",
    val kind: String = "file",
) {
    val type: Kind get() = Kind.of(kind, isDir)
    val modifiedAt: Instant? get() = parseTime(modified)
}

@Serializable
data class Listing(val path: String, val entries: List<Entry> = emptyList())

@Serializable
data class Usage(val total: Long = 0, val free: Long = 0, val used: Long = 0)

/** A recently opened file: the entry plus when it was opened. */
@Serializable
data class RecentEntry(
    val name: String,
    val path: String,
    val isDir: Boolean = false,
    val size: Long = 0,
    val modified: String = "",
    val kind: String = "file",
    val opened: String = "",
) {
    fun toEntry() = Entry(name, path, isDir, size, modified, kind)
}

/** Favorites and recent files. [enabled] is false when Strata has no config volume. */
@Serializable
data class AppState(
    val enabled: Boolean = false,
    val favorites: List<Entry> = emptyList(),
    val recent: List<RecentEntry> = emptyList(),
)

@Serializable
data class SearchResult(val entries: List<Entry> = emptyList(), val truncated: Boolean = false)

@Serializable
data class TextFile(val content: String = "", val truncated: Boolean = false, val version: String = "")

@Serializable
data class TrashItem(
    val id: String,
    val path: String,
    val deleted: String = "",
    val size: Long = 0,
    val isDir: Boolean = false,
)

@Serializable
data class Version(val id: String, val time: String = "", val size: Long = 0)

/** The details panel for one file or folder. */
@Serializable
data class Info(
    val name: String,
    val path: String,
    val isDir: Boolean = false,
    val size: Long = 0,
    val modified: String = "",
    val kind: String = "file",
    val type: String = "",
    val items: Int = 0,
    val width: Int = 0,
    val height: Int = 0,
)

/** A server-side operation (extract, compress, checksum, duplicates). */
@Serializable
data class Job(
    val id: String,
    val kind: String = "",
    val state: String = "queued",
    val done: Long = 0,
    val total: Long = 0,
    val result: JsonElement? = null,
    val error: String? = null,
) {
    val finished: Boolean get() = state == "done" || state == "failed" || state == "canceled"
    val fraction: Float? get() = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else null

    /** The result when it is a plain string: the archive's folder, the zip's path, the checksum. */
    val resultText: String? get() = (result as? JsonPrimitive)?.contentOrNull
}

@Serializable
data class DupeGroup(val size: Long, val paths: List<String>, val wasted: Long)

/** A grid card's text peek: `text` uses [lines], `table` uses [rows], `doc`/`slides` use [blocks]. */
@Serializable
data class Preview(
    val type: String,
    val lines: List<String> = emptyList(),
    val rows: List<List<String>> = emptyList(),
    val blocks: List<Block> = emptyList(),
    val slides: Int = 0,
)

@Serializable
data class Block(val text: String, val heading: Boolean = false)

@Serializable
data class SizeEntry(
    val name: String,
    val path: String,
    val isDir: Boolean = false,
    val size: Long = 0,
    val files: Long = 0,
    val kind: String = "file",
) {
    val type: Kind get() = Kind.of(kind, isDir)
}

/** The storage dashboard for one folder, from Strata's last background scan. */
@Serializable
data class SizeReport(
    val ready: Boolean = false,
    val scanning: Boolean = false,
    val seen: Long = 0,
    val scanned: String = "",
    val path: String = ".",
    val size: Long = 0,
    val files: Long = 0,
    val hidden: Long = 0,
    val children: List<SizeEntry> = emptyList(),
    val largest: List<SizeEntry> = emptyList(),
    val kinds: Map<String, Long> = emptyMap(),
    val trash: Long = 0,
    val versions: Long = 0,
)

// ─── spreadsheets ───────────────────────────────────────────────────────────

@Serializable
data class CellStyle(
    val bold: Boolean = false,
    val italic: Boolean = false,
    val size: Int = 0,
    val color: String = "",
    val fill: String = "",
    val align: String = "",
    val family: String = "",
    val wrap: Boolean = false,
    val numFmt: String = "",
)

/** One non-empty cell. [col] and [row] are 1-based; [formula] has no leading '='. */
@Serializable
data class Cell(
    val ref: String,
    val col: Int,
    val row: Int,
    val value: String = "",
    val formula: String? = null,
    val style: CellStyle? = null,
)

@Serializable
data class Merge(val ref: String, val row: Int, val col: Int, val rowSpan: Int = 1, val colSpan: Int = 1)

@Serializable
data class ColumnWidth(val index: Int, val width: Double)

@Serializable
data class RowHeight(val index: Int, val height: Double)

/** One sheet of a workbook. [version] must be sent back on save so stale edits are refused. */
@Serializable
data class SheetGrid(
    val sheets: List<String> = emptyList(),
    val active: String = "",
    val cells: List<Cell> = emptyList(),
    val merges: List<Merge> = emptyList(),
    val columns: List<ColumnWidth> = emptyList(),
    val rows: List<RowHeight> = emptyList(),
    val maxRow: Int = 0,
    val maxCol: Int = 0,
    val truncated: Boolean = false,
    val version: String = "",
)

/** A cell edit. A [value] starting with '=' is a formula. */
@Serializable
data class SheetEdit(val ref: String, val value: String)

/** Go's zero time ("0001-01-01T00:00:00Z") means "never", so it maps to null. */
fun parseTime(s: String): Instant? = runCatching { OffsetDateTime.parse(s).toInstant() }
    .getOrNull()?.takeIf { it.epochSecond > 0 }
