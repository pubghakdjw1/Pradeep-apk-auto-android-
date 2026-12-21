package com.example.network

import android.net.VpnService
import android.util.Base64
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import java.util.Arrays
import kotlin.concurrent.thread

/**
 * Pure-Kotlin RFC-compliant WireGuard (Noise_IKpsk2_25519_ChaChaPoly_BLAKE2s) cryptographic
 * primitives & packet framing with Cloudflare WARP 3-byte reserved client_id support.
 * Zero external native .so dependencies (100% Play-policy compliant).
 */
object WireGuardCrypto {
    private val CONSTRUCTION = "Noise_IKpsk2_25519_ChaChaPoly_BLAKE2s".toByteArray(StandardCharsets.US_ASCII)
    private val IDENTIFIER = "WireGuard v1 zx2c4 Jason@zx2c4.com".toByteArray(StandardCharsets.US_ASCII)
    private val LABEL_MAC1 = "mac1----".toByteArray(StandardCharsets.US_ASCII)

    private val secureRandom = SecureRandom()

    fun generatePrivateKey(): ByteArray {
        val k = ByteArray(32)
        secureRandom.nextBytes(k)
        return clampPrivateKey(k)
    }

    fun clampPrivateKey(k: ByteArray): ByteArray {
        val out = k.copyOf(32)
        out[0] = (out[0].toInt() and 248).toByte()
        out[31] = (out[31].toInt() and 127).toByte()
        out[31] = (out[31].toInt() or 64).toByte()
        return out
    }

    fun publicKey(privateKey: ByteArray): ByteArray {
        val basePoint = ByteArray(32).also { it[0] = 9 }
        return x25519(privateKey, basePoint)
    }

    /**
     * RFC 7748 X25519 scalar multiplication over Curve25519 using 64-bit signed field limbs.
     */
    fun x25519(scalarBytes: ByteArray, uBytes: ByteArray): ByteArray {
        val k = clampPrivateKey(scalarBytes)
        val u = uBytes.copyOf(32)
        u[31] = (u[31].toInt() and 0x7F).toByte()

        val x1 = unpack25519(u)
        var x2 = LongArray(16).also { it[0] = 1L }
        var z2 = LongArray(16)
        var x3 = x1.copyOf()
        var z3 = LongArray(16).also { it[0] = 1L }
        var swap = 0

        for (pos in 254 downTo 0) {
            val kt = ((k[pos ushr 3].toInt() ushr (pos and 7)) and 1)
            swap = swap xor kt
            cswap(x2, x3, swap)
            cswap(z2, z3, swap)
            swap = kt

            val a = feAdd(x2, z2)
            val aa = feSquare(a)
            val b = feSub(x2, z2)
            val bb = feSquare(b)
            val e = feSub(aa, bb)
            val c = feAdd(x3, z3)
            val d = feSub(x3, z3)
            val da = feMul(d, a)
            val cb = feMul(c, b)

            val daPlusCb = feAdd(da, cb)
            x3 = feSquare(daPlusCb)

            val daMinusCb = feSub(da, cb)
            z3 = feMul(x1, feSquare(daMinusCb))

            x2 = feMul(aa, bb)
            val e121665 = feMulA24(e)
            z2 = feMul(e, feAdd(aa, e121665))
        }
        cswap(x2, x3, swap)
        cswap(z2, z3, swap)

        val res = feMul(x2, feInv(z2))
        return pack25519(res)
    }

    private fun cswap(p: LongArray, q: LongArray, bit: Int) {
        val mask = -bit.toLong()
        for (i in 0 until 16) {
            val t = mask and (p[i] xor q[i])
            p[i] = p[i] xor t
            q[i] = q[i] xor t
        }
    }

    private fun unpack25519(n: ByteArray): LongArray {
        val o = LongArray(16)
        for (i in 0 until 16) {
            o[i] = ((n[2 * i].toInt() and 0xFF) + ((n[2 * i + 1].toInt() and 0xFF) shl 8)).toLong()
        }
        o[15] = o[15] and 0x7FFFL
        return o
    }

