package com.joe.watchbeam.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.security.KeyPairGenerator
import java.security.SecureRandom
import java.security.interfaces.RSAPublicKey

class SelfSignedCertAndKeyManagerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun generatesValidX509v3SelfSignedCertificate() {
        val kpg = KeyPairGenerator.getInstance("RSA")
        kpg.initialize(2048, SecureRandom())
        val pair = kpg.generateKeyPair()

        val cert = SelfSignedCertGenerator.generate(pair, commonName = "WatchBeam")
        cert.checkValidity()
        cert.verify(pair.public)

        assertEquals(3, cert.version)
        assertTrue(cert.subjectX500Principal.name.contains("CN=WatchBeam"))
        assertEquals(cert.subjectX500Principal, cert.issuerX500Principal)
        assertEquals(2048, (cert.publicKey as RSAPublicKey).modulus.bitLength())
        // SubjectKeyIdentifier extension OID 2.5.29.14
        assertNotNull(cert.getExtensionValue("2.5.29.14"))
    }

    @Test
    fun keyManagerPersistsAndReloadsIdenticalIdentity() {
        val dir = tempFolder.newFolder("identity")
        val manager1 = AdbKeyManager(dir)
        val id1 = manager1.getOrCreateIdentity("WatchBeam")

        val manager2 = AdbKeyManager(dir)
        val id2 = manager2.getOrCreateIdentity("WatchBeam")

        assertArrayEquals(id1.privateKey.encoded, id2.privateKey.encoded)
        assertArrayEquals(id1.certificate.encoded, id2.certificate.encoded)
        id2.certificate.verify(id2.certificate.publicKey)

        // Rotating identity produces a fresh keypair
        val id3 = manager2.regenerateIdentity("WatchBeam")
        assertTrue(!id1.privateKey.encoded.contentEquals(id3.privateKey.encoded))
    }
}
