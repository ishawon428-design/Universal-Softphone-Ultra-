package com.example.sip

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID

data class SipMessage(
    val isRequest: Boolean,
    val method: String = "",
    val requestUri: String = "",
    val statusCode: Int = 0,
    val reasonPhrase: String = "",
    val headers: Map<String, List<String>> = emptyMap(),
    val body: String = ""
) {
    fun header(name: String): String? =
        headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value?.firstOrNull()

    fun headerValues(name: String): List<String> =
        headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value.orEmpty()

    fun callId(): String = header("Call-ID") ?: header("i").orEmpty()
    fun cseq(): String = header("CSeq").orEmpty()
    fun fromTag(): String = extractTag(header("From") ?: header("f"))
    fun toTag(): String = extractTag(header("To") ?: header("t"))

    private fun extractTag(value: String?): String {
        if (value == null) return ""
        val match = Regex(";\\s*tag=([^;\\s>]+)", RegexOption.IGNORE_CASE).find(value)
        return match?.groupValues?.getOrNull(1).orEmpty()
    }
}

data class DigestChallenge(
    val realm: String,
    val nonce: String,
    val qop: String?,
    val opaque: String?,
    val algorithm: String,
    val isProxy: Boolean
)

data class ParsedSdp(
    val remoteIp: String,
    val remoteAudioPort: Int,
    val codecs: List<String>,
    val srtpCryptoLine: String?,
    val direction: String
)

object SipProtocol {
    fun generateCallId(host: String): String = "${UUID.randomUUID().toString().replace("-", "")}@$host"
    fun generateTag(): String = UUID.randomUUID().toString().take(12).replace("-", "")
    fun generateBranch(): String = "z9hG4bK${UUID.randomUUID().toString().take(14).replace("-", "")}"

    fun buildRegister(
        username: String,
        domain: String,
        registrarHost: String,
        port: Int,
        localIp: String,
        localPort: Int,
        transport: String,
        callId: String,
        cseq: Int,
        fromTag: String,
        branch: String,
        expiresSec: Int = 300,
        authHeaderName: String? = null,
        authHeaderValue: String? = null
    ): String {
        val requestUri = "sip:$registrarHost:$port;transport=${transport.lowercase()}"
        val aor = "<sip:$username@$domain>"
        val contact = "<sip:$username@$localIp:$localPort;transport=${transport.lowercase()}>"
        return buildString {
            append("REGISTER $requestUri SIP/2.0\r\n")
            append("Via: SIP/2.0/${transport.uppercase()} $localIp:$localPort;branch=$branch;rport\r\n")
            append("Max-Forwards: 70\r\n")
            append("From: \"$username\" $aor;tag=$fromTag\r\n")
            append("To: \"$username\" $aor\r\n")
            append("Call-ID: $callId\r\n")
            append("CSeq: $cseq REGISTER\r\n")
            append("Contact: $contact;expires=$expiresSec\r\n")
            append("Expires: $expiresSec\r\n")
            append("Allow: INVITE, ACK, CANCEL, BYE, OPTIONS, REFER, INFO, NOTIFY\r\n")
            append("User-Agent: UniversalSoftphone/1.0\r\n")
            if (authHeaderName != null && authHeaderValue != null) {
                append("$authHeaderName: $authHeaderValue\r\n")
            }
            append("Content-Length: 0\r\n\r\n")
        }
    }

    fun buildOptions(
        username: String,
        domain: String,
        targetHost: String,
        port: Int,
        localIp: String,
        localPort: Int,
        transport: String,
        callId: String,
        cseq: Int
    ): String {
        val requestUri = "sip:$targetHost:$port;transport=${transport.lowercase()}"
        val branch = generateBranch()
        val tag = generateTag()
        return buildString {
            append("OPTIONS $requestUri SIP/2.0\r\n")
            append("Via: SIP/2.0/${transport.uppercase()} $localIp:$localPort;branch=$branch;rport\r\n")
            append("Max-Forwards: 70\r\n")
            append("From: <sip:$username@$domain>;tag=$tag\r\n")
            append("To: <sip:$targetHost>\r\n")
            append("Call-ID: $callId\r\n")
            append("CSeq: $cseq OPTIONS\r\n")
            append("Contact: <sip:$username@$localIp:$localPort;transport=${transport.lowercase()}>\r\n")
            append("Accept: application/sdp\r\n")
            append("User-Agent: UniversalSoftphone/1.0\r\n")
            append("Content-Length: 0\r\n\r\n")
        }
    }

