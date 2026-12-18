package com.example.network

import android.net.VpnService
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.DataInputStream
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.security.KeyFactory
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Arrays
import java.util.zip.ZipInputStream
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngine
import javax.net.ssl.SSLEngineResult
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager
import kotlin.concurrent.thread

data class ParsedOvpnConfig(
    val remoteHost: String,
    val remotePort: Int,
    val useTcp: Boolean,
    val cipherName: String,
    val authDigest: String,
    val caPem: String,
    val certPem: String,
    val keyPem: String,
    val requiresUserPass: Boolean
)

data class OpenVpnPushResult(
    val localIp: String = "10.8.0.2",
    val prefixLength: Int = 24,
    val dnsServers: List<String> = listOf("1.1.1.1", "8.8.8.8"),
    val negotiatedCipher: String = ""
)

object OpenVpnProtocolUtils {
    private const val P_CONTROL_HARD_RESET_CLIENT_V2 = 7
    private const val P_CONTROL_HARD_RESET_SERVER_V2 = 8
    private const val P_CONTROL_V1 = 4
    private const val P_ACK_V1 = 5
    private const val P_DATA_V1 = 6
    private const val P_DATA_V2 = 9

    fun parseOvpnConfig(ovpnText: String): ParsedOvpnConfig? {
        var host = ""
        var port = 1194
        var useTcp = false
        var cipher = "AES-128-CBC"
        var auth = "SHA1"
        var requiresUserPass = false

        val lines = ovpnText.lines()
        for (raw in lines) {
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#") || line.startsWith(";")) continue
            val parts = line.split(Regex("\\s+"))
            when (parts[0].lowercase()) {
                "remote" -> if (parts.size >= 2 && host.isEmpty()) {
                    host = parts[1].trim()
                    port = parts.getOrNull(2)?.toIntOrNull() ?: port
                    val inlineProto = parts.getOrNull(3)?.lowercase().orEmpty()
                    if (inlineProto.startsWith("tcp")) useTcp = true
                }
                "proto" -> {
                    val p = parts.getOrNull(1)?.lowercase().orEmpty()
                    useTcp = p.startsWith("tcp")
                }
                "cipher", "data-ciphers" -> {
                    val c = parts.getOrNull(1)?.substringBefore(':')?.trim()
                    if (!c.isNullOrBlank()) cipher = c.uppercase()
                }
                "auth" -> {
                    val a = parts.getOrNull(1)?.trim()
                    if (!a.isNullOrBlank()) auth = a.uppercase()
                }
                "auth-user-pass" -> requiresUserPass = true
            }
        }
        val caPem = extractPemBlock(ovpnText, "ca")
        val certPem = extractPemBlock(ovpnText, "cert")
        val keyPem = extractPemBlock(ovpnText, "key")
        if (host.isBlank() || caPem.isBlank()) return null
        return ParsedOvpnConfig(
            remoteHost = host,
            remotePort = port,
            useTcp = useTcp,
            cipherName = cipher,
            authDigest = auth,
            caPem = caPem,
            certPem = certPem,
            keyPem = keyPem,
            requiresUserPass = requiresUserPass
        )
    }