    private fun pack25519(n: LongArray): ByteArray {
        val t = n.copyOf()
        car25519(t)
        car25519(t)
        car25519(t)
        val m = LongArray(16)
        for (j in 0 until 2) {
            m[0] = t[0] - 0xFFEDL
            for (i in 1 until 15) {
                m[i] = t[i] - 0xFFFFL - ((m[i - 1] shr 16) and 1L)
                m[i - 1] = m[i - 1] and 0xFFFFL
            }
            m[15] = t[15] - 0x7FFFL - ((m[14] shr 16) and 1L)
            val b = ((m[15] shr 16) and 1L).toInt()
            m[14] = m[14] and 0xFFFFL
            cswap(t, m, 1 - b)
        }
        val o = ByteArray(32)
        for (i in 0 until 16) {
            o[2 * i] = (t[i] and 0xFFL).toByte()
            o[2 * i + 1] = ((t[i] shr 8) and 0xFFL).toByte()
        }
        return o
    }

    private fun car25519(o: LongArray) {
        for (i in 0 until 16) {
            o[i] += 65536L
            val c = o[i] shr 16
            if (i < 15) {
                o[i + 1] += c - 1L
            } else {
                o[0] += 38L * (c - 1L)
            }
            o[i] -= c shl 16
        }
    }

    private fun feAdd(a: LongArray, b: LongArray): LongArray {
        val o = LongArray(16)
        for (i in 0 until 16) o[i] = a[i] + b[i]
        return o
    }

    private fun feSub(a: LongArray, b: LongArray): LongArray {
        val o = LongArray(16)
        for (i in 0 until 16) o[i] = a[i] - b[i]
        return o
    }

    private fun feMulA24(a: LongArray): LongArray {
        val o = LongArray(16)
        for (i in 0 until 16) o[i] = a[i] * 121665L
        car25519(o)
        car25519(o)
        return o
    }

    private fun feMul(a: LongArray, b: LongArray): LongArray {
        val t = LongArray(31)
        for (i in 0 until 16) {
            val ai = a[i]
            for (j in 0 until 16) {
                t[i + j] += ai * b[j]
            }
        }
        for (i in 0 until 15) {
            t[i] += 38L * t[i + 16]
        }
        val o = LongArray(16)
        for (i in 0 until 16) o[i] = t[i]
        car25519(o)
        car25519(o)
        return o
    }

    private fun feSquare(a: LongArray): LongArray = feMul(a, a)

    private fun feInv(i: LongArray): LongArray {
        var c = i.copyOf()
        for (a in 253 downTo 0) {
            c = feSquare(c)
            if (a != 2 && a != 4) c = feMul(c, i)
        }
        return c
    }

    // --- RFC 7693 BLAKE2s ---
    private val BLAKE2S_IV = intArrayOf(
        0x6A09E667, 0xBB67AE85.toInt(), 0x3C6EF372, 0xA54FF53A.toInt(),
        0x510E527F, 0x9B05688C.toInt(), 0x1F83D9AB, 0x5BE0CD19
    )

    private val BLAKE2S_SIGMA = arrayOf(
        intArrayOf(0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15),
        intArrayOf(14, 10, 4, 8, 9, 15, 13, 6, 1, 12, 0, 2, 11, 7, 5, 3),
        intArrayOf(11, 8, 12, 0, 5, 2, 15, 13, 10, 14, 3, 6, 7, 1, 9, 4),
        intArrayOf(7, 9, 3, 1, 13, 12, 11, 14, 2, 6, 5, 10, 4, 0, 15, 8),
        intArrayOf(9, 0, 5, 7, 2, 4, 10, 15, 14, 1, 11, 12, 6, 8, 3, 13),
        intArrayOf(2, 12, 6, 10, 0, 11, 8, 3, 4, 13, 7, 5, 15, 14, 1, 9),
        intArrayOf(12, 5, 1, 15, 14, 13, 4, 10, 0, 7, 6, 3, 9, 2, 8, 11),
        intArrayOf(13, 11, 7, 14, 12, 1, 3, 9, 5, 0, 15, 4, 8, 6, 2, 10),
        intArrayOf(6, 15, 14, 9, 11, 3, 0, 8, 12, 2, 13, 7, 1, 4, 10, 5),
        intArrayOf(10, 2, 8, 4, 7, 6, 1, 5, 15, 11, 9, 14, 3, 12, 13, 0)
    )