    fun buildInvite(
        username: String,
        domain: String,
        targetNumberOrUri: String,
        port: Int,
        localIp: String,
        localPort: Int,
        transport: String,
        callId: String,
        cseq: Int,
        fromTag: String,
        branch: String,
        sdpBody: String,
        authHeaderName: String? = null,
        authHeaderValue: String? = null
    ): String {
        val targetUri = if (targetNumberOrUri.startsWith("sip:", ignoreCase = true)) {
            targetNumberOrUri
        } else if (targetNumberOrUri.contains("@")) {
            "sip:$targetNumberOrUri"
        } else {
            "sip:$targetNumberOrUri@$domain:$port;transport=${transport.lowercase()}"
        }
        return buildString {
            append("INVITE $targetUri SIP/2.0\r\n")
            append("Via: SIP/2.0/${transport.uppercase()} $localIp:$localPort;branch=$branch;rport\r\n")
            append("Max-Forwards: 70\r\n")
            append("From: \"$username\" <sip:$username@$domain>;tag=$fromTag\r\n")
            append("To: <$targetUri>\r\n")
            append("Call-ID: $callId\r\n")
            append("CSeq: $cseq INVITE\r\n")
            append("Contact: <sip:$username@$localIp:$localPort;transport=${transport.lowercase()}>\r\n")
            append("Allow: INVITE, ACK, CANCEL, BYE, OPTIONS, REFER, INFO\r\n")
            append("Supported: replaces, timer\r\n")
            append("User-Agent: UniversalSoftphone/1.0\r\n")
            if (authHeaderName != null && authHeaderValue != null) {
                append("$authHeaderName: $authHeaderValue\r\n")
            }
            append("Content-Type: application/sdp\r\n")
            append("Content-Length: ${sdpBody.toByteArray(Charsets.UTF_8).size}\r\n\r\n")
            append(sdpBody)
        }
    }

    fun buildAck(
        requestUri: String,
        fromHeader: String,
        toHeader: String,
        localIp: String,
        localPort: Int,
        transport: String,
        callId: String,
        cseqNum: Int,
        branch: String = generateBranch()
    ): String = buildString {
        append("ACK $requestUri SIP/2.0\r\n")
        append("Via: SIP/2.0/${transport.uppercase()} $localIp:$localPort;branch=$branch;rport\r\n")
        append("Max-Forwards: 70\r\n")
        append("From: $fromHeader\r\n")
        append("To: $toHeader\r\n")
        append("Call-ID: $callId\r\n")
        append("CSeq: $cseqNum ACK\r\n")
        append("User-Agent: UniversalSoftphone/1.0\r\n")
        append("Content-Length: 0\r\n\r\n")
    }

    fun buildSimpleInDialogRequest(
        method: String,
        requestUri: String,
        fromHeader: String,
        toHeader: String,
        localIp: String,
        localPort: Int,
        transport: String,
        callId: String,
        cseqNum: Int,
        extraHeaders: Map<String, String> = emptyMap(),
        contentType: String? = null,
        body: String = ""
    ): String {
        val branch = generateBranch()
        return buildString {
            append("$method $requestUri SIP/2.0\r\n")
            append("Via: SIP/2.0/${transport.uppercase()} $localIp:$localPort;branch=$branch;rport\r\n")
            append("Max-Forwards: 70\r\n")
            append("From: $fromHeader\r\n")
            append("To: $toHeader\r\n")
            append("Call-ID: $callId\r\n")
            append("CSeq: $cseqNum $method\r\n")
            extraHeaders.forEach { (k, v) -> append("$k: $v\r\n") }
            if (contentType != null && body.isNotEmpty()) {
                append("Content-Type: $contentType\r\n")
            }
            append("Content-Length: ${body.toByteArray(Charsets.UTF_8).size}\r\n\r\n")
            if (body.isNotEmpty()) append(body)
        }
    }

    fun buildResponse(
        request: SipMessage,
        statusCode: Int,
        reasonPhrase: String,
        toTag: String,
        contactUri: String? = null,
        contentType: String? = null,
        body: String = ""
    ): String {
        val vias = request.headerValues("Via")
        val from = request.header("From").orEmpty()
        var to = request.header("To").orEmpty()
        if (!to.contains(";tag=", ignoreCase = true) && toTag.isNotEmpty()) {
            to = "$to;tag=$toTag"
        }
        val callId = request.callId()
        val cseq = request.cseq()
        return buildString {
            append("SIP/2.0 $statusCode $reasonPhrase\r\n")
            vias.forEach { append("Via: $it\r\n") }
            append("From: $from\r\n")
            append("To: $to\r\n")
            append("Call-ID: $callId\r\n")
            append("CSeq: $cseq\r\n")
            if (contactUri != null) {
                append("Contact: <$contactUri>\r\n")
            }
            if (contentType != null && body.isNotEmpty()) {
                append("Content-Type: $contentType\r\n")
            }
            append("User-Agent: UniversalSoftphone/1.0\r\n")
            append("Content-Length: ${body.toByteArray(Charsets.UTF_8).size}\r\n\r\n")
            if (body.isNotEmpty()) append(body)
        }
    }

