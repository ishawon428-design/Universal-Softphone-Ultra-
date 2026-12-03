package com.example.sip

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.nio.ByteBuffer
import java.security.SecureRandom

data class StunResult(
    val mappedIp: String,
    val mappedPort: Int,
    val rttMs: Int
)

/**
 * RFC 5389 STUN Binding Request client over UDP to discover public NAT address and measure RTT.
 */
class StunClient {
    suspend fun discoverMappedAddress(stunHostPort: String, timeoutMs: Int = 2200): StunResult? =
        withContext(Dispatchers.IO) {
            if (stunHostPort.isBlank()) return@withContext null
            val parts = stunHostPort.trim().split(":")
            val host = parts[0]
            val port = parts.getOrNull(1)?.toIntOrNull() ?: 3478

            runCatching {
                val txId = ByteArray(12).also { SecureRandom().nextBytes(it) }
                val request = ByteBuffer.allocate(20).apply {
                    putShort(0x0001) // Binding Request
                    putShort(0x0000) // Length 0
                    putInt(0x2112A442) // Magic Cookie
                    put(txId)
                }.array()

                DatagramSocket().use { socket ->
                    socket.soTimeout = timeoutMs
                    val address = InetAddress.getByName(host)
                    val start = System.currentTimeMillis()
                    socket.send(DatagramPacket(request, request.size, address, port))

                    val buffer = ByteArray(512)
                    val responsePacket = DatagramPacket(buffer, buffer.size)
                    socket.receive(responsePacket)
                    val rtt = (System.currentTimeMillis() - start).toInt().coerceAtLeast(1)

                    parseStunResponse(buffer, responsePacket.length, rtt)
                }
            }.getOrNull()
        }

    private fun parseStunResponse(data: ByteArray, length: Int, rttMs: Int): StunResult? {
        if (length < 20) return null
        val bb = ByteBuffer.wrap(data, 0, length)
        val type = bb.short.toInt() and 0xFFFF
        if (type != 0x0101) return null // Binding Success Response
        val attrLen = bb.short.toInt() and 0xFFFF
        val magicCookie = bb.int
        val txId = ByteArray(12)
        bb.get(txId)

        var remaining = minOf(attrLen, length - 20)
        while (remaining >= 4 && bb.remaining() >= 4) {
            val attrType = bb.short.toInt() and 0xFFFF
            val len = bb.short.toInt() and 0xFFFF
            remaining -= 4
            if (bb.remaining() < len) break
            val attrBytes = ByteArray(len)
            bb.get(attrBytes)
            val pad = (4 - (len % 4)) % 4
            if (pad > 0 && bb.remaining() >= pad) {
                bb.position(bb.position() + pad)
            }
            remaining -= (len + pad)

            if (attrType == 0x0020 && len >= 8) { // XOR-MAPPED-ADDRESS
                val family = attrBytes[1].toInt() and 0xFF
                if (family == 0x01) { // IPv4
                    val xPort = ((attrBytes[2].toInt() and 0xFF) shl 8) or (attrBytes[3].toInt() and 0xFF)
                    val port = xPort xor (magicCookie ushr 16)
                    val cookieBytes = ByteBuffer.allocate(4).putInt(magicCookie).array()
                    val ipBytes = ByteArray(4) { i -> (attrBytes[4 + i].toInt() xor cookieBytes[i].toInt()).toByte() }
                    val ip = ipBytes.joinToString(".") { (it.toInt() and 0xFF).toString() }
                    return StunResult(ip, port, rttMs)
                }
            } else if (attrType == 0x0001 && len >= 8) { // MAPPED-ADDRESS
                val family = attrBytes[1].toInt() and 0xFF
                if (family == 0x01) {
                    val port = ((attrBytes[2].toInt() and 0xFF) shl 8) or (attrBytes[3].toInt() and 0xFF)
                    val ip = (0..3).joinToString(".") { i -> (attrBytes[4 + i].toInt() and 0xFF).toString() }
                    return StunResult(ip, port, rttMs)
                }
            }
        }
        return null
    }
}
