package com.example.transport

import android.content.Context
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.math.BigInteger
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.interfaces.RSAPublicKey
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

/**
 * Minimal wire-level encoder/decoder and TLS client certificate helper
 * for the Android TV Remote Protocol v2 (_androidtvremote2._tcp., ports 6467/6466).
 */
object AndroidTvRemoteProtocol {

    const val PAIRING_PORT = 6467
    const val REMOTE_PORT = 6466

    // Protobuf helpers
    class ProtoWriter {
        private val out = ByteArrayOutputStream()

        fun writeVarint(value: Long) {
            var v = value
            while ((v and 0x7FL.inv()) != 0L) {
                out.write(((v and 0x7F) or 0x80).toInt())
                v = v ushr 7
            }
            out.write((v and 0x7F).toInt())
        }

        fun writeTag(fieldNumber: Int, wireType: Int) {
            writeVarint(((fieldNumber shl 3) or wireType).toLong())
        }

        fun writeInt32(fieldNumber: Int, value: Int) {
            writeTag(fieldNumber, 0)
            writeVarint(value.toLong())
        }

        fun writeBool(fieldNumber: Int, value: Boolean) {
            writeInt32(fieldNumber, if (value) 1 else 0)
        }

        fun writeString(fieldNumber: Int, value: String) {
            val bytes = value.toByteArray(Charsets.UTF_8)
            writeBytes(fieldNumber, bytes)
        }

        fun writeBytes(fieldNumber: Int, bytes: ByteArray) {
            writeTag(fieldNumber, 2)
            writeVarint(bytes.size.toLong())
            out.write(bytes)
        }

        fun writeMessage(fieldNumber: Int, build: ProtoWriter.() -> Unit) {
            val nested = ProtoWriter().apply(build).toByteArray()
            writeBytes(fieldNumber, nested)
        }

        fun toByteArray(): ByteArray = out.toByteArray()
    }

    data class ProtoField(
        val fieldNumber: Int,
        val wireType: Int,
        val varint: Long = 0,
        val bytes: ByteArray = ByteArray(0)
    )

    fun decodeFields(data: ByteArray): List<ProtoField> {
        val result = mutableListOf<ProtoField>()
        var idx = 0
        while (idx < data.size) {
            val (tag, nextIdx) = readVarint(data, idx) ?: break
            idx = nextIdx
            val fieldNum = (tag ushr 3).toInt()
            val wireType = (tag and 0x07).toInt()
            when (wireType) {
                0 -> {
                    val (v, nIdx) = readVarint(data, idx) ?: break
                    idx = nIdx
                    result.add(ProtoField(fieldNum, wireType, varint = v))
                }
                2 -> {
                    val (len, nIdx) = readVarint(data, idx) ?: break
                    idx = nIdx
                    val end = (idx + len.toInt()).coerceAtMost(data.size)
                    result.add(ProtoField(fieldNum, wireType, bytes = data.copyOfRange(idx, end)))
                    idx = end
                }
                5 -> idx = (idx + 4).coerceAtMost(data.size)
                1 -> idx = (idx + 8).coerceAtMost(data.size)
                else -> break
            }
        }
        return result
    }

    private fun readVarint(data: ByteArray, start: Int): Pair<Long, Int>? {
        var result = 0L
        var shift = 0
        var idx = start
        while (idx < data.size && shift < 64) {
            val b = data[idx++].toInt()
            result = result or ((b and 0x7F).toLong() shl shift)
            if ((b and 0x80) == 0) return result to idx
            shift += 7
        }
        return null
    }

    // Length-prefixed framing used by Android TV Remote v2
    fun writeFramedMessage(out: OutputStream, payload: ByteArray) {
        val lenWriter = ProtoWriter().apply { writeVarint(payload.size.toLong()) }.toByteArray()
        out.write(lenWriter)
        out.write(payload)
        out.flush()
    }

    fun readFramedMessage(input: InputStream): ByteArray? {
        var length = 0
        var shift = 0
        while (shift < 32) {
            val b = input.read()
            if (b < 0) return null
            length = length or ((b and 0x7F) shl shift)
            if ((b and 0x80) == 0) break
            shift += 7
        }
        if (length <= 0 || length > 65536) return null
        val buf = ByteArray(length)
        var readTotal = 0
        while (readTotal < length) {
            val r = input.read(buf, readTotal, length - readTotal)
            if (r < 0) return null
            readTotal += r
        }
        return buf
    }

    // Pairing Protocol v2 Messages
    fun buildPairingRequest(clientName: String = "Minister Remote"): ByteArray {
        return ProtoWriter().apply {
            writeInt32(1, 2) // protocol_version = 2
            writeInt32(2, 200) // STATUS_OK
            writeMessage(10) {
                writeString(1, "atvremote") // service_name
                writeString(2, clientName) // client_name
            }
        }.toByteArray()
    }

