package com.arceusvault.strata.core.network

import okhttp3.Cookie
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ParseOriginTest {
    @Test
    fun `adds https and strips path, query and trailing slash`() {
        assertEquals("https://nas.local:30533/", parseOrigin("nas.local:30533")?.toString())
        assertEquals("https://strata.example.com/", parseOrigin(" https://strata.example.com/files?x=1 ")?.toString())
        assertEquals("https://192.168.0.10:8443/", parseOrigin("192.168.0.10:8443/")?.toString())
    }

    @Test
    fun `refuses cleartext, credentials and junk`() {
        assertNull(parseOrigin("http://nas.local"))
        assertNull(parseOrigin("HTTP://nas.local"))
        assertNull(parseOrigin("https://user:pw@nas.local"))
        assertNull(parseOrigin("ftp://nas.local"))
        assertNull(parseOrigin(""))
    }
}

class SessionCookieJarTest {
    private val origin = "https://nas.local:30533/".toHttpUrl()

    private fun cookie(name: String, value: String = "token", secure: Boolean = true, maxAge: Long = 3600) =
        Cookie.Builder().name(name).value(value).hostOnlyDomain("nas.local").path("/").apply { if (secure) secure() }
            .expiresAt(System.currentTimeMillis() + maxAge * 1000).build()

    @Test
    fun `keeps only the secure session cookie from the configured origin`() {
        val jar = SessionCookieJar(origin)
        jar.saveFromResponse("https://nas.local:30533/api/login".toHttpUrl(), listOf(cookie("tracking"), cookie(SESSION_COOKIE, secure = false)))
        assertNull(jar.value)
        jar.saveFromResponse("https://evil.example/api/login".toHttpUrl(), listOf(cookie(SESSION_COOKIE)))
        assertNull(jar.value)
        jar.saveFromResponse("https://nas.local:30533/api/login".toHttpUrl(), listOf(cookie(SESSION_COOKIE, "abc")))
        assertEquals("abc", jar.value)
    }

    @Test
    fun `never sends the session to another host or port`() {
        val jar = SessionCookieJar(origin).apply { value = "abc" }
        assertEquals(1, jar.loadForRequest("https://nas.local:30533/api/list".toHttpUrl()).size)
        assertTrue(jar.loadForRequest("https://nas.local:8443/api/list".toHttpUrl()).isEmpty())
        assertTrue(jar.loadForRequest("https://other.local:30533/api/list".toHttpUrl()).isEmpty())
    }

    @Test
    fun `an expired cookie from logout clears the session`() {
        var changed: String? = "unset"
        val jar = SessionCookieJar(origin).apply { value = "abc"; onChange = { changed = it } }
        jar.saveFromResponse("https://nas.local:30533/api/logout".toHttpUrl(), listOf(cookie(SESSION_COOKIE, "", maxAge = -10)))
        assertNull(jar.value)
        assertNull(changed)
    }
}
