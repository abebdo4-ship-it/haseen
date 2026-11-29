package com.haseen.guard.adb

import android.content.Context
import android.os.Build
import io.github.muntashirakon.adb.AbsAdbConnectionManager
import org.bouncycastle.asn1.ASN1EncodableVector
import org.bouncycastle.asn1.ASN1Integer
import org.bouncycastle.asn1.DERBitString
import org.bouncycastle.asn1.DERNull
import org.bouncycastle.asn1.DERSequence
import org.bouncycastle.asn1.pkcs.PKCSObjectIdentifiers
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.asn1.x509.AlgorithmIdentifier
import org.bouncycastle.asn1.x509.SubjectPublicKeyInfo
import org.bouncycastle.asn1.x509.Time
import org.bouncycastle.asn1.x509.V3TBSCertificateGenerator
import java.io.File
import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.Signature
import java.security.cert.Certificate
import java.security.cert.CertificateFactory
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Date

/**
 * Haseen's own ADB client identity: an RSA key and a self-signed certificate, made once and kept in the
 * app's private storage. Pairing with Wireless debugging teaches the phone's adbd to trust this key.
 */
class HaseenAdb private constructor(
    private val key: PrivateKey,
    private val cert: Certificate,
) : AbsAdbConnectionManager() {
    init {
        api = Build.VERSION.SDK_INT
    }

    override fun getPrivateKey(): PrivateKey = key
    override fun getCertificate(): Certificate = cert
    override fun getDeviceName(): String = "Haseen"

    companion object {
        @Volatile
        private var instance: HaseenAdb? = null

        @Synchronized
        fun get(context: Context): HaseenAdb = instance ?: create(context).also { instance = it }

        /** Drops the live connection so the next use connects afresh. */
        @Synchronized
        fun reset() {
            runCatching { instance?.disconnect() }
            instance = null
        }

        private fun create(context: Context): HaseenAdb {
            val dir = File(context.filesDir, "adb").apply { mkdirs() }
            val keyFile = File(dir, "key.pk8")
            val certFile = File(dir, "cert.der")
            if (keyFile.exists() && certFile.exists()) {
                runCatching {
                    val key = KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(keyFile.readBytes()))
                    val cert = CertificateFactory.getInstance("X.509").generateCertificate(certFile.inputStream())
                    return HaseenAdb(key, cert)
                }
            }
            val pair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
            val cert = selfSigned(pair.public.encoded, pair.private)
            keyFile.writeBytes(pair.private.encoded)
            certFile.writeBytes(cert.encoded)
            return HaseenAdb(pair.private, cert)
        }

        /** A minimal X.509 v3 certificate signed by its own key, built from BouncyCastle's ASN.1 classes. */
        internal fun selfSigned(publicKey: ByteArray, privateKey: PrivateKey): Certificate {
            val now = System.currentTimeMillis()
            val name = X500Name("CN=Haseen")
            val algorithm = AlgorithmIdentifier(PKCSObjectIdentifiers.sha256WithRSAEncryption, DERNull.INSTANCE)
            val tbs = V3TBSCertificateGenerator().apply {
                setSerialNumber(ASN1Integer(BigInteger.valueOf(now)))
                setIssuer(name)
                setSubject(name)
                setStartDate(Time(Date(now - 24 * 3600_000L)))
                setEndDate(Time(Date(now + 30L * 365 * 24 * 3600_000L)))
                setSubjectPublicKeyInfo(SubjectPublicKeyInfo.getInstance(publicKey))
                setSignature(algorithm)
            }.generateTBSCertificate()
            val signature = Signature.getInstance("SHA256withRSA").run {
                initSign(privateKey)
                update(tbs.encoded)
                sign()
            }
            val der = DERSequence(ASN1EncodableVector().apply {
                add(tbs)
                add(algorithm)
                add(DERBitString(signature))
            }).encoded
            return CertificateFactory.getInstance("X.509").generateCertificate(der.inputStream())
        }
    }
}
