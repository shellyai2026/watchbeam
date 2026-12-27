package com.joe.watchbeam.crypto

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.math.BigInteger
import java.security.KeyPair
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Pure JCA ASN.1 DER X.509 v3 self-signed certificate generator (SHA256withRSA).
 * Works identically on Android (API 26-36) and standard JVM unit tests without
 * relying on BouncyCastle bcpkix or hidden sun.security APIs.
 */
object SelfSignedCertGenerator {

    // OIDs in DER content bytes
    private val OID_SHA256_WITH_RSA = oid(1, 2, 840, 113549, 1, 1, 11)
    private val OID_COMMON_NAME = oid(2, 5, 4, 3)
    private val OID_SUBJECT_KEY_ID = oid(2, 5, 29, 14)

    fun generate(
        keyPair: KeyPair,
        commonName: String = "WatchBeam",
        validityDays: Long = 3650L
    ): X509Certificate {
        val now = Date(System.currentTimeMillis() - 60_000L) // slight backdate for clock skew
        val notAfter = Date(now.time + validityDays * 86_400_000L)
        val serial = BigInteger(63, SecureRandom()).abs().add(BigInteger.ONE)

        val tbs = buildTbsCertificate(
            serial = serial,
            subjectCn = commonName,
            notBefore = now,
            notAfter = notAfter,
            publicKey = keyPair.public
        )

        val signatureBytes = signSha256WithRsa(tbs, keyPair.private)
        val certDer = derSequence(
            tbs,
            algorithmIdentifierSha256WithRsa(),
            derBitString(signatureBytes)
        )

        val cf = CertificateFactory.getInstance("X.509")
        return cf.generateCertificate(ByteArrayInputStream(certDer)) as X509Certificate
    }

    private fun buildTbsCertificate(
        serial: BigInteger,
        subjectCn: String,
        notBefore: Date,
        notAfter: Date,
        publicKey: PublicKey
    ): ByteArray {
        val version = derContextExplicit(0, derInteger(BigInteger.valueOf(2))) // v3 = 2
        val serialDer = derInteger(serial)
        val sigAlg = algorithmIdentifierSha256WithRsa()
        val name = derName(subjectCn)
        val validity = derSequence(derTime(notBefore), derTime(notAfter))
        val spki = publicKey.encoded // already ASN.1 DER SubjectPublicKeyInfo

        // SubjectKeyIdentifier extension (SHA-1 of SubjectPublicKeyInfo)
        val skiHash = MessageDigest.getInstance("SHA-1").digest(spki)
        val skiExt = derSequence(
            OID_SUBJECT_KEY_ID,
            derOctetString(derOctetString(skiHash))
        )
        val extensions = derContextExplicit(3, derSequence(skiExt))

        return derSequence(
            version,
            serialDer,
            sigAlg,
            name,      // issuer
            validity,
            name,      // subject (self-signed)
            spki,
            extensions
        )
    }

    private fun signSha256WithRsa(data: ByteArray, privateKey: PrivateKey): ByteArray {
        val sig = Signature.getInstance("SHA256withRSA")
        sig.initSign(privateKey)
        sig.update(data)
        return sig.sign()
    }

    private fun algorithmIdentifierSha256WithRsa(): ByteArray {
        return derSequence(OID_SHA256_WITH_RSA, byteArrayOf(0x05, 0x00)) // OID + NULL
    }

    private fun derName(cn: String): ByteArray {
        val atv = derSequence(OID_COMMON_NAME, derUtf8String(cn))
        val rdn = derTag(0x31, atv) // SET
        return derSequence(rdn)
    }

    private fun derTime(date: Date): ByteArray {
        val yearFmt = SimpleDateFormat("yyyy", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
        val year = yearFmt.format(date).toInt()
        return if (year in 1950..2049) {
            val fmt = SimpleDateFormat("yyMMddHHmmss'Z'", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
            derTag(0x17, fmt.format(date).toByteArray(Charsets.US_ASCII)) // UTCTime
        } else {
            val fmt = SimpleDateFormat("yyyyMMddHHmmss'Z'", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
            derTag(0x18, fmt.format(date).toByteArray(Charsets.US_ASCII)) // GeneralizedTime
        }
    }

    private fun derSequence(vararg items: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        for (item in items) out.write(item)
        return derTag(0x30, out.toByteArray())
    }

    private fun derContextExplicit(tagNumber: Int, content: ByteArray): ByteArray {
        return derTag(0xA0 or tagNumber, content)
    }

    private fun derInteger(value: BigInteger): ByteArray {
        return derTag(0x02, value.toByteArray())
    }

    private fun derBitString(bytes: ByteArray): ByteArray {
        val out = ByteArray(bytes.size + 1)
        out[0] = 0x00 // 0 unused bits
        System.arraycopy(bytes, 0, out, 1, bytes.size)
        return derTag(0x03, out)
    }

    private fun derOctetString(bytes: ByteArray): ByteArray {
        return derTag(0x04, bytes)
    }

    private fun derUtf8String(text: String): ByteArray {
        return derTag(0x0C, text.toByteArray(Charsets.UTF_8))
    }

    private fun oid(vararg arcs: Int): ByteArray {
        require(arcs.size >= 2)
        val out = ByteArrayOutputStream()
        out.write(arcs[0] * 40 + arcs[1])
        for (i in 2 until arcs.size) {
            encodeBase128(out, arcs[i])
        }
        return derTag(0x06, out.toByteArray())
    }

    private fun encodeBase128(out: ByteArrayOutputStream, value: Int) {
        if (value == 0) {
            out.write(0)
            return
        }
        val buf = ByteArray(5)
        var pos = 5
        var v = value
        while (v > 0) {
            pos--
            buf[pos] = (v and 0x7F).toByte()
            v = v ushr 7
        }
        for (i in pos until 4) {
            buf[i] = (buf[i].toInt() or 0x80).toByte()
        }
        out.write(buf, pos, 5 - pos)
    }

    private fun derTag(tag: Int, content: ByteArray): ByteArray {
        val lenBytes = derLength(content.size)
        val out = ByteArray(1 + lenBytes.size + content.size)
        out[0] = tag.toByte()
        System.arraycopy(lenBytes, 0, out, 1, lenBytes.size)
        System.arraycopy(content, 0, out, 1 + lenBytes.size, content.size)
        return out
    }

    private fun derLength(length: Int): ByteArray {
        if (length < 128) return byteArrayOf(length.toByte())
        val tmp = ByteArray(4)
        var pos = 4
        var v = length
        while (v > 0) {
            pos--
            tmp[pos] = (v and 0xFF).toByte()
            v = v ushr 8
        }
        val count = 4 - pos
        val out = ByteArray(1 + count)
        out[0] = (0x80 or count).toByte()
        System.arraycopy(tmp, pos, out, 1, count)
        return out
    }
}
