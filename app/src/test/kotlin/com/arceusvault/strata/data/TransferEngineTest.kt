package com.arceusvault.strata.data

import com.arceusvault.strata.data.transfer.DownloadEngine
import com.arceusvault.strata.data.transfer.UploadEngine
import com.arceusvault.strata.data.transfer.UploadSource
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayOutputStream

class TransferEngineTest {
    private val fake = FakeStrata()
    private val api = fake.api()
    private val payload = ByteArray(3 * (1 shl 20) + 123) { (it * 31).toByte() }
    private val source = object : UploadSource {
        override val name = "big.bin"
        override val size = payload.size.toLong()
        override fun open() = payload.inputStream()
    }

    @Before
    fun signIn() = runBlocking { api.login(fake.passphrase.toCharArray()) }

    @After
    fun tearDown() = fake.close()

    private fun engine() = UploadEngine(api, backoffMillis = 1)

    @Test
    fun `uploads in chunks and finishes`() = runBlocking {
        var last = 0L
        val saved = engine().upload("docs", "big.bin", source, onProgress = { last = it })
        assertEquals("docs/big.bin", saved)
        assertArrayEquals(payload, fake.uploaded["u1"])
        assertEquals(payload.size.toLong(), last)
    }

    @Test
    fun `a proxy's 413 halves the chunk until it fits`() = runBlocking {
        fake.proxyLimit = 1L shl 20
        val e = engine()
        e.upload("docs", "big.bin", source)
        assertArrayEquals(payload, fake.uploaded["u1"])
        assertTrue("chunk cap ${e.chunkCap}", e.chunkCap <= fake.proxyLimit)
    }

    @Test
    fun `a dropped connection resumes from the server's offset`() = runBlocking {
        fake.proxyLimit = 1L shl 20 // several chunks, so a drop lands mid-file
        fake.dropAfterChunk = 2
        engine().upload("docs", "big.bin", source)
        assertArrayEquals(payload, fake.uploaded["u1"])
    }

    @Test
    fun `downloads resume with a Range request`() = runBlocking {
        fake.cutDownloadAt = 100
        val out = ByteArrayOutputStream()
        val target = com.arceusvault.strata.data.transfer.DownloadTarget { append -> if (!append) out.reset(); out }
        val written = DownloadEngine(api, backoffMillis = 1).download(api.downloadUrl("docs/a.bin"), target, resumable = true) { _, _ -> }
        assertEquals(1000L, written)
        assertArrayEquals(ByteArray(1000) { (it % 251).toByte() }, out.toByteArray())
        assertTrue(fake.requests.any { it.headers["Range"] == "bytes=100-" })
    }
}
