package com.example.dagus.data.service

import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Cross-API PBKDF2-HMAC-SHA256 password hashing compatible with Android API 24+.
 * Falls back transparently to pure RFC 2898 HMAC-SHA256 derivation on Android 7.0/7.1
 * tablets where JCE `PBKDF2WithHmacSHA256` is unavailable, producing identical hashes.
 */
object PasswordSecurity {
    private const val ALGORITHM = "PBKDF2WithHmacSHA256"
    private const val HMAC_SHA256 = "HmacSHA256"
    private const val DEFAULT_ITERATIONS = 20_000
    private const val KEY_LENGTH_BYTES = 32
    private const val SALT_BYTES = 16
    private const val PREFIX = "pbkdf2_sha256"

    fun hashPassword(plainPassword: String): String {
        val salt = ByteArray(SALT_BYTES)
        SecureRandom().nextBytes(salt)
        val derived = deriveKey(plainPassword, salt, DEFAULT_ITERATIONS, KEY_LENGTH_BYTES)
        val saltB64 = Base64.encodeToString(salt, Base64.NO_WRAP)
        val hashB64 = Base64.encodeToString(derived, Base64.NO_WRAP)
        return "$PREFIX$$DEFAULT_ITERATIONS$$saltB64$$hashB64"
    }

    fun verifyPassword(plainPassword: String, storedHash: String): Boolean {
        val cleanStored = storedHash.trim()
        if (cleanStored.isEmpty()) return false

        // 1. Primary format: pbkdf2_sha256$iterations$saltB64$hashB64
        val parts = cleanStored.split("$")
        if (parts.size == 4 && parts[0] == PREFIX) {
            val iterations = parts[1].toIntOrNull() ?: return false
            if (iterations < 1_000 || iterations > 500_000) return false
            return try {
                val salt = Base64.decode(parts[2], Base64.NO_WRAP)
                val expected = Base64.decode(parts[3], Base64.NO_WRAP)
                val actual = deriveKey(plainPassword, salt, iterations, expected.size)
                MessageDigest.isEqual(expected, actual)
            } catch (_: Exception) {
                false
            }
        }

        // 2. Web compatibility: sha256$<64-char hex> or raw 64-char hex SHA-256
        val hexCandidate = when {
            cleanStored.startsWith("sha256$", ignoreCase = true) -> cleanStored.substring(7).trim()
            cleanStored.length == 64 && cleanStored.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' } -> cleanStored
            else -> null
        }
        if (hexCandidate != null && hexCandidate.length == 64) {
            return try {
                val expected = hexToBytes(hexCandidate)
                val actual = MessageDigest.getInstance("SHA-256")
                    .digest(plainPassword.toByteArray(Charsets.UTF_8))
                MessageDigest.isEqual(expected, actual)
            } catch (_: Exception) {
                false
            }
        }

        return false
    }

    private fun hexToBytes(hex: String): ByteArray {
        val len = hex.length
        val out = ByteArray(len / 2)
        var i = 0
        while (i < len) {
            out[i / 2] = ((Character.digit(hex[i], 16) shl 4) + Character.digit(hex[i + 1], 16)).toByte()
            i += 2
        }
        return out
    }

    internal fun deriveKey(
        password: String,
        salt: ByteArray,
        iterations: Int,
        keyLengthBytes: Int
    ): ByteArray {
        return try {
            val spec = PBEKeySpec(password.toCharArray(), salt, iterations, keyLengthBytes * 8)
            try {
                SecretKeyFactory.getInstance(ALGORITHM).generateSecret(spec).encoded
            } finally {
                spec.clearPassword()
            }
        } catch (_: Exception) {
            deriveKeyHmacFallback(password.toByteArray(Charsets.UTF_8), salt, iterations, keyLengthBytes)
        }
    }

    internal fun deriveKeyHmacFallback(
        passwordBytes: ByteArray,
        salt: ByteArray,
        iterations: Int,
        keyLengthBytes: Int
    ): ByteArray {
        val mac = Mac.getInstance(HMAC_SHA256)
        mac.init(SecretKeySpec(passwordBytes, HMAC_SHA256))
        val hLen = mac.macLength
        val blockCount = (keyLengthBytes + hLen - 1) / hLen
        val output = ByteArray(blockCount * hLen)
        val intBlock = ByteArray(4)

        for (i in 1..blockCount) {
            intBlock[0] = (i ushr 24).toByte()
            intBlock[1] = (i ushr 16).toByte()
            intBlock[2] = (i ushr 8).toByte()
            intBlock[3] = i.toByte()

            mac.reset()
            mac.update(salt)
            var u = mac.doFinal(intBlock)
            val t = u.copyOf()

            for (iter in 1 until iterations) {
                mac.reset()
                u = mac.doFinal(u)
                for (j in t.indices) {
                    t[j] = (t[j].toInt() xor u[j].toInt()).toByte()
                }
            }
            System.arraycopy(t, 0, output, (i - 1) * hLen, hLen)
        }
        return output.copyOf(keyLengthBytes)
    }
}
