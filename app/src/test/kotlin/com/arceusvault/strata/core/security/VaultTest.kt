package com.arceusvault.strata.core.security

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import javax.crypto.AEADBadTagException
import javax.crypto.KeyGenerator

class VaultTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val json = Json { ignoreUnknownKeys = true }
    private fun key() = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val session = SavedSession("https://nas.local:30533/", "pL3xKq9vR2mT8wY5zA1cE7gH4jN6sU0b", 1_700_000_000_000)

    @Test
    fun `round trip, and nothing readable on disk`() {
        val file = tmp.root.resolve("session.bin")
        val k = key()
        val vault = Vault.session(file, { k }, json)
        assertNull(vault.read())
        vault.write(session)
        assertFalse(file.readText().contains("pL3xKq9v"))
        assertEquals(session, vault.read())
    }

    @Test
    fun `a different key can't open it`() {
        val file = tmp.root.resolve("session.bin")
        Vault.session(file, { key() }, json).write(session)
        val other = key()
        assertThrows(AEADBadTagException::class.java) { Vault.session(file, { other }, json).read() }
    }

    @Test
    fun `delete forgets the session`() {
        val k = key()
        val vault = Vault.session(tmp.root.resolve("session.bin"), { k }, json)
        vault.write(session)
        vault.delete()
        assertNull(vault.read())
    }
}