    fun buildSdpOffer(
        localIp: String,
        rtpPort: Int,
        codecs: List<String> = listOf("PCMU", "PCMA", "OPUS"),
        srtpEnabled: Boolean = false,
        direction: String = "sendrecv",
        iceCandidates: List<String> = emptyList()
    ): String {
        val sessionId = System.currentTimeMillis() / 1000L
        val payloadTypes = mutableListOf<String>()
        val rtpmaps = mutableListOf<String>()
        codecs.forEach { codec ->
            when (codec.uppercase()) {
                "PCMU" -> {
                    payloadTypes += "0"
                    rtpmaps += "a=rtpmap:0 PCMU/8000"
                }
                "PCMA" -> {
                    payloadTypes += "8"
                    rtpmaps += "a=rtpmap:8 PCMA/8000"
                }
                "OPUS" -> {
                    payloadTypes += "111"
                    rtpmaps += "a=rtpmap:111 opus/48000/2"
                    rtpmaps += "a=fmtp:111 minptime=10;useinbandfec=1"
                }
            }
        }
        if (payloadTypes.isEmpty()) {
            payloadTypes += "0"
            rtpmaps += "a=rtpmap:0 PCMU/8000"
        }
        payloadTypes += "101"
        rtpmaps += "a=rtpmap:101 telephone-event/8000"
        rtpmaps += "a=fmtp:101 0-16"

        val proto = if (srtpEnabled) "RTP/SAVP" else "RTP/AVP"
        return buildString {
            append("v=0\r\n")
            append("o=UniversalSoftphone $sessionId $sessionId IN IP4 $localIp\r\n")
            append("s=Universal Softphone Session\r\n")
            append("c=IN IP4 $localIp\r\n")
            append("t=0 0\r\n")
            append("m=audio $rtpPort $proto ${payloadTypes.joinToString(" ")}\r\n")
            rtpmaps.forEach { append("$it\r\n") }
            if (srtpEnabled) {
                val keyMaterial = ByteArray(30).also { SecureRandom().nextBytes(it) }
                val b64 = encodeBase64(keyMaterial)
                append("a=crypto:1 AES_CM_128_HMAC_SHA1_80 inline:$b64\r\n")
            }
            iceCandidates.forEach { append("a=candidate:$it\r\n") }
            append("a=ptime:20\r\n")
            append("a=$direction\r\n")
        }
    }

    fun parseSdp(sdp: String): ParsedSdp? {
        if (sdp.isBlank()) return null
        var ip = ""
        var port = 0
        val codecs = mutableListOf<String>()
        var crypto: String? = null
        var direction = "sendrecv"
        sdp.lines().forEach { raw ->
            val line = raw.trim()
            when {
                line.startsWith("c=IN IP4 ") -> ip = line.removePrefix("c=IN IP4 ").trim()
                line.startsWith("m=audio ") -> {
                    val parts = line.split(" ")
                    port = parts.getOrNull(1)?.toIntOrNull() ?: 0
                }
                line.startsWith("a=rtpmap:") -> {
                    val codecName = line.substringAfter(" ").substringBefore("/")
                    codecs += codecName.uppercase()
                }
                line.startsWith("a=crypto:") -> crypto = line
                line == "a=sendonly" || line == "a=recvonly" || line == "a=inactive" || line == "a=sendrecv" -> {
                    direction = line.removePrefix("a=")
                }
            }
        }
        return if (ip.isNotBlank() && port > 0) {
            ParsedSdp(ip, port, codecs, crypto, direction)
        } else null
    }