    fun buildPairingOptions(): ByteArray {
        return ProtoWriter().apply {
            writeInt32(1, 2)
            writeInt32(2, 200)
            writeMessage(20) {
                writeMessage(1) { // input_encodings
                    writeInt32(1, 3) // ENCODING_TYPE_HEXADECIMAL
                    writeInt32(2, 6) // symbol_length = 6
                }
                writeInt32(3, 1) // preferred_role = ROLE_TYPE_INPUT
            }
        }.toByteArray()
    }

    fun buildPairingConfiguration(): ByteArray {
        return ProtoWriter().apply {
            writeInt32(1, 2)
            writeInt32(2, 200)
            writeMessage(30) {
                writeMessage(1) { // encoding
                    writeInt32(1, 3) // HEXADECIMAL
                    writeInt32(2, 6) // 6 symbols
                }
                writeInt32(2, 1) // client_role = INPUT
            }
        }.toByteArray()
    }

    fun buildPairingSecret(
        clientCert: X509Certificate,
        serverCert: X509Certificate,
        hexPin: String
    ): ByteArray {
        val cleanPin = hexPin.trim().uppercase(Locale.US)
        val pinBytes = hexToBytes(cleanPin)
        require(pinBytes.size >= 3) { "PIN must be 6 hex characters" }

        val clientKey = clientCert.publicKey as RSAPublicKey
        val serverKey = serverCert.publicKey as RSAPublicKey

        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(stripLeadingZero(clientKey.modulus.toByteArray()))
        digest.update(stripLeadingZero(clientKey.publicExponent.toByteArray()))
        digest.update(stripLeadingZero(serverKey.modulus.toByteArray()))
        digest.update(stripLeadingZero(serverKey.publicExponent.toByteArray()))
        digest.update(pinBytes.copyOfRange(1, pinBytes.size))
        val secret = digest.digest()

        return ProtoWriter().apply {
            writeInt32(1, 2)
            writeInt32(2, 200)
            writeMessage(40) {
                writeBytes(1, secret)
            }
        }.toByteArray()
    }

    // Remote Protocol v2 Messages
    fun buildRemoteConfigure(): ByteArray {
        return ProtoWriter().apply {
            writeMessage(1) {
                writeInt32(1, 622) // supported features bitmask
                writeMessage(2) {
                    writeString(1, "Minister Remote")
                    writeString(2, "Minister")
                    writeInt32(3, 1)
                    writeString(4, "1.0")
                    writeString(5, "com.aistudio.ministerremote")
                    writeString(6, "1.0")
                }
            }
        }.toByteArray()
    }

    fun buildRemoteSetActive(features: Int = 622): ByteArray {
        return ProtoWriter().apply {
            writeMessage(2) {
                writeInt32(1, features)
            }
        }.toByteArray()
    }

    fun buildRemotePingResponse(val1: Int): ByteArray {
        return ProtoWriter().apply {
            writeMessage(9) {
                writeInt32(1, val1)
            }
        }.toByteArray()
    }

    fun buildRemoteKeyInject(keyCode: Int, direction: Int = 3): ByteArray {
        // direction: 1 = START_LONG, 2 = END_LONG, 3 = SHORT
        return ProtoWriter().apply {
            writeMessage(10) {
                writeInt32(1, keyCode)
                writeInt32(2, direction)
            }
        }.toByteArray()
    }

    fun buildRemoteAppLaunch(deepLink: String): ByteArray {
        return ProtoWriter().apply {
            writeMessage(90) {
                writeString(1, deepLink)
            }
        }.toByteArray()
    }

    fun buildRemoteImeBatchEdit(text: String): ByteArray {
        return ProtoWriter().apply {
            writeMessage(21) { // remote_ime_batch_edit
                writeInt32(1, 0) // ime_counter
                writeInt32(2, 0) // field_counter
                writeMessage(3) { // edit_info
                    writeInt32(1, 1) // insert
                    writeMessage(2) { // text_field_status
                        writeInt32(1, text.length)
                        writeInt32(2, text.length)
                        writeString(3, text)
                    }
                }
            }
        }.toByteArray()
    }

    private fun stripLeadingZero(bytes: ByteArray): ByteArray {
        return if (bytes.size > 1 && bytes[0] == 0.toByte()) bytes.copyOfRange(1, bytes.size) else bytes
    }

