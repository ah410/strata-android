package com.arceusvault.strata.core.network

import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.X509TrustManager

class TofuTrustManagerTest {
    private val root = HeldCertificate.Builder().certificateAuthority(0).commonName("Test Root").build()
    private val caSigned = HeldCertificate.Builder().commonName("strata.example").signedBy(root).build()
    private val selfSigned = HeldCertificate.Builder().commonName("localhost").build()
    private val otherSelfSigned = HeldCertificate.Builder().commonName("localhost").build()

    // Stands in for the platform trust store: trusts only our test root.
    private val system: X509TrustManager = HandshakeCertificates.Builder().addTrustedCertificate(root.certificate).build().trustManager

    private fun chain(vararg c: HeldCertificate) = c.map { it.certificate }.toTypedArray<X509Certificate>()
    private fun pin(c: HeldCertificate) = ServerCertificate.from(c.certificate).let { CertTrust.Pinned(it.spkiSha256, it.certSha256) }

    private fun rejection(tm: TofuTrustManager, vararg c: HeldCertificate): UntrustedCertificateException.Reason? = try {
        tm.checkServerTrusted(chain(*c), "ECDHE_ECDSA")
        null
    } catch (e: UntrustedCertificateException) {
        e.reason
    }

    @Test
    fun `first connect accepts a CA chain`() = assertEquals(null, rejection(TofuTrustManager(system, null), caSigned, root))

    @Test
    fun `first connect asks about a self-signed cert`() =
        assertEquals(UntrustedCertificateException.Reason.FIRST_USE, rejection(TofuTrustManager(system, null), selfSigned))

    @Test
    fun `pinned key must match exactly, even against a CA-valid cert`() {
        val tm = TofuTrustManager(system, pin(selfSigned))
        assertEquals(null, rejection(tm, selfSigned))
        assertEquals(UntrustedCertificateException.Reason.CHANGED, rejection(tm, otherSelfSigned))
        assertEquals(UntrustedCertificateException.Reason.CHANGED, rejection(tm, caSigned, root))
    }

    @Test
    fun `CA-verified server switching to self-signed is CHANGED, not a fresh prompt`() =
        assertEquals(UntrustedCertificateException.Reason.CHANGED, rejection(TofuTrustManager(system, CertTrust.CaVerified), selfSigned))

    @Test
    fun `expired pinned cert is rejected`() {
        val expired = HeldCertificate.Builder().commonName("localhost").validityInterval(0, 1).build()
        assertThrows(CertificateException::class.java) { TofuTrustManager(system, pin(expired)).checkServerTrusted(chain(expired), "RSA") }
    }

    @Test
    fun `client certificates are never trusted`() {
        assertThrows(CertificateException::class.java) { TofuTrustManager(system, null).checkClientTrusted(chain(selfSigned), "RSA") }
    }
}
