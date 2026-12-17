package com.arceusvault.strata.data

import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StrataApiTest {
    private val fake = FakeStrata()
    private val api = fake.api()

    @After
    fun tearDown() = fake.close()

    private fun fails(block: suspend () -> Unit): ApiException =
        runCatching { runBlocking { block() } }.exceptionOrNull() as? ApiException ?: error("expected ApiException")

    @Test
    fun `signs in over the pinned self-signed cert and uses the session`() = runBlocking {
        assertTrue(api.health())
        assertEquals(401, api.sessionStatus())
        api.login(fake.passphrase.toCharArray())
        assertEquals(200, api.sessionStatus())
        assertEquals("docs/a.txt", api.list("docs").entries.single().path)
    }

    @Test
    fun `wrong passphrase is a 401 with Strata's own message`() {
        val e = fails { api.login("nope".toCharArray()) }
        assertEquals(401, e.status)
        assertEquals("Wrong passphrase", e.message)
    }

    @Test
    fun `every request carries the CSRF header and a generic user agent`() = runBlocking {
        api.login(fake.passphrase.toCharArray())
        api.list(".")
        assertTrue(fake.requests.all { it.headers["X-Strata"] == "1" })
        assertTrue(fake.requests.all { it.headers["User-Agent"] == "Strata-Android" })
        // No browser fetch metadata, which Strata would check.
        assertTrue(fake.requests.none { it.headers["Origin"] != null || it.headers["Sec-Fetch-Site"] != null })
    }

    @Test
    fun `stale text saves surface as 409`() {
        runBlocking { api.login(fake.passphrase.toCharArray()) }
        assertEquals(409, fails { api.writeText("docs/a.txt", "v1", "new") }.status)
    }

    @Test
    fun `proxy HTML errors become plain explanations`() {
        assertEquals("Strata didn't answer in time (the proxy returned 502)", StrataApi.errorText(502, "<html>Bad gateway</html>", "text/html"))
        assertEquals("The reverse proxy in front of Strata rejected the request as too large", StrataApi.errorText(413, "<html>", "text/html"))
        assertTrue(StrataApi.errorText(421, "", "").contains("STRATA_HOSTS"))
        assertEquals("Destination already exists", StrataApi.errorText(400, "destination already exists", "text/plain; charset=utf-8"))
    }

    @Test
    fun `signed-out statuses are recognised`() {
        assertTrue(ApiException(401, "").signedOut)
        assertTrue(ApiException(428, "").signedOut)
        assertFalse(ApiException(403, "").signedOut)
    }

    @Test
    fun `go zero time means never`() {
        assertEquals(null, parseTime("0001-01-01T00:00:00Z"))
        assertEquals(1764583200L, parseTime("2025-12-01T10:00:00Z")?.epochSecond)
    }
}
