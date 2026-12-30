package com.joe.watchbeam.crypto

import java.io.ByteArrayInputStream
import java.io.File
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.spec.PKCS8EncodedKeySpec

/**
 * Persists a stable 2048-bit RSA keypair + X.509 certificate in private storage so the
 * paired Galaxy Watch8 recognizes WatchBeam across sessions without re-pairing.
 */
class AdbKeyManager(private val storageDir: File) {

    data class AdbIdentity(
        val privateKey: PrivateKey,
        val certificate: X509Certificate
    )

    private val keyFile = File(storageDir, "watchbeam_adb_key.pk8")
    private val certFile = File(storageDir, "watchbeam_adb_cert.der")

    @Synchronized
    fun getOrCreateIdentity(commonName: String = "WatchBeam"): AdbIdentity {
        if (keyFile.exists() && certFile.exists()) {
            runCatching {
                val kf = KeyFactory.getInstance("RSA")
                val privateKey = kf.generatePrivate(PKCS8EncodedKeySpec(keyFile.readBytes()))
                val cf = CertificateFactory.getInstance("X.509")
                val cert = cf.generateCertificate(ByteArrayInputStream(certFile.readBytes())) as X509Certificate
                cert.checkValidity()
                return AdbIdentity(privateKey, cert)
            }
        }
        return regenerateIdentity(commonName)
    }

    @Synchronized
    fun regenerateIdentity(commonName: String = "WatchBeam"): AdbIdentity {
        if (!storageDir.exists()) storageDir.mkdirs()

        val kpg = KeyPairGenerator.getInstance("RSA")
        kpg.initialize(2048, SecureRandom())
        val pair = kpg.generateKeyPair()
        val cert = SelfSignedCertGenerator.generate(pair, commonName = commonName)

        keyFile.writeBytes(pair.private.encoded)
        certFile.writeBytes(cert.encoded)
        // Restrict permissions to owner only on Linux/Android
        keyFile.setReadable(false, false)
        keyFile.setReadable(true, true)
        keyFile.setWritable(false, false)
        keyFile.setWritable(true, true)

        return AdbIdentity(pair.private, cert)
    }
}