    fun parseMessage(raw: String): SipMessage? {
        val separatorIdx = raw.indexOf("\r\n\r\n").let { if (it >= 0) it else raw.indexOf("\n\n") }
        val head = if (separatorIdx >= 0) raw.substring(0, separatorIdx) else raw
        val body = if (separatorIdx >= 0) {
            val offset = if (raw.startsWith("\r\n\r\n", separatorIdx)) 4 else 2
            raw.substring(separatorIdx + offset)
        } else ""

        val lines = head.split(Regex("\\r?\\n")).filter { it.isNotBlank() }
        if (lines.isEmpty()) return null

        val firstLine = lines.first().trim()
        val headers = linkedMapOf<String, MutableList<String>>()
        for (i in 1 until lines.size) {
            val idx = lines[i].indexOf(':')
            if (idx > 0) {
                val key = lines[i].substring(0, idx).trim()
                val value = lines[i].substring(idx + 1).trim()
                headers.getOrPut(key) { mutableListOf() }.add(value)
            }
        }

        return if (firstLine.startsWith("SIP/2.0", ignoreCase = true)) {
            val parts = firstLine.split(" ", limit = 3)
            val code = parts.getOrNull(1)?.toIntOrNull() ?: 0
            val reason = parts.getOrNull(2).orEmpty()
            SipMessage(
                isRequest = false,
                statusCode = code,
                reasonPhrase = reason,
                headers = headers,
                body = body
            )
        } else {
            val parts = firstLine.split(" ", limit = 3)
            if (parts.size < 2) return null
            SipMessage(
                isRequest = true,
                method = parts[0].uppercase(),
                requestUri = parts[1],
                headers = headers,
                body = body
            )
        }
    }

    fun parseDigestChallenge(msg: SipMessage): DigestChallenge? {
        val proxyAuth = msg.header("Proxy-Authenticate")
        val wwwAuth = msg.header("WWW-Authenticate")
        val header = proxyAuth ?: wwwAuth ?: return null
        val isProxy = proxyAuth != null
        val params = parseAuthParams(header.substringAfter("Digest ", ""))
        val realm = params["realm"] ?: return null
        val nonce = params["nonce"] ?: return null
        return DigestChallenge(
            realm = realm,
            nonce = nonce,
            qop = params["qop"],
            opaque = params["opaque"],
            algorithm = params["algorithm"] ?: "MD5",
            isProxy = isProxy
        )
    }

    fun buildDigestAuthHeader(
        challenge: DigestChallenge,
        username: String,
        password: String,
        method: String,
        uri: String
    ): String {
        val digestName = if (challenge.algorithm.startsWith("SHA-256", ignoreCase = true)) "SHA-256" else "MD5"
        val ha1 = hashHex("$username:${challenge.realm}:$password", digestName)
        val ha2 = hashHex("$method:$uri", digestName)
        val cnonce = UUID.randomUUID().toString().take(8)
        val nc = "00000001"
        val qop = challenge.qop?.split(",")?.map { it.trim() }?.firstOrNull { it == "auth" }
        val response = if (qop != null) {
            hashHex("$ha1:${challenge.nonce}:$nc:$cnonce:$qop:$ha2", digestName)
        } else {
            hashHex("$ha1:${challenge.nonce}:$ha2", digestName)
        }

        return buildString {
            append("Digest username=\"$username\", ")
            append("realm=\"${challenge.realm}\", ")
            append("nonce=\"${challenge.nonce}\", ")
            append("uri=\"$uri\", ")
            append("algorithm=${challenge.algorithm}, ")
            if (qop != null) {
                append("qop=$qop, nc=$nc, cnonce=\"$cnonce\", ")
            }
            if (!challenge.opaque.isNullOrBlank()) {
                append("opaque=\"${challenge.opaque}\", ")
            }
            append("response=\"$response\"")
        }
    }

    private fun parseAuthParams(raw: String): Map<String, String> {
        val map = mutableMapOf<String, String>()
        val regex = Regex("([a-zA-Z0-9_]+)=(\"([^\"]*)\"|([^,\\s]+))")
        regex.findAll(raw).forEach { m ->
            val key = m.groupValues[1].lowercase()
            val value = m.groupValues[3].ifEmpty { m.groupValues[4] }
            map[key] = value
        }
        return map
    }

    private fun hashHex(input: String, algorithm: String): String {
        val md = MessageDigest.getInstance(algorithm)
        return md.digest(input.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    }

    private fun encodeBase64(bytes: ByteArray): String {
        val table = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
        val sb = StringBuilder(((bytes.size + 2) / 3) * 4)
        var i = 0
        while (i < bytes.size) {
            val b0 = bytes[i++].toInt() and 0xFF
            val hasB1 = i < bytes.size
            val b1 = if (hasB1) bytes[i++].toInt() and 0xFF else 0
            val hasB2 = i < bytes.size
            val b2 = if (hasB2) bytes[i++].toInt() and 0xFF else 0
            val triple = (b0 shl 16) or (b1 shl 8) or b2
            sb.append(table[(triple ushr 18) and 0x3F])
            sb.append(table[(triple ushr 12) and 0x3F])
            sb.append(if (hasB1) table[(triple ushr 6) and 0x3F] else '=')
            sb.append(if (hasB2) table[triple and 0x3F] else '=')
        }
        return sb.toString()
    }
}