    fun blake2s(data: ByteArray, key: ByteArray = ByteArray(0), outLen: Int = 32): ByteArray {
        require(outLen in 1..32)
        require(key.size <= 32)
        val h = BLAKE2S_IV.copyOf()
        h[0] = h[0] xor (0x01010000 or (key.size shl 8) or outLen)

        val blocks = mutableListOf<ByteArray>()
        if (key.isNotEmpty()) {
            val kb = ByteArray(64)
            System.arraycopy(key, 0, kb, 0, key.size)
            blocks += kb
        }

        val totalBytes = (if (key.isNotEmpty()) 64L else 0L) + data.size.toLong()
        if (data.isEmpty()) {
            if (blocks.isEmpty()) {
                blocks += ByteArray(64)
            }
            compressBlake2s(h, blocks.last(), totalBytes, isLast = true)
            if (blocks.size > 1) {
                // impossible here
            }
        } else {
            // Process key block if followed by data
            var bytesCompressed = 0L
            if (blocks.isNotEmpty()) {
                bytesCompressed = 64L
                compressBlake2s(h, blocks[0], bytesCompressed, isLast = false)
            }
            var offset = 0
            while (offset + 64 < data.size) {
                val block = ByteArray(64)
                System.arraycopy(data, offset, block, 0, 64)
                bytesCompressed += 64L
                compressBlake2s(h, block, bytesCompressed, isLast = false)
                offset += 64
            }
            val lastBlock = ByteArray(64)
            val rem = data.size - offset
            System.arraycopy(data, offset, lastBlock, 0, rem)
            compressBlake2s(h, lastBlock, totalBytes, isLast = true)
        }

        val outBuf = ByteBuffer.allocate(32).order(ByteOrder.LITTLE_ENDIAN)
        for (word in h) outBuf.putInt(word)
        return outBuf.array().copyOf(outLen)
    }

    private fun compressBlake2s(h: IntArray, block: ByteArray, t: Long, isLast: Boolean) {
        val m = IntArray(16)
        val bb = ByteBuffer.wrap(block).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until 16) m[i] = bb.getInt()

        val v = IntArray(16)
        System.arraycopy(h, 0, v, 0, 8)
        System.arraycopy(BLAKE2S_IV, 0, v, 8, 8)
        v[12] = v[12] xor (t and 0xFFFFFFFFL).toInt()
        v[13] = v[13] xor ((t ushr 32) and 0xFFFFFFFFL).toInt()
        if (isLast) v[14] = v[14].inv()

