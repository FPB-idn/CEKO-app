package com.example.util

import android.os.Build
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

object PasswordHasher {

    private const val ITERATIONS = 65_536
    private const val KEY_LENGTH_BITS = 256
    private const val SALT_BYTES = 16

    fun hashPassword(password: String): String {
        val salt = ByteArray(SALT_BYTES)
        SecureRandom().nextBytes(salt)
        val algorithm = defaultAlgorithm()
        val derived = deriveKey(password.toCharArray(), salt, ITERATIONS, algorithm)
        val encoder = Base64.getEncoder()
        return "v1$$algorithm$$ITERATIONS$${encoder.encodeToString(salt)}$${encoder.encodeToString(derived)}"
    }

    fun verifyPassword(password: String, storedHash: String): Boolean {
        val parts = storedHash.split("$")
        if (parts.size != 5 || parts[0] != "v1") return false
        val algorithm = parts[1]
        val iterations = parts[2].toIntOrNull() ?: return false
        val decoder = Base64.getDecoder()
        val salt = runCatching { decoder.decode(parts[3]) }.getOrNull() ?: return false
        val expected = runCatching { decoder.decode(parts[4]) }.getOrNull() ?: return false
        val actual = runCatching {
            deriveKey(password.toCharArray(), salt, iterations, algorithm)
        }.getOrNull() ?: return false
        return MessageDigest.isEqual(expected, actual)
    }

    private fun defaultAlgorithm(): String {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            "PBKDF2WithHmacSHA256"
        } else {
            "PBKDF2WithHmacSHA1"
        }
    }

    private fun deriveKey(
        chars: CharArray,
        salt: ByteArray,
        iterations: Int,
        algorithm: String
    ): ByteArray {
        val spec = PBEKeySpec(chars, salt, iterations, KEY_LENGTH_BITS)
        return try {
            SecretKeyFactory.getInstance(algorithm).generateSecret(spec).encoded
        } catch (_: Exception) {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }
}
