package com.example

import com.example.data.local.BackupManager
import com.example.data.local.ContactEntity
import com.example.data.local.SipAccountEntity
import com.example.data.local.SoftphoneRepository
import com.example.data.local.SpamRuleEntity
import com.example.data.local.UserSettings
import com.example.domain.model.NetworkQualityRating
import com.example.network.NetworkQualityMonitor
import com.example.security.KeystoreCryptoManager
import com.example.security.RedactingLogger
import com.example.sip.SipProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SoftphoneCoreUnitTest {

    @Test
    fun `sip register builder and parser round trip`() {
        val raw = SipProtocol.buildRegister(
            username = "1001",
            domain = "pbx.example.com",
            registrarHost = "pbx.example.com",
            port = 5060,
            localIp = "10.0.2.15",
            localPort = 54321,
            transport = "UDP",
            callId = "test-call-id@10.0.2.15",
            cseq = 1,
            fromTag = "tag123",
            branch = "z9hG4bKbranch"
        )
        val parsed = SipProtocol.parseMessage(raw)
        assertNotNull(parsed)
        assertTrue(parsed!!.isRequest)
        assertEquals("REGISTER", parsed.method)
        assertEquals("test-call-id@10.0.2.15", parsed.callId())
        assertEquals("tag123", parsed.fromTag())
    }

    @Test
    fun `sip digest challenge solver produces valid md5 authorization header`() {
        val rawChallenge = """
            SIP/2.0 401 Unauthorized
            Via: SIP/2.0/UDP 10.0.2.15:5060;branch=z9hG4bK1
            From: <sip:1001@pbx.example.com>;tag=abc
            To: <sip:1001@pbx.example.com>;tag=def
            Call-ID: reg-1@10.0.2.15
            CSeq: 1 REGISTER
            WWW-Authenticate: Digest realm="pbx.example.com", nonce="99887766", qop="auth", algorithm=MD5
            Content-Length: 0
            
            
        """.trimIndent().replace("\n", "\r\n")
        val msg = SipProtocol.parseMessage(rawChallenge)!!
        val challenge = SipProtocol.parseDigestChallenge(msg)
        assertNotNull(challenge)
        assertEquals("pbx.example.com", challenge!!.realm)
        val authHeader = SipProtocol.buildDigestAuthHeader(
            challenge = challenge,
            username = "1001",
            password = "secret-password",
            method = "REGISTER",
            uri = "sip:pbx.example.com:5060"
        )
        assertTrue(authHeader.contains("username=\"1001\""))
        assertTrue(authHeader.contains("response=\""))
        assertFalse(authHeader.contains("secret-password"))
    }

    @Test
    fun `sdp offer and parser handle codecs and srtp`() {
        val sdp = SipProtocol.buildSdpOffer(
            localIp = "192.168.1.25",
            rtpPort = 40002,
            codecs = listOf("PCMU", "PCMA", "OPUS"),
            srtpEnabled = true
        )
        val parsed = SipProtocol.parseSdp(sdp)
        assertNotNull(parsed)
        assertEquals("192.168.1.25", parsed!!.remoteIp)
        assertEquals(40002, parsed.remoteAudioPort)
        assertTrue(parsed.codecs.contains("PCMU"))
        assertTrue(parsed.codecs.contains("PCMA"))
        assertTrue(parsed.srtpCryptoLine != null)
    }

    @Test
    fun `t9 contact matching matches digits and name`() {
        val contact = ContactEntity(
            displayName = "Alice Mercer",
            primaryNumber = "+1 555 234 9000",
            normalizedNumber = "+15552349000"
        )
        assertTrue(SoftphoneRepository.matchesT9(contact, "25423")) // ALICE
        assertTrue(SoftphoneRepository.matchesT9(contact, "9000"))
        assertFalse(SoftphoneRepository.matchesT9(contact, "99999"))
    }

    @Test
    fun `network quality scoring maps thresholds accurately`() {
        val excellent = NetworkQualityMonitor.computeScore(true, 25, 3f, 0f, -55)
        val poor = NetworkQualityMonitor.computeScore(true, 320, 55f, 5f, -88)
        assertEquals(NetworkQualityRating.EXCELLENT, NetworkQualityMonitor.scoreToRating(excellent))
        assertEquals(NetworkQualityRating.POOR, NetworkQualityMonitor.scoreToRating(poor))
        assertEquals(NetworkQualityRating.POOR, NetworkQualityMonitor.scoreToRating(NetworkQualityMonitor.computeScore(false, 20, 1f, 0f, null)))
    }

    @Test
    fun `redacting logger masks sip uris and auth headers`() {
        RedactingLogger.redactionEnabled = true
        val sanitized = RedactingLogger.sanitize("Authorization: Digest password=1234 sip:alice@pbx.local +15551234567")
        assertFalse(sanitized.contains("1234"))
        assertFalse(sanitized.contains("alice@pbx.local"))
        assertFalse(sanitized.contains("555123"))
    }

    @Test
    fun `pbkdf2 pin and encrypted backup exclude plaintext passwords`() {
        val crypto = KeystoreCryptoManager()
        val (hash, salt) = crypto.hashPin("4829")
        assertTrue(crypto.verifyPin("4829", hash, salt))
        assertFalse(crypto.verifyPin("0000", hash, salt))

        val backupManager = BackupManager(crypto)
        val encrypted = backupManager.createEncryptedBackup(
            passphrase = "StrongArchivePassword!",
            settings = UserSettings(displayName = "Alex"),
            sipAccounts = listOf(
                SipAccountEntity(
                    label = "Home SIP",
                    username = "alex",
                    domain = "sip.example.org",
                    encryptedPassword = "cipher-blob-never-exported"
                )
            ),
            contacts = emptyList(),
            spamRules = listOf(SpamRuleEntity(pattern = "1800", label = "Telemarketer"))
        )
        assertFalse(encrypted.contains("cipher-blob-never-exported"))
        val restored = backupManager.decryptAndValidateBackup(encrypted, "StrongArchivePassword!")
        assertEquals("Alex", restored.displayName)
        assertEquals(1, restored.sipAccounts.size)
        assertTrue(restored.sipAccounts.first().passwordOmitted)
        assertEquals(1, restored.spamRules.size)
    }
}
