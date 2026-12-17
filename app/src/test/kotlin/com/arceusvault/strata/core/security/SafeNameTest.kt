package com.arceusvault.strata.core.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SafeNameTest {
    @Test
    fun `hostile names are neutralised`() {
        assertEquals("file", SafeName.component(".."))
        assertEquals("file", SafeName.component("."))
        assertEquals("file", SafeName.component(".strata"))
        assertEquals("file", SafeName.component(null))
        assertEquals(".._.._etc_passwd", SafeName.component("../../etc/passwd"))
        assertEquals("a_b", SafeName.component("a\\b"))
        assertEquals("ab", SafeName.component("a\u0000b\u0007"))
    }

    @Test
    fun `long names keep their extension and stay within 255 bytes`() {
        val name = "é".repeat(200) + ".pdf"
        val out = SafeName.component(name)
        assertTrue(out.toByteArray().size <= 255)
        assertTrue(out.endsWith(".pdf"))
    }

    @Test
    fun `surrogate pairs are never cut in half`() {
        val out = SafeName.component("😀".repeat(100) + ".txt")
        assertTrue(out.toByteArray().size <= 255)
        assertTrue(out.none { it.isSurrogate() } || out.zipWithNext().all { (a, b) -> !a.isHighSurrogate() || b.isLowSurrogate() })
    }

    @Test
    fun `relative paths are cleaned per component and depth-limited`() {
        assertEquals("Photos/file/x.jpg", SafeName.relative(listOf("Photos", "..", "x.jpg")))
        assertNull(SafeName.relative(List(65) { "d" }))
    }

    @Test
    fun `numbered keeps the extension`() {
        assertEquals("report (2).pdf", SafeName.numbered("report.pdf", 2))
        assertEquals("Photos (3)", SafeName.numbered("Photos", 3))
    }
}
