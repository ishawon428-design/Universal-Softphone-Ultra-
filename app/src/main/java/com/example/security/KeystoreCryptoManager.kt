package com.example.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

data class EncryptedBlob(
    val cipherTextBase64: String,
    val ivBase64: String
)

/**
 * Hardware-backed Android Keystore AES-256-GCM encryption for SIP secrets,
 * plus PBKDF2-HMAC-SHA256 PIN hashing and password-derived AES-GCM backup encryption.
 */
class KeystoreCryptoManager {
    private val keyAlias = "universal_softphone_sip_master_key_v1"
    private val keystoreType = "AndroidKeyStore"
    private val gcmTransformation = "AES/GCM/NoPadding"
    private val gcmTagLengthBits = 128

    private fun getOrCreateMasterKey(): SecretKey {
        val keyStore = KeyStore.getInstance(keystoreType).apply { load(null) }
        val existing = keyStore.getKey(keyAlias, null) as? SecretKey
        if (existing != null) return existing

        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, keystoreType)
        val spec = KeyGenParameterSpec.Builder(
            keyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    fun encryptSecret(plaintext: String): EncryptedBlob {
        if (plaintext.isEmpty()) return EncryptedBlob("", "")
        return try {
            val cipher = Cipher.getInstance(gcmTransformation)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateMasterKey())
            val encrypted = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
            EncryptedBlob(
                cipherTextBase64 = encodeB64(encrypted),
                ivBase64 = encodeB64(cipher.iv)
            )
        } catch (t: Throwable) {
            RedactingLogger.e("KeystoreCrypto", "Keystore encryption failed", t)
            throw SecurityException("Unable to protect credential in Android Keystore", t)
        }
    }

    fun decryptSecret(cipherTextBase64: String, ivBase64: String): String {
        if (cipherTextBase64.isBlank() || ivBase64.isBlank()) return ""
        return try {
            val cipher = Cipher.getInstance(gcmTransformation)
            val iv = decodeB64(ivBase64)
            val encrypted = decodeB64(cipherTextBase64)
            cipher.init(
                Cipher.DECRYPT_MODE,
                getOrCreateMasterKey(),
                GCMParameterSpec(gcmTagLengthBits, iv)
            )
            String(cipher.doFinal(encrypted), Charsets.UTF_8)
        } catch (t: Throwable) {
            RedactingLogger.e("KeystoreCrypto", "Keystore decryption failed", t)
            ""
        }
    }

    fun deleteMasterKey() {
        runCatching {
            val keyStore = KeyStore.getInstance(keystoreType).apply { load(null) }
            if (keyStore.containsAlias(keyAlias)) {
                keyStore.deleteEntry(keyAlias)
            }
        }
    }

    fun hashPin(pin: String): Pair<String, String> {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val hash = pbkdf2(pin.toCharArray(), salt, iterations = 60_000, keyLengthBits = 256)
        return encodeB64(hash) to encodeB64(salt)
    }

    fun verifyPin(pin: String, storedHashBase64: String, storedSaltBase64: String): Boolean {
        if (pin.isEmpty() || storedHashBase64.isEmpty() || storedSaltBase64.isEmpty()) return false
        val salt = decodeB64(storedSaltBase64)
        val expectedHash = decodeB64(storedHashBase64)
        val actualHash = pbkdf2(pin.toCharArray(), salt, iterations = 60_000, keyLengthBits = 256)
        return MessageDigest.isEqual(expectedHash, actualHash)
    }

    fun encryptBackupPayload(plaintextJson: String, passphrase: String): String {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val keyBytes = pbkdf2(passphrase.toCharArray(), salt, iterations = 80_000, keyLengthBits = 256)
        val key = SecretKeySpec(keyBytes, "AES")
        val cipher = Cipher.getInstance(gcmTransformation)
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(gcmTagLengthBits, iv))
        val cipherBytes = cipher.doFinal(plaintextJson.toByteArray(Charsets.UTF_8))

        return "USBACKUP_V1:${encodeB64(salt)}:${encodeB64(iv)}:${encodeB64(cipherBytes)}"
    }

    fun decryptBackupPayload(envelope: String, passphrase: String): String {
        val parts = envelope.trim().split(":")
        require(parts.size == 4 && parts[0] == "USBACKUP_V1") {
            "Invalid backup archive format"
        }
        val salt = decodeB64(parts[1])
        val iv = decodeB64(parts[2])
        val cipherBytes = decodeB64(parts[3])
        val keyBytes = pbkdf2(passphrase.toCharArray(), salt, iterations = 80_000, keyLengthBits = 256)
        val key = SecretKeySpec(keyBytes, "AES")
        val cipher = Cipher.getInstance(gcmTransformation)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(gcmTagLengthBits, iv))
        return String(cipher.doFinal(cipherBytes), Charsets.UTF_8)
    }

    private fun pbkdf2(chars: CharArray, salt: ByteArray, iterations: Int, keyLengthBits: Int): ByteArray {
        val spec = PBEKeySpec(chars, salt, iterations, keyLengthBits)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        return factory.generateSecret(spec).encoded
    }

    companion object {
        private const val B64_CHARS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"

        fun encodeB64(bytes: ByteArray): String {
            val sb = StringBuilder(((bytes.size + 2) / 3) * 4)
            var i = 0
            while (i < bytes.size) {
                val b0 = bytes[i++].toInt() and 0xFF
                val hasB1 = i < bytes.size
                val b1 = if (hasB1) bytes[i++].toInt() and 0xFF else 0
                val hasB2 = i < bytes.size
                val b2 = if (hasB2) bytes[i++].toInt() and 0xFF else 0
                val triple = (b0 shl 16) or (b1 shl 8) or b2
                sb.append(B64_CHARS[(triple ushr 18) and 0x3F])
                sb.append(B64_CHARS[(triple ushr 12) and 0x3F])
                sb.append(if (hasB1) B64_CHARS[(triple ushr 6) and 0x3F] else '=')
                sb.append(if (hasB2) B64_CHARS[triple and 0x3F] else '=')
            }
            return sb.toString()
        }

        fun decodeB64(input: String): ByteArray {
            val clean = input.trim().filter { !it.isWhitespace() }
            if (clean.isEmpty()) return ByteArray(0)
            val inv = IntArray(128) { -1 }
            B64_CHARS.forEachIndexed { idx, c -> inv[c.code] = idx }
            val out = ArrayList<Byte>((clean.length * 3) / 4)
            var i = 0
            while (i + 3 < clean.length) {
                val c0 = inv[clean[i++].code]
                val c1 = inv[clean[i++].code]
                val ch2 = clean[i++]
                val ch3 = clean[i++]
                val c2 = if (ch2 == '=') 0 else inv[ch2.code]
                val c3 = if (ch3 == '=') 0 else inv[ch3.code]
                val triple = (c0 shl 18) or (c1 shl 12) or (c2 shl 6) or c3
                out.add(((triple ushr 16) and 0xFF).toByte())
                if (ch2 != '=') out.add(((triple ushr 8) and 0xFF).toByte())
                if (ch3 != '=') out.add((triple and 0xFF).toByte())
            }
            return out.toByteArray()
        }
    }
}
