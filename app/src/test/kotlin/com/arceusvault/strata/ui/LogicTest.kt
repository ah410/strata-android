package com.arceusvault.strata.ui

import com.arceusvault.strata.data.Entry
import com.arceusvault.strata.data.SortKey
import com.arceusvault.strata.ui.browser.Action
import com.arceusvault.strata.ui.browser.OpenWith
import com.arceusvault.strata.ui.browser.actionsFor
import com.arceusvault.strata.ui.browser.freeCopyName
import com.arceusvault.strata.ui.browser.naturalCompare
import com.arceusvault.strata.ui.browser.openWith
import com.arceusvault.strata.ui.browser.sortEntries
import com.arceusvault.strata.ui.components.Format
import com.arceusvault.strata.ui.components.Paths
import com.arceusvault.strata.ui.editor.columnName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LogicTest {
    private fun f(name: String, kind: String = "file", size: Long = 0, modified: String = "2026-01-01T00:00:00Z") = Entry(name, name, false, size, modified, kind)
    private fun d(name: String) = Entry(name, name, true, 0, "2026-01-01T00:00:00Z", "folder")

    @Test
    fun `folders first, natural name order`() {
        val sorted = sortEntries(listOf(f("file10"), d("b"), f("file2"), d("A"), f("File1")), SortKey.NAME, false)
        assertEquals(listOf("A", "b", "File1", "file2", "file10"), sorted.map { it.name })
        assertTrue(naturalCompare("x2", "x10") < 0)
        assertTrue(naturalCompare("x010", "x9") > 0)
    }

    @Test
    fun `size sort descending keeps folders on top`() {
        val sorted = sortEntries(listOf(f("small", size = 1), d("dir"), f("big", size = 9)), SortKey.SIZE, true)
        assertEquals(listOf("dir", "big", "small"), sorted.map { it.name })
    }

    @Test
    fun `pasted duplicates get copy names like the web UI`() {
        assertEquals("a.txt", freeCopyName("a.txt", setOf(), false))
        assertEquals("a (copy).txt", freeCopyName("a.txt", setOf("a.txt"), false))
        assertEquals("a (copy 2).txt", freeCopyName("a.txt", setOf("a.txt", "a (copy).txt"), false))
        assertEquals("v1.0 (copy)", freeCopyName("v1.0", setOf("v1.0"), true))
    }

    @Test
    fun `files open where the web UI opens them`() {
        assertEquals(OpenWith.VIEWER, openWith(f("a.jpg", "image")))
        assertEquals(OpenWith.TEXT_EDITOR, openWith(f("a.csv", "csv")))
        assertEquals(OpenWith.SHEET_EDITOR, openWith(f("a.xlsx", "sheet")))
        assertEquals(OpenWith.PREVIEW, openWith(f("a.docx", "doc")))
        assertEquals(OpenWith.DOWNLOAD, openWith(f("a.exe")))
        assertEquals(OpenWith.FOLDER, openWith(d("x")))
    }

    @Test
    fun `actions depend on the selection`() {
        val one = actionsFor(listOf(f("a.zip", "archive")), favorite = false, favoritesEnabled = true)
        assertTrue(Action.EXTRACT in one && Action.RENAME in one && Action.FAVORITE in one && Action.VERSIONS in one)
        val many = actionsFor(listOf(f("a"), f("b")), favorite = false, favoritesEnabled = true)
        assertFalse(Action.RENAME in many || Action.INFO in many || Action.FAVORITE in many)
        assertTrue(Action.SAVE in many && Action.DELETE in many)
        assertFalse(Action.FAVORITE in actionsFor(listOf(f("a")), false, favoritesEnabled = false))
        assertFalse(Action.OPEN_ELSEWHERE in actionsFor(listOf(d("x")), false, true))
    }

    @Test
    fun `paths and formatting`() {
        assertEquals(listOf(".", "a", "a/b"), Paths.crumbs("a/b"))
        assertEquals(".", Paths.parent("a"))
        assertEquals("a/b", Paths.join("a", "b"))
        assertEquals("b", Paths.join(".", "b"))
        assertTrue(Paths.isWithin("a/b/c", "a/b"))
        assertFalse(Paths.isWithin("a/bc", "a/b"))
        assertEquals("1.5 KB", Format.bytes(1536))
        assertEquals("512 B", Format.bytes(512))
        assertEquals("100 MB", Format.bytes(100L shl 20))
        assertEquals("2 min", Format.eta(120_000, 1000.0))
    }

    @Test
    fun `spreadsheet column names`() {
        assertEquals("A", columnName(1))
        assertEquals("Z", columnName(26))
        assertEquals("AA", columnName(27))
        assertEquals("AZ", columnName(52))
        assertEquals("BA", columnName(53))
    }
}