    internal fun extractPemBlock(text: String, tag: String): String {
        val m = Regex("""<$tag>\s*(.*?)\s*</$tag>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
            .find(text)
            ?: return ""
        return m.groupValues[1].trim()
    }

    fun extractFirstOvpnFromZip(zipBytes: ByteArray, preferTcp: Boolean = true): String? {
        val candidates = mutableListOf<Pair<String, String>>()
        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                if (!entry.isDirectory && entry.name.endsWith(".ovpn", ignoreCase = true)) {
                    val text = zis.readBytes().toString(StandardCharsets.UTF_8)
                    candidates += entry.name.lowercase() to text
                }
                zis.closeEntry()
            }
        }
        if (candidates.isEmpty()) return null
        return candidates.sortedBy { (name, body) ->
            val isTcp = name.contains("tcp443") || name.contains("tcp") || body.contains("proto tcp")
            when {
                preferTcp && isTcp && name.contains("443") -> 0
                preferTcp && isTcp -> 1
                !preferTcp && !isTcp -> 0
                else -> 2
            }
        }.first().second
    }

    fun parsePushReply(reply: String): OpenVpnPushResult {
        var ip = "10.8.0.2"
        var prefix = 24
        val dns = mutableListOf<String>()
        var negotiatedCipher = ""
        reply.split(',').map { it.trim() }.forEach { token ->
            val parts = token.split(Regex("\\s+"))
            when (parts.firstOrNull()?.lowercase()) {
                "ifconfig" -> {
                    val a = parts.getOrNull(1).orEmpty()
                    val b = parts.getOrNull(2).orEmpty()
                    if (Regex("""^\d{1,3}(\.\d{1,3}){3}$""").matches(a)) {
                        ip = a
                    }
                    if (Regex("""^\d{1,3}(\.\d{1,3}){3}$""").matches(b)) {
                        prefix = netmaskToPrefix(b)
                    } else if (b.toIntOrNull() in 8..32) {
                        prefix = b.toInt()
                    }
                }
                "dhcp-option" -> {
                    if (parts.getOrNull(1).equals("DNS", ignoreCase = true)) {
                        val d = parts.getOrNull(2).orEmpty()
                        if (d.isNotBlank()) dns += d
                    }
                }
                "cipher" -> {
                    negotiatedCipher = parts.getOrNull(1).orEmpty().uppercase()
                }
            }
        }
        return OpenVpnPushResult(
            localIp = ip,
            prefixLength = prefix,
            dnsServers = dns.ifEmpty { listOf("1.1.1.1", "8.8.8.8") },
            negotiatedCipher = negotiatedCipher
        )
    }

    fun netmaskToPrefix(mask: String): Int {
        val parts = mask.split('.').mapNotNull { it.toIntOrNull() }
        if (parts.size != 4) return 24
        var value = 0
        parts.forEach { value = (value shl 8) or (it and 0xFF) }
        val inverted = value.inv()
        val cidr = Integer.bitCount(value)
        // SoftEther / net30 point-to-point uses subnet peer IP sometimes instead of mask
        return if (value.toUInt() >= 0xFF000000u && (inverted and (inverted + 1)) == 0) {
            cidr.coerceIn(8, 30)
        } else {
            24
        }
    }

    /**
     * OpenVPN TLS PRF: XOR of P_MD5(seed) and P_SHA1(seed) over secret split in two halves.
     */
    fun openVpnPrf(secret: ByteArray, label: String, clientSeed: ByteArray, serverSeed: ByteArray, clientSid: ByteArray, serverSid: ByteArray, outLen: Int): ByteArray {
        val half = (secret.size + 1) / 2
        val s1 = secret.copyOfRange(0, half)
        val s2 = secret.copyOfRange(secret.size - half, secret.size)
        val seed = label.toByteArray(StandardCharsets.US_ASCII) + clientSeed + serverSeed + clientSid + serverSid
        val p1 = pHash("HmacMD5", s1, seed, outLen)
        val p2 = pHash("HmacSHA1", s2, seed, outLen)
        return ByteArray(outLen) { i -> (p1[i].toInt() xor p2[i].toInt()).toByte() }
    }

    private fun pHash(algo: String, secret: ByteArray, seed: ByteArray, outLen: Int): ByteArray {
        val mac = Mac.getInstance(algo)
        mac.init(SecretKeySpec(secret, algo))
        val out = ByteArray(outLen)
        var a = seed
        var written = 0
        while (written < outLen) {
            a = mac.doFinal(a)
            mac.reset()
            mac.update(a)
            mac.update(seed)
            val chunk = mac.doFinal()
            val copyLen = minOf(chunk.size, outLen - written)
            System.arraycopy(chunk, 0, out, written, copyLen)
            written += copyLen
        }
        return out
    }

    fun parsePrivateKeyPem(keyPem: String): PrivateKey? {
        if (keyPem.isBlank()) return null
        val isPkcs1Rsa = keyPem.contains("BEGIN RSA PRIVATE KEY")
        val isEc = keyPem.contains("BEGIN EC PRIVATE KEY")
        val b64 = keyPem.lines()
            .filterNot { it.startsWith("-----") || it.isBlank() }
            .joinToString("")
        if (b64.isBlank()) return null
        val raw = Base64.decode(b64, Base64.DEFAULT)
        val pkcs8Bytes = if (isPkcs1Rsa) wrapPkcs1RsaInPkcs8(raw) else raw
        val algo = if (isEc) "EC" else "RSA"
        return runCatching {
            KeyFactory.getInstance(algo).generatePrivate(PKCS8EncodedKeySpec(pkcs8Bytes))
        }.getOrElse {
            runCatching { KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(pkcs8Bytes)) }.getOrNull()
        }
    }

    /**
     * Wraps PKCS#1 RSA private key DER bytes in PKCS#8 PrivateKeyInfo container.
     */
    private fun wrapPkcs1RsaInPkcs8(pkcs1: ByteArray): ByteArray {
        // SEQUENCE { INTEGER 0, SEQUENCE { OID rsaEncryption, NULL }, OCTET STRING pkcs1 }
        val algId = byteArrayOf(
            0x30, 0x0D,
            0x06, 0x09, 0x2A, 0x86.toByte(), 0x48, 0x86.toByte(), 0xF7.toByte(), 0x0D, 0x01, 0x01, 0x01,
            0x05, 0x00
        )
        val version = byteArrayOf(0x02, 0x01, 0x00)
        val octet = derWrap(0x04, pkcs1)
        return derWrap(0x30, version + algId + octet)
    }

    private fun derWrap(tag: Int, body: ByteArray): ByteArray {
        val lenBytes = encodeDerLen(body.size)
        return byteArrayOf(tag.toByte()) + lenBytes + body
    }

    private fun encodeDerLen(len: Int): ByteArray = when {
        len < 128 -> byteArrayOf(len.toByte())
        len < 256 -> byteArrayOf(0x81.toByte(), len.toByte())
        else -> byteArrayOf(0x82.toByte(), ((len ushr 8) and 0xFF).toByte(), (len and 0xFF).toByte())
    }
}

class OpenVpnTunnelSession(
    private val service: VpnService,
    private val config: ParsedOvpnConfig,
    private val username: String = "",
    private val password: String = "",
    private val onStatusUpdate: (String) -> Unit,
    private val onUnexpectedDisconnect: (String) -> Unit
) {
    private val random = SecureRandom()
    @Volatile
    private var running = false
    private var tcpSocket: Socket? = null
    private var udpSocket: DatagramSocket? = null
    private var readerThread: Thread? = null
    private var writerThread: Thread? = null

    private val localSessionId = ByteArray(8).also { random.nextBytes(it) }
    private var remoteSessionId = ByteArray(8)
    private var txControlId = 0

    private interface PacketTransport {
        fun send(pkt: ByteArray)
        fun receive(timeoutMs: Int): ByteArray
        fun close()
    }

    suspend fun connectAndRun(
        builderFactory: (OpenVpnPushResult) -> VpnService.Builder,
        onEstablished: (OpenVpnPushResult) -> Unit
    ): Boolean = withContext(Dispatchers.IO) {
        val targetAddr = try {
            InetAddress.getAllByName(config.remoteHost)
                .sortedBy { if (it is Inet4Address) 0 else 1 }
                .firstOrNull()
        } catch (_: Exception) {
            null
        } ?: return@withContext false

        val transport = try {
            if (config.useTcp) {
                val sock = Socket()
                if (!service.protect(sock)) {
                    sock.close()
                    return@withContext false
                }
                sock.connect(InetSocketAddress(targetAddr, config.remotePort), 6000)
                sock.tcpNoDelay = true
                tcpSocket = sock
                val dis = DataInputStream(sock.getInputStream())
                val os = sock.getOutputStream()
                object : PacketTransport {
                    override fun send(pkt: ByteArray) {
                        val hdr = byteArrayOf(((pkt.size ushr 8) and 0xFF).toByte(), (pkt.size and 0xFF).toByte())
                        synchronized(os) {
                            os.write(hdr)
                            os.write(pkt)
                            os.flush()
                        }
                    }

                    override fun receive(timeoutMs: Int): ByteArray {
                        sock.soTimeout = timeoutMs
                        val len = dis.readUnsignedShort()
                        if (len <= 0 || len > 65535) throw IOException("Bad OpenVPN TCP frame $len")
                        val buf = ByteArray(len)
                        dis.readFully(buf)
                        return buf
                    }

                    override fun close() {
                        runCatching { sock.close() }
                    }
                }
            } else {
                val sock = DatagramSocket()
                if (!service.protect(sock)) {
                    sock.close()
                    return@withContext false
                }
                sock.connect(InetSocketAddress(targetAddr, config.remotePort))
                udpSocket = sock
                val rxBuf = ByteArray(4096)
                object : PacketTransport {
                    override fun send(pkt: ByteArray) {
                        sock.send(DatagramPacket(pkt, pkt.size))
                    }

                    override fun receive(timeoutMs: Int): ByteArray {
                        sock.soTimeout = timeoutMs
                        val p = DatagramPacket(rxBuf, rxBuf.size)
                        sock.receive(p)
                        return rxBuf.copyOf(p.length)
                    }

                    override fun close() {
                        runCatching { sock.close() }
                    }
                }
            }
        } catch (_: Exception) {
            return@withContext false
        }

        try {
            // Step 1: Hard reset handshake
            val resetPkt = buildControlPacket(opcode = 7, ackIds = emptyList(), payload = ByteArray(0), pid = txControlId++)
            var resetAcked = false
            for (attempt in 1..3) {
                transport.send(resetPkt)
                val reply = runCatching { transport.receive(3000) }.getOrNull() ?: continue
                val op = (reply[0].toInt() and 0xFF) ushr 3
                if (op == 8 && reply.size >= 14) {
                    remoteSessionId = reply.copyOfRange(1, 9)
                    val srvAckCnt = reply[9].toInt() and 0xFF
                    val srvPidPos = 10 + (srvAckCnt * 4) + (if (srvAckCnt > 0) 8 else 0)
                    val srvPid = if (srvPidPos + 4 <= reply.size) {
                        ByteBuffer.wrap(reply, srvPidPos, 4).order(ByteOrder.BIG_ENDIAN).int
                    } else 0
                    transport.send(buildAckPacket(listOf(srvPid)))
                    resetAcked = true
                    break
                }
            }
            if (!resetAcked) {
                transport.close()
                return@withContext false
            }

            // Step 2: TLS handshake over P_CONTROL_V1
            onStatusUpdate("OpenVPN TLS handshake with ${config.remoteHost}...")
            val sslEngine = createSslEngine(config)
            sslEngine.beginHandshake()
            val tlsOutStream = java.io.ByteArrayOutputStream()
            val expectedRemotePid = intArrayOf(1)
            val appRecvStream = java.io.ByteArrayOutputStream()

            fun pumpControl(sendQueue: MutableList<ByteArray>): Boolean {
                var hs = sslEngine.handshakeStatus
                val netBuf = ByteBuffer.allocate(16384)
                val appBuf = ByteBuffer.allocate(16384)
                var guard = 0
                while (hs != SSLEngineResult.HandshakeStatus.FINISHED && hs != SSLEngineResult.HandshakeStatus.NOT_HANDSHAKING && guard++ < 60) {
                    when (hs) {
                        SSLEngineResult.HandshakeStatus.NEED_TASK -> {
                            var task = sslEngine.delegatedTask
                            while (task != null) {
                                task.run()
                                task = sslEngine.delegatedTask
                            }
                            hs = sslEngine.handshakeStatus
                        }
                        SSLEngineResult.HandshakeStatus.NEED_WRAP -> {
                            netBuf.clear()
                            val res = sslEngine.wrap(ByteBuffer.allocate(0), netBuf)
                            netBuf.flip()
                            if (netBuf.hasRemaining()) {
                                val bytes = ByteArray(netBuf.remaining()).also { netBuf.get(it) }
                                sendControlChunked(transport, bytes)
                            }
                            hs = res.handshakeStatus
                        }
                        SSLEngineResult.HandshakeStatus.NEED_UNWRAP -> {
                            if (tlsOutStream.size() == 0) {
                                val pkt = transport.receive(4500)
                                handleIncomingControlPacket(pkt, transport, tlsOutStream, expectedRemotePid)
                            }
                            val inData = tlsOutStream.toByteArray()
                            if (inData.isEmpty()) continue
                            val inBuf = ByteBuffer.wrap(inData)
                            appBuf.clear()
                            val res = sslEngine.unwrap(inBuf, appBuf)
                            val rem = ByteArray(inBuf.remaining()).also { inBuf.get(it) }
                            tlsOutStream.reset()
                            tlsOutStream.write(rem)
                            appBuf.flip()
                            if (appBuf.hasRemaining()) {
                                val decoded = ByteArray(appBuf.remaining()).also { appBuf.get(it) }
                                appRecvStream.write(decoded)
                            }
                            if (res.status == SSLEngineResult.Status.BUFFER_UNDERFLOW) {
                                val pkt = transport.receive(4500)
                                handleIncomingControlPacket(pkt, transport, tlsOutStream, expectedRemotePid)
                            }
                            hs = res.handshakeStatus
                        }
                        else -> break
                    }
                }
                return sslEngine.handshakeStatus == SSLEngineResult.HandshakeStatus.FINISHED ||
                    sslEngine.handshakeStatus == SSLEngineResult.HandshakeStatus.NOT_HANDSHAKING
            }

            if (!pumpControl(mutableListOf())) {
                transport.close()
                return@withContext false
            }

            // Step 3: OpenVPN key_method_2 exchange + PUSH_REQUEST
            val cRandom1 = ByteArray(32).also { random.nextBytes(it) }
            val cRandom2 = ByteArray(32).also { random.nextBytes(it) }
            val cPreMaster = ByteArray(48).also { random.nextBytes(it) }
            val opts = "V4,dev-type tun,link-mtu 1560,tun-mtu 1500,proto ${if (config.useTcp) "TCPv4_CLIENT" else "UDPv4"},cipher ${config.cipherName},auth ${config.authDigest},keysize 128,key-method 2,tls-client\u0000"
            val userStr = if (username.isNotBlank()) "$username\u0000" else ""
            val passStr = if (password.isNotBlank()) "$password\u0000" else ""
            val kmOut = java.io.ByteArrayOutputStream()
            kmOut.write(byteArrayOf(0, 0, 0, 0, 2)) // zero + key_method=2
            kmOut.write(cPreMaster)
            kmOut.write(cRandom1)
            kmOut.write(cRandom2)
            writeString16(kmOut, opts)
            writeString16(kmOut, userStr)
            writeString16(kmOut, passStr)
            writeString16(kmOut, "IV_VER=2.5\nIV_PLAT=android\n\u0000")

            tlsWrapAndSend(sslEngine, transport, kmOut.toByteArray())

            // Read server key_method_2 reply
            var serverKmBytes = readTlsAppBytes(sslEngine, transport, tlsOutStream, appRecvStream, expectedRemotePid, minBytes = 75)
            if (serverKmBytes.size < 71) {
                transport.close()
                return@withContext false
            }
            val srvRandom1 = serverKmBytes.copyOfRange(5, 37)
            val srvRandom2 = serverKmBytes.copyOfRange(37, 69)
            val masterSecret = OpenVpnProtocolUtils.openVpnPrf(
                secret = cPreMaster,
                label = "OpenVPN master secret",
                clientSeed = cRandom1,
                serverSeed = srvRandom1,
                clientSid = ByteArray(0),
                serverSid = ByteArray(0),
                outLen = 48
            )
            val keyBlock = OpenVpnProtocolUtils.openVpnPrf(
                secret = masterSecret,
                label = "OpenVPN key expansion",
                clientSeed = cRandom2,
                serverSeed = srvRandom2,
                clientSid = localSessionId,
                serverSid = remoteSessionId,
                outLen = 256
            )

            // Send PUSH_REQUEST
            tlsWrapAndSend(sslEngine, transport, "PUSH_REQUEST\u0000".toByteArray(StandardCharsets.US_ASCII))
            var pushText = ""
            for (i in 0 until 6) {
                val respBytes = readTlsAppBytes(sslEngine, transport, tlsOutStream, appRecvStream, expectedRemotePid, minBytes = 8, timeoutMs = 2500)
                val str = respBytes.toString(StandardCharsets.UTF_8)
                if (str.contains("PUSH_REPLY")) {
                    pushText = str.substringAfter("PUSH_REPLY,").substringBefore('\u0000')
                    break
                } else if (str.contains("AUTH_FAILED")) {
                    transport.close()
                    return@withContext false
                }
            }

            if (pushText.isBlank()) {
                transport.close()
                return@withContext false
            }

            val pushResult = OpenVpnProtocolUtils.parsePushReply(pushText)
            val effectiveCipher = pushResult.negotiatedCipher.ifBlank { config.cipherName }
            val tunFd = builderFactory(pushResult).establish() ?: run {
                transport.close()
                return@withContext false
            }

            val txCipherKey = keyBlock.copyOfRange(0, 16)
            val txHmacKey = keyBlock.copyOfRange(64, 84)
            val rxCipherKey = keyBlock.copyOfRange(128, 144)
            val rxHmacKey = keyBlock.copyOfRange(192, 212)
            val isGcm = effectiveCipher.contains("GCM")

            running = true
            onEstablished(pushResult)

            var dataSeq = 1
            writerThread = thread(name = "ovpn-tun-writer", isDaemon = true) {
                val tunIn = FileInputStream(tunFd.fileDescriptor)
                val buf = ByteArray(32768)
                try {
                    while (running) {
                        val len = tunIn.read(buf)
                        if (len > 0) {
                            val ipPkt = Arrays.copyOf(buf, len)
                            val ver = (ipPkt[0].toInt() ushr 4) and 0xF
                            if (ver == 4) {
                                val encrypted = encryptDataPacket(ipPkt, dataSeq++, txCipherKey, txHmacKey, isGcm)
                                transport.send(encrypted)
                            }
                        } else if (len < 0) {
                            break
                        }
                    }
                } catch (_: Exception) {
                    if (running) onUnexpectedDisconnect("OpenVPN upload closed")
                } finally {
                    runCatching { tunIn.close() }
                    stop()
                    runCatching { tunFd.close() }
                }
            }

            readerThread = thread(name = "ovpn-net-reader", isDaemon = true) {
                val tunOut = FileOutputStream(tunFd.fileDescriptor)
                try {
                    while (running) {
                        val pkt = runCatching { transport.receive(15_000) }.getOrNull() ?: continue
                        val op = (pkt[0].toInt() and 0xFF) ushr 3
                        if (op == 6 || op == 9) {
                            val plainIp = decryptDataPacket(pkt, op, rxCipherKey, rxHmacKey, isGcm)
                            if (plainIp != null && plainIp.size >= 20 && ((plainIp[0].toInt() ushr 4) and 0xF) == 4) {
                                tunOut.write(plainIp)
                            }
                        } else if (op == 4) {
                            handleIncomingControlPacket(pkt, transport, tlsOutStream, expectedRemotePid)
                        }
                    }
                } catch (_: Exception) {
                    if (running) onUnexpectedDisconnect("OpenVPN download closed")
                } finally {
                    runCatching { tunOut.close() }
                    stop()
                    runCatching { tunFd.close() }
                }
            }
            return@withContext true
        } catch (_: Exception) {
            transport.close()
            return@withContext false
        }
    }

    private fun encryptDataPacket(plainIp: ByteArray, seq: Int, key: ByteArray, hmacKey: ByteArray, isGcm: Boolean): ByteArray {
        val headerByte = ((6 shl 3) or 0).toByte() // P_DATA_V1
        if (isGcm) {
            val pidBytes = ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(seq).array()
            val iv = pidBytes + hmacKey.copyOf(8)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
            cipher.updateAAD(pidBytes)
            val ct = cipher.doFinal(plainIp)
            return byteArrayOf(headerByte) + pidBytes + ct
        }
        val iv = ByteArray(16).also { random.nextBytes(it) }
        val pidAndPayload = ByteBuffer.allocate(4 + plainIp.size).order(ByteOrder.BIG_ENDIAN).putInt(seq).put(plainIp).array()
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
        val enc = cipher.doFinal(pidAndPayload)
        val mac = Mac.getInstance("HmacSHA1")
        mac.init(SecretKeySpec(hmacKey, "HmacSHA1"))
        val digest = mac.doFinal(iv + enc)
        return byteArrayOf(headerByte) + digest + iv + enc
    }

    private fun decryptDataPacket(pkt: ByteArray, op: Int, key: ByteArray, hmacKey: ByteArray, isGcm: Boolean): ByteArray? {
        val bodyOffset = if (op == 9) 4 else 1
        if (pkt.size <= bodyOffset + 20) return null
        val body = pkt.copyOfRange(bodyOffset, pkt.size)
        return runCatching {
            if (isGcm) {
                val pidBytes = body.copyOfRange(0, 4)
                val iv = pidBytes + hmacKey.copyOf(8)
                val ct = body.copyOfRange(4, body.size)
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
                cipher.updateAAD(pidBytes)
                cipher.doFinal(ct)
            } else {
                val iv = body.copyOfRange(20, 36)
                val enc = body.copyOfRange(36, body.size)
                val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
                cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
                val dec = cipher.doFinal(enc)
                if (dec.size > 4) dec.copyOfRange(4, dec.size) else null
            }
        }.getOrNull()
    }

    private fun sendControlChunked(transport: PacketTransport, data: ByteArray) {
        var offset = 0
        while (offset < data.size) {
            val len = minOf(900, data.size - offset)
            val chunk = data.copyOfRange(offset, offset + len)
            transport.send(buildControlPacket(opcode = 4, ackIds = emptyList(), payload = chunk, pid = txControlId++))
            offset += len
        }
    }

    private fun tlsWrapAndSend(engine: SSLEngine, transport: PacketTransport, appBytes: ByteArray) {
        val src = ByteBuffer.wrap(appBytes)
        val out = ByteBuffer.allocate(16384)
        while (src.hasRemaining()) {
            out.clear()
            engine.wrap(src, out)
            out.flip()
            if (out.hasRemaining()) {
                val net = ByteArray(out.remaining()).also { out.get(it) }
                sendControlChunked(transport, net)
            }
        }
    }

    private fun readTlsAppBytes(
        engine: SSLEngine,
        transport: PacketTransport,
        tlsBufStream: java.io.ByteArrayOutputStream,
        appRecvStream: java.io.ByteArrayOutputStream,
        expectedRemotePid: IntArray,
        minBytes: Int,
        timeoutMs: Int = 3500
    ): ByteArray {
        val deadline = System.currentTimeMillis() + timeoutMs
        val appOut = ByteBuffer.allocate(16384)
        while (appRecvStream.size() < minBytes && System.currentTimeMillis() < deadline) {
            if (tlsBufStream.size() > 0) {
                val raw = tlsBufStream.toByteArray()
                val inBuf = ByteBuffer.wrap(raw)
                appOut.clear()
                engine.unwrap(inBuf, appOut)
                val rem = ByteArray(inBuf.remaining()).also { inBuf.get(it) }
                tlsBufStream.reset()
                tlsBufStream.write(rem)
                appOut.flip()
                if (appOut.hasRemaining()) {
                    val b = ByteArray(appOut.remaining()).also { appOut.get(it) }
                    appRecvStream.write(b)
                }
                if (appRecvStream.size() >= minBytes) break
            }
            val pkt = runCatching { transport.receive(1500) }.getOrNull() ?: continue
            handleIncomingControlPacket(pkt, transport, tlsBufStream, expectedRemotePid)
        }
        val res = appRecvStream.toByteArray()
        appRecvStream.reset()
        return res
    }

    private fun handleIncomingControlPacket(
        pkt: ByteArray,
        transport: PacketTransport,
        tlsOutStream: java.io.ByteArrayOutputStream,
        expectedRemotePid: IntArray
    ) {
        if (pkt.size < 10) return
        val op = (pkt[0].toInt() and 0xFF) ushr 3
        if (op != 4) return
        val ackCnt = pkt[9].toInt() and 0xFF
        val pidPos = 10 + (ackCnt * 4) + (if (ackCnt > 0) 8 else 0)
        if (pidPos + 4 > pkt.size) return
        val pid = ByteBuffer.wrap(pkt, pidPos, 4).order(ByteOrder.BIG_ENDIAN).int
        transport.send(buildAckPacket(listOf(pid)))
        if (pid >= expectedRemotePid[0]) {
            expectedRemotePid[0] = pid + 1
            val payloadStart = pidPos + 4
            if (payloadStart < pkt.size) {
                tlsOutStream.write(pkt, payloadStart, pkt.size - payloadStart)
            }
        }
    }

    private fun buildControlPacket(opcode: Int, ackIds: List<Int>, payload: ByteArray, pid: Int): ByteArray {
        val ackLen = if (ackIds.isEmpty()) 0 else (ackIds.size * 4 + 8)
        val bb = ByteBuffer.allocate(10 + ackLen + 4 + payload.size).order(ByteOrder.BIG_ENDIAN)
        bb.put(((opcode shl 3) and 0xF8).toByte())
        bb.put(localSessionId)
        bb.put(ackIds.size.toByte())
        if (ackIds.isNotEmpty()) {
            ackIds.forEach { bb.putInt(it) }
            bb.put(remoteSessionId)
        }
        bb.putInt(pid)
        bb.put(payload)
        return bb.array()
    }

    private fun buildAckPacket(ackIds: List<Int>): ByteArray {
        val bb = ByteBuffer.allocate(10 + ackIds.size * 4 + 8).order(ByteOrder.BIG_ENDIAN)
        bb.put(((5 shl 3) and 0xF8).toByte())
        bb.put(localSessionId)
        bb.put(ackIds.size.toByte())
        ackIds.forEach { bb.putInt(it) }
        bb.put(remoteSessionId)
        return bb.array()
    }

    private fun writeString16(out: java.io.ByteArrayOutputStream, text: String) {
        val bytes = text.toByteArray(StandardCharsets.UTF_8)
        out.write((bytes.size ushr 8) and 0xFF)
        out.write(bytes.size and 0xFF)
        if (bytes.isNotEmpty()) out.write(bytes)
    }

    private fun createSslEngine(cfg: ParsedOvpnConfig): SSLEngine {
        val cf = CertificateFactory.getInstance("X.509")
        val caCerts = cf.generateCertificates(ByteArrayInputStream(cfg.caPem.toByteArray(StandardCharsets.UTF_8)))
            .filterIsInstance<X509Certificate>()
        val trustStore = KeyStore.getInstance(KeyStore.getDefaultType()).apply {
            load(null, null)
            caCerts.forEachIndexed { idx, cert ->
                setCertificateEntry("ovpn_ca_$idx", cert)
            }
        }
        val tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply {
            init(trustStore)
        }

        val keyManagers = if (cfg.certPem.isNotBlank() && cfg.keyPem.isNotBlank()) {
            val clientCert = cf.generateCertificate(ByteArrayInputStream(cfg.certPem.toByteArray(StandardCharsets.UTF_8)))
            val privKey = OpenVpnProtocolUtils.parsePrivateKeyPem(cfg.keyPem)
            if (privKey != null) {
                val ks = KeyStore.getInstance(KeyStore.getDefaultType()).apply {
                    load(null, null)
                    setKeyEntry("client", privKey, CharArray(0), arrayOf(clientCert))
                }
                KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply {
                    init(ks, CharArray(0))
                }.keyManagers
            } else null
        } else null

        val ctx = SSLContext.getInstance("TLSv1.2")
        ctx.init(keyManagers, arrayOf(tmf.trustManagers.filterIsInstance<X509TrustManager>().first()), random)
        val engine = ctx.createSSLEngine(cfg.remoteHost, cfg.remotePort)
        engine.useClientMode = true
        return engine
    }

    fun stop() {
        running = false
        runCatching { tcpSocket?.close() }
        runCatching { udpSocket?.close() }
        tcpSocket = null
        udpSocket = null
        readerThread?.interrupt()
        writerThread?.interrupt()
    }
}