        for (r in 0 until 10) {
            val s = BLAKE2S_SIGMA[r]
            gMix(v, 0, 4, 8, 12, m[s[0]], m[s[1]])
            gMix(v, 1, 5, 9, 13, m[s[2]], m[s[3]])
            gMix(v, 2, 6, 10, 14, m[s[4]], m[s[5]])
            gMix(v, 3, 7, 11, 15, m[s[6]], m[s[7]])
            gMix(v, 0, 5, 10, 15, m[s[8]], m[s[9]])
            gMix(v, 1, 6, 11, 12, m[s[10]], m[s[11]])
            gMix(v, 2, 7, 8, 13, m[s[12]], m[s[13]])
            gMix(v, 3, 4, 9, 14, m[s[14]], m[s[15]])
        }
        for (i in 0 until 8) {
            h[i] = h[i] xor v[i] xor v[i + 8]
        }
    }

    private fun gMix(v: IntArray, a: Int, b: Int, c: Int, d: Int, x: Int, y: Int) {
        v[a] = v[a] + v[b] + x
        v[d] = Integer.rotateRight(v[d] xor v[a], 16)
        v[c] = v[c] + v[d]
        v[b] = Integer.rotateRight(v[b] xor v[c], 12)
        v[a] = v[a] + v[b] + y
        v[d] = Integer.rotateRight(v[d] xor v[a], 8)
        v[c] = v[c] + v[d]
        v[b] = Integer.rotateRight(v[b] xor v[c], 7)
    }

    fun hmacBlake2s(key: ByteArray, data: ByteArray): ByteArray {
        val kPad = ByteArray(64)
        val normKey = if (key.size > 64) blake2s(key) else key
        System.arraycopy(normKey, 0, kPad, 0, normKey.size)
        val iPad = ByteArray(64 + data.size)
        val oPad = ByteArray(64 + 32)
        for (i in 0 until 64) {
            iPad[i] = (kPad[i].toInt() xor 0x36).toByte()
            oPad[i] = (kPad[i].toInt() xor 0x5C).toByte()
        }
        System.arraycopy(data, 0, iPad, 64, data.size)
        val inner = blake2s(iPad)
        System.arraycopy(inner, 0, oPad, 64, 32)
        return blake2s(oPad)
    }

    fun kdf1(key: ByteArray, input: ByteArray): ByteArray {
        val prk = hmacBlake2s(key, input)
        return hmacBlake2s(prk, byteArrayOf(0x01))
    }

    fun kdf2(key: ByteArray, input: ByteArray): Pair<ByteArray, ByteArray> {
        val prk = hmacBlake2s(key, input)
        val t0 = hmacBlake2s(prk, byteArrayOf(0x01))
        val t1 = hmacBlake2s(prk, t0 + byteArrayOf(0x02))
        return t0 to t1
    }

    fun kdf3(key: ByteArray, input: ByteArray): Triple<ByteArray, ByteArray, ByteArray> {
        val prk = hmacBlake2s(key, input)
        val t0 = hmacBlake2s(prk, byteArrayOf(0x01))
        val t1 = hmacBlake2s(prk, t0 + byteArrayOf(0x02))
        val t2 = hmacBlake2s(prk, t1 + byteArrayOf(0x03))
        return Triple(t0, t1, t2)
    }

    // --- RFC 8439 ChaCha20-Poly1305 AEAD ---
    fun wireguardNonce(counter: Long): ByteArray =
        ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(0)
            .putLong(counter)
            .array()

    fun aeadEncrypt(key: ByteArray, nonce12: ByteArray, plaintext: ByteArray, aad: ByteArray): ByteArray {
        val polyKey = chacha20Block(key, 0, nonce12).copyOf(32)
        val ciphertext = chacha20Xor(key, 1, nonce12, plaintext)
        val macInput = buildPolyMacInput(aad, ciphertext)
        val tag = poly1305Mac(polyKey, macInput)
        return ciphertext + tag
    }

    fun aeadDecrypt(key: ByteArray, nonce12: ByteArray, ciphertextWithTag: ByteArray, aad: ByteArray): ByteArray? {
        if (ciphertextWithTag.size < 16) return null
        val ctLen = ciphertextWithTag.size - 16
        val ciphertext = ciphertextWithTag.copyOf(ctLen)
        val receivedTag = ciphertextWithTag.copyOfRange(ctLen, ciphertextWithTag.size)

        val polyKey = chacha20Block(key, 0, nonce12).copyOf(32)
        val macInput = buildPolyMacInput(aad, ciphertext)
        val expectedTag = poly1305Mac(polyKey, macInput)
        var diff = 0
        for (i in 0 until 16) diff = diff or (expectedTag[i].toInt() xor receivedTag[i].toInt())
        if (diff != 0) return null
        return chacha20Xor(key, 1, nonce12, ciphertext)
    }

    private fun buildPolyMacInput(aad: ByteArray, ct: ByteArray): ByteArray {
        val aadPad = (16 - (aad.size % 16)) % 16
        val ctPad = (16 - (ct.size % 16)) % 16
        val bb = ByteBuffer.allocate(aad.size + aadPad + ct.size + ctPad + 16).order(ByteOrder.LITTLE_ENDIAN)
        bb.put(aad)
        repeat(aadPad) { bb.put(0) }
        bb.put(ct)
        repeat(ctPad) { bb.put(0) }
        bb.putLong(aad.size.toLong())
        bb.putLong(ct.size.toLong())
        return bb.array()
    }

    private fun chacha20Xor(key: ByteArray, counter: Int, nonce12: ByteArray, input: ByteArray): ByteArray {
        val out = ByteArray(input.size)
        var blockCounter = counter
        var off = 0
        while (off < input.size) {
            val ks = chacha20Block(key, blockCounter++, nonce12)
            val n = minOf(64, input.size - off)
            for (i in 0 until n) out[off + i] = (input[off + i].toInt() xor ks[i].toInt()).toByte()
            off += n
        }
        return out
    }

    private fun chacha20Block(key: ByteArray, counter: Int, nonce12: ByteArray): ByteArray {
        val s = IntArray(16)
        s[0] = 0x61707865
        s[1] = 0x3320646E
        s[2] = 0x79622D32
        s[3] = 0x6B206574
        val kb = ByteBuffer.wrap(key).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until 8) s[4 + i] = kb.getInt()
        s[12] = counter
        val nb = ByteBuffer.wrap(nonce12).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until 3) s[13 + i] = nb.getInt()

        val x = s.copyOf()
        repeat(10) {
            quarterRound(x, 0, 4, 8, 12)
            quarterRound(x, 1, 5, 9, 13)
            quarterRound(x, 2, 6, 10, 14)
            quarterRound(x, 3, 7, 11, 15)
            quarterRound(x, 0, 5, 10, 15)
            quarterRound(x, 1, 6, 11, 12)
            quarterRound(x, 2, 7, 8, 13)
            quarterRound(x, 3, 4, 9, 14)
        }
        val out = ByteBuffer.allocate(64).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until 16) out.putInt(x[i] + s[i])
        return out.array()
    }

    private fun quarterRound(x: IntArray, a: Int, b: Int, c: Int, d: Int) {
        x[a] += x[b]; x[d] = Integer.rotateLeft(x[d] xor x[a], 16)
        x[c] += x[d]; x[b] = Integer.rotateLeft(x[b] xor x[c], 12)
        x[a] += x[b]; x[d] = Integer.rotateLeft(x[d] xor x[a], 8)
        x[c] += x[d]; x[b] = Integer.rotateLeft(x[b] xor x[c], 7)
    }

    private fun poly1305Mac(oneTimeKey32: ByteArray, msg: ByteArray): ByteArray {
        val rBytes = oneTimeKey32.copyOf(16)
        rBytes[3] = (rBytes[3].toInt() and 15).toByte()
        rBytes[7] = (rBytes[7].toInt() and 15).toByte()
        rBytes[11] = (rBytes[11].toInt() and 15).toByte()
        rBytes[15] = (rBytes[15].toInt() and 15).toByte()
        rBytes[4] = (rBytes[4].toInt() and 252).toByte()
        rBytes[8] = (rBytes[8].toInt() and 252).toByte()
        rBytes[12] = (rBytes[12].toInt() and 252).toByte()

        val r = java.math.BigInteger(1, rBytes.reversedArray())
        val s = java.math.BigInteger(1, oneTimeKey32.copyOfRange(16, 32).reversedArray())
        val p = java.math.BigInteger.ONE.shiftLeft(130).subtract(java.math.BigInteger.valueOf(5))

        var acc = java.math.BigInteger.ZERO
        var offset = 0
        while (offset < msg.size) {
            val blockLen = minOf(16, msg.size - offset)
            val chunk = ByteArray(blockLen + 1)
            System.arraycopy(msg, offset, chunk, 0, blockLen)
            chunk[blockLen] = 0x01
            val n = java.math.BigInteger(1, chunk.reversedArray())
            acc = acc.add(n).multiply(r).mod(p)
            offset += blockLen
        }
        acc = acc.add(s)
        val le = acc.toByteArray().reversedArray()
        return ByteArray(16).also { out ->
            val count = minOf(16, le.size)
            System.arraycopy(le, 0, out, 0, count)
        }
    }

    fun tai64nNow(): ByteArray {
        val nowMs = System.currentTimeMillis()
        val secs = (nowMs / 1000L) + 0x400000000000000AL
        val nanos = ((nowMs % 1000L) * 1_000_000L).toInt()
        return ByteBuffer.allocate(12).order(ByteOrder.BIG_ENDIAN)
            .putLong(secs)
            .putInt(nanos)
            .array()
    }

    data class HandshakeState(
        val clientPriv: ByteArray,
        val clientPub: ByteArray,
        val ephemPriv: ByteArray,
        val ephemPub: ByteArray,
        val serverPub: ByteArray,
        val senderIndex: Int,
        val reserved3: ByteArray,
        val chainingKey: ByteArray,
        val hash: ByteArray
    )

    data class TransportKeys(
        val sendKey: ByteArray,
        val recvKey: ByteArray,
        val localIndex: Int,
        val peerIndex: Int,
        val reserved3: ByteArray
    )

    fun createInitiation(
        clientPriv: ByteArray,
        serverPub: ByteArray,
        reserved3: ByteArray = ByteArray(3),
        senderIndex: Int = secureRandom.nextInt().let { if (it == 0) 1 else it },
        ephemPrivInput: ByteArray? = null,
        timestamp12: ByteArray = tai64nNow()
    ): Pair<ByteArray, HandshakeState> {
        val clientPub = publicKey(clientPriv)
        val ephemPriv = ephemPrivInput?.let { clampPrivateKey(it) } ?: generatePrivateKey()
        val ephemPub = publicKey(ephemPriv)

        var ck = blake2s(CONSTRUCTION)
        var h = blake2s(ck + IDENTIFIER)
        h = blake2s(h + serverPub)

        h = blake2s(h + ephemPub)
        ck = kdf1(ck, ephemPub)

        val ss1 = x25519(ephemPriv, serverPub)
        val (ck1, tempKey1) = kdf2(ck, ss1)
        ck = ck1
        val encStatic = aeadEncrypt(tempKey1, wireguardNonce(0L), clientPub, h)
        h = blake2s(h + encStatic)

        val ss2 = x25519(clientPriv, serverPub)
        val (ck2, tempKey2) = kdf2(ck, ss2)
        ck = ck2
        val encTs = aeadEncrypt(tempKey2, wireguardNonce(0L), timestamp12, h)
        h = blake2s(h + encTs)

        val res3 = ByteArray(3).also {
            System.arraycopy(reserved3, 0, it, 0, minOf(3, reserved3.size))
        }

        val bb = ByteBuffer.allocate(148).order(ByteOrder.LITTLE_ENDIAN)
        bb.put(0x01)
        bb.put(res3)
        bb.putInt(senderIndex)
        bb.put(ephemPub)
        bb.put(encStatic)
        bb.put(encTs)

        val withoutMacs = bb.array().copyOf(116)
        val mac1Key = blake2s(LABEL_MAC1 + serverPub)
        val mac1 = blake2s(withoutMacs, key = mac1Key, outLen = 16)
        bb.put(mac1)
        bb.put(ByteArray(16)) // mac2 zero

        return bb.array() to HandshakeState(
            clientPriv = clientPriv,
            clientPub = clientPub,
            ephemPriv = ephemPriv,
            ephemPub = ephemPub,
            serverPub = serverPub,
            senderIndex = senderIndex,
            reserved3 = res3,
            chainingKey = ck,
            hash = h
        )
    }

    fun consumeResponse(state: HandshakeState, responsePacket: ByteArray): TransportKeys? {
        if (responsePacket.size < 92) return null
        if (responsePacket[0].toInt() != 0x02) return null
        val bb = ByteBuffer.wrap(responsePacket).order(ByteOrder.LITTLE_ENDIAN)
        bb.position(4)
        val peerIndex = bb.getInt()
        val receiverIndex = bb.getInt()
        if (receiverIndex != state.senderIndex) return null
        val rePub = ByteArray(32).also { bb.get(it) }
        val encEmpty = ByteArray(16).also { bb.get(it) }

        var h = blake2s(state.hash + rePub)
        var ck = kdf1(state.chainingKey, rePub)
        ck = kdf1(ck, x25519(state.ephemPriv, rePub))
        ck = kdf1(ck, x25519(state.clientPriv, rePub))
        val (ckFinal, tau, k) = kdf3(ck, ByteArray(32))
        h = blake2s(h + tau)
        aeadDecrypt(k, wireguardNonce(0L), encEmpty, h) ?: return null

        val (sendKey, recvKey) = kdf2(ckFinal, ByteArray(0))
        return TransportKeys(
            sendKey = sendKey,
            recvKey = recvKey,
            localIndex = state.senderIndex,
            peerIndex = peerIndex,
            reserved3 = state.reserved3
        )
    }

    fun wrapDataPacket(keys: TransportKeys, counter: Long, rawIpPacket: ByteArray): ByteArray {
        val paddedLen = if (rawIpPacket.isEmpty()) 0 else ((rawIpPacket.size + 15) / 16) * 16
        val padded = rawIpPacket.copyOf(paddedLen)
        val encrypted = aeadEncrypt(keys.sendKey, wireguardNonce(counter), padded, ByteArray(0))
        val out = ByteBuffer.allocate(16 + encrypted.size).order(ByteOrder.LITTLE_ENDIAN)
        out.put(0x04)
        out.put(keys.reserved3)
        out.putInt(keys.peerIndex)
        out.putLong(counter)
        out.put(encrypted)
        return out.array()
    }

    fun unwrapDataPacket(keys: TransportKeys, packet: ByteArray): ByteArray? {
        if (packet.size < 32 || packet[0].toInt() != 0x04) return null
        val bb = ByteBuffer.wrap(packet).order(ByteOrder.LITTLE_ENDIAN)
        bb.position(4)
        val receiverIndex = bb.getInt()
        if (receiverIndex != keys.localIndex) return null
        val counter = bb.getLong()
        val payload = packet.copyOfRange(16, packet.size)
        val plain = aeadDecrypt(keys.recvKey, wireguardNonce(counter), payload, ByteArray(0)) ?: return null
        if (plain.isEmpty()) return ByteArray(0) // keepalive
        val ipVer = (plain[0].toInt() ushr 4) and 0xF
        return when (ipVer) {
            4 -> {
                if (plain.size < 20) return null
                val totalLen = ((plain[2].toInt() and 0xFF) shl 8) or (plain[3].toInt() and 0xFF)
                if (totalLen in 20..plain.size) plain.copyOf(totalLen) else plain
            }
            6 -> {
                if (plain.size < 40) return null
                val payloadLen = ((plain[4].toInt() and 0xFF) shl 8) or (plain[5].toInt() and 0xFF)
                val totalLen = 40 + payloadLen
                if (totalLen in 40..plain.size) plain.copyOf(totalLen) else plain
            }
            else -> null
        }
    }
}