    private fun hexToBytes(hex: String): ByteArray {
        val clean = if (hex.length % 2 == 1) "0$hex" else hex
        return ByteArray(clean.length / 2) { i ->
            clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
    }

    // Minimal self-signed X.509v3 certificate & TLS context generator (no BouncyCastle needed)
    data class ClientTlsCredentials(
        val sslContext: SSLContext,
        val clientCertificate: X509Certificate
    )

    fun loadOrCreateTlsCredentials(context: Context): ClientTlsCredentials {
        val keyStoreFile = context.filesDir.resolve("minister_remote_client.p12")
        val password = charArrayOf('m', 'r', '2', '0', '2', '6')
        val alias = "minister_remote"

        val keyStore = KeyStore.getInstance("PKCS12")
        if (keyStoreFile.exists()) {
            runCatching {
                keyStoreFile.inputStream().use { keyStore.load(it, password) }
                val cert = keyStore.getCertificate(alias) as? X509Certificate
                if (cert != null) {
                    val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
                    kmf.init(keyStore, password)
                    val ssl = createSslContext(kmf)
                    return ClientTlsCredentials(ssl, cert)
                }
            }
        }

        val kpg = KeyPairGenerator.getInstance("RSA")
        kpg.initialize(2048, SecureRandom())
        val pair = kpg.generateKeyPair()
        val cert = buildSelfSignedX509Cert(pair, "CN=MinisterRemote")

        keyStore.load(null, password)
        keyStore.setKeyEntry(alias, pair.private, password, arrayOf(cert))
        runCatching {
            keyStoreFile.outputStream().use { keyStore.store(it, password) }
        }

        val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
        kmf.init(keyStore, password)
        val ssl = createSslContext(kmf)
        return ClientTlsCredentials(ssl, cert)
    }

    private fun createSslContext(kmf: KeyManagerFactory): SSLContext {
        val trustAll = arrayOf<TrustManager>(object : X509TrustManager {
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
            override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) = Unit
            override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) = Unit
        })
        return SSLContext.getInstance("TLS").apply {
            init(kmf.keyManagers, trustAll, SecureRandom())
        }
    }

    // Minimal DER ASN.1 X.509 certificate builder
    private fun buildSelfSignedX509Cert(pair: KeyPair, cn: String): X509Certificate {
        val now = System.currentTimeMillis()
        val notBefore = Date(now - 86_400_000L)
        val notAfter = Date(now + 10L * 365 * 86_400_000L)

        val sha256WithRsaOid = derSeq(
            derOid(intArrayOf(1, 2, 840, 113549, 1, 1, 11)),
            derNull()
        )
        val commonName = cn.removePrefix("CN=")
        val name = derSeq(
            derSet(
                derSeq(
                    derOid(intArrayOf(2, 5, 4, 3)),
                    derUtf8String(commonName)
                )
            )
        )
        val validity = derSeq(derUtcTime(notBefore), derUtcTime(notAfter))
        val serial = BigInteger(64, SecureRandom()).abs()
        val tbs = derSeq(
            derExplicit(0, derInteger(BigInteger.valueOf(2))), // v3
            derInteger(serial),
            sha256WithRsaOid,
            name,
            validity,
            name,
            pair.public.encoded
        )

        val sig = Signature.getInstance("SHA256withRSA").apply {
            initSign(pair.private)
            update(tbs)
        }.sign()

        val certDer = derSeq(tbs, sha256WithRsaOid, derBitString(sig))
        val cf = CertificateFactory.getInstance("X.509")
        return cf.generateCertificate(ByteArrayInputStream(certDer)) as X509Certificate
    }

    private fun derLength(len: Int): ByteArray {
        return when {
            len < 128 -> byteArrayOf(len.toByte())
            len < 256 -> byteArrayOf(0x81.toByte(), len.toByte())
            else -> byteArrayOf(0x82.toByte(), (len shr 8).toByte(), (len and 0xFF).toByte())
        }
    }

    private fun derWrap(tag: Int, content: ByteArray): ByteArray {
        val lenBytes = derLength(content.size)
        return ByteArray(1 + lenBytes.size + content.size).also {
            it[0] = tag.toByte()
            System.arraycopy(lenBytes, 0, it, 1, lenBytes.size)
            System.arraycopy(content, 0, it, 1 + lenBytes.size, content.size)
        }
    }

    private fun derSeq(vararg items: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        items.forEach { out.write(it) }
        return derWrap(0x30, out.toByteArray())
    }

    private fun derSet(vararg items: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        items.forEach { out.write(it) }
        return derWrap(0x31, out.toByteArray())
    }

    private fun derExplicit(tagNum: Int, content: ByteArray): ByteArray =
        derWrap(0xA0 + tagNum, content)

    private fun derInteger(value: BigInteger): ByteArray =
        derWrap(0x02, value.toByteArray())

    private fun derBitString(bytes: ByteArray): ByteArray {
        val prefixed = ByteArray(bytes.size + 1)
        prefixed[0] = 0
        System.arraycopy(bytes, 0, prefixed, 1, bytes.size)
        return derWrap(0x03, prefixed)
    }

    private fun derNull(): ByteArray = byteArrayOf(0x05, 0x00)

    private fun derUtf8String(value: String): ByteArray =
        derWrap(0x0C, value.toByteArray(Charsets.UTF_8))

    private fun derUtcTime(date: Date): ByteArray {
        val fmt = SimpleDateFormat("yyMMddHHmmss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return derWrap(0x17, fmt.format(date).toByteArray(Charsets.US_ASCII))
    }

    private fun derOid(parts: IntArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(parts[0] * 40 + parts[1])
        for (i in 2 until parts.size) {
            var v = parts[i]
            val stack = ArrayDeque<Byte>()
            stack.addFirst((v and 0x7F).toByte())
            v = v ushr 7
            while (v > 0) {
                stack.addFirst(((v and 0x7F) or 0x80).toByte())
                v = v ushr 7
            }
            stack.forEach { out.write(it.toInt()) }
        }
        return derWrap(0x06, out.toByteArray())
    }
}