data class WireGuardWarpConfig(
    val clientPrivateKeyBase64: String,
    val peerPublicKeyBase64: String,
    val clientAddressV4: String,
    val endpointHost: String,
    val endpointPort: Int,
    val reservedBytes: ByteArray = ByteArray(3)
)

class WireGuardTunnelSession(
    private val service: VpnService,
    private val config: WireGuardWarpConfig,
    private val onStatusUpdate: (String) -> Unit,
    private val onUnexpectedDisconnect: (String) -> Unit
) {
    @Volatile
    private var running = false
    private var socket: DatagramSocket? = null
    private var readerThread: Thread? = null
    private var writerThread: Thread? = null

    suspend fun connectAndRun(
        builderFactory: (localIpV4: String) -> VpnService.Builder,
        onEstablished: () -> Unit
    ): Boolean = withContext(Dispatchers.IO) {
        val clientPriv = Base64.decode(config.clientPrivateKeyBase64, Base64.DEFAULT)
        val serverPub = Base64.decode(config.peerPublicKeyBase64, Base64.DEFAULT)
        val targetAddr = try {
            InetAddress.getAllByName(config.endpointHost)
                .sortedBy { if (it is Inet4Address) 0 else 1 }
                .firstOrNull()
        } catch (_: Exception) {
            null
        } ?: return@withContext false

        val sock = DatagramSocket()
        if (!service.protect(sock)) {
            sock.close()
            return@withContext false
        }
        sock.soTimeout = 3500
        sock.connect(InetSocketAddress(targetAddr, config.endpointPort))
        socket = sock

        val (initPkt, hsState) = WireGuardCrypto.createInitiation(
            clientPriv = clientPriv,
            serverPub = serverPub,
            reserved3 = config.reservedBytes
        )
        var transportKeys: WireGuardCrypto.TransportKeys? = null
        val rxBuf = ByteArray(2048)

        for (attempt in 1..3) {
            try {
                sock.send(DatagramPacket(initPkt, initPkt.size))
                val rx = DatagramPacket(rxBuf, rxBuf.size)
                sock.receive(rx)
                val pkt = rxBuf.copyOf(rx.length)
                val keys = WireGuardCrypto.consumeResponse(hsState, pkt)
                if (keys != null) {
                    transportKeys = keys
                    break
                }
            } catch (ce: CancellationException) {
                sock.close()
                throw ce
            } catch (_: Exception) {
                onStatusUpdate("WARP handshake retry $attempt/3 (${targetAddr.hostAddress}:${config.endpointPort})...")
            }
        }

        val activeKeys = transportKeys ?: run {
            sock.close()
            socket = null
            return@withContext false
        }

        // Send initial keepalive so peer NAT mapping opens cleanly
        val keepalivePkt = WireGuardCrypto.wrapDataPacket(activeKeys, 0L, ByteArray(0))
        runCatching { sock.send(DatagramPacket(keepalivePkt, keepalivePkt.size)) }

        val tunBuilder = builderFactory(config.clientAddressV4)
        val tunFd = tunBuilder.establish() ?: run {
            sock.close()
            socket = null
            return@withContext false
        }

        running = true
        sock.soTimeout = 20_000
        onEstablished()

        var txCounter = 1L
        val sendLock = Any()

        writerThread = thread(name = "wg-tun-writer", isDaemon = true) {
            val tunIn = FileInputStream(tunFd.fileDescriptor)
            val pktBuf = ByteArray(32768)
            var lastTxMs = System.currentTimeMillis()
            try {
                while (running) {
                    val len = tunIn.read(pktBuf)
                    if (len > 0) {
                        val rawIp = Arrays.copyOf(pktBuf, len)
                        // Ignore IPv6 packets when tunneling IPv4-only to avoid peer drops
                        val ver = (rawIp[0].toInt() ushr 4) and 0xF
                        if (ver == 4) {
                            val wirePkt = synchronized(sendLock) {
                                WireGuardCrypto.wrapDataPacket(activeKeys, txCounter++, rawIp)
                            }
                            sock.send(DatagramPacket(wirePkt, wirePkt.size))
                            lastTxMs = System.currentTimeMillis()
                        }
                    } else if (len < 0) {
                        break
                    } else {
                        val now = System.currentTimeMillis()
                        if (now - lastTxMs > 20_000L) {
                            val ka = synchronized(sendLock) {
                                WireGuardCrypto.wrapDataPacket(activeKeys, txCounter++, ByteArray(0))
                            }
                            sock.send(DatagramPacket(ka, ka.size))
                            lastTxMs = now
                        }
                    }
                }
            } catch (_: Exception) {
                if (running) onUnexpectedDisconnect("WARP tunnel write closed")
            } finally {
                runCatching { tunIn.close() }
                stop()
                runCatching { tunFd.close() }
            }
        }

        readerThread = thread(name = "wg-udp-reader", isDaemon = true) {
            val tunOut = FileOutputStream(tunFd.fileDescriptor)
            val udpBuf = ByteArray(32768)
            try {
                while (running) {
                    try {
                        val rx = DatagramPacket(udpBuf, udpBuf.size)
                        sock.receive(rx)
                        val raw = udpBuf.copyOf(rx.length)
                        val plainIp = WireGuardCrypto.unwrapDataPacket(activeKeys, raw)
                        if (plainIp != null && plainIp.size >= 20 && ((plainIp[0].toInt() ushr 4) and 0xF) == 4) {
                            tunOut.write(plainIp)
                        }
                    } catch (_: java.net.SocketTimeoutException) {
                        // Send keepalive on idle timeout
                        val ka = synchronized(sendLock) {
                            WireGuardCrypto.wrapDataPacket(activeKeys, txCounter++, ByteArray(0))
                        }
                        runCatching { sock.send(DatagramPacket(ka, ka.size)) }
                    }
                }
            } catch (_: Exception) {
                if (running) onUnexpectedDisconnect("WARP tunnel read closed")
            } finally {
                runCatching { tunOut.close() }
                stop()
                runCatching { tunFd.close() }
            }
        }
        true
    }

    fun stop() {
        running = false
        runCatching { socket?.close() }
        socket = null
        readerThread?.interrupt()
        writerThread?.interrupt()
    }
}
