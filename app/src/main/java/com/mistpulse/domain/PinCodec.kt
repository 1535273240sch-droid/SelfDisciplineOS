package com.mistpulse.domain

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** Salt and stretch a short PIN locally. No raw PIN is persisted or sent to a worker. */
object PinCodec {
    private const val ITERATIONS = 210_000
    private val digits = Regex("[0-9]{6}")

    private fun derive(pin: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, ITERATIONS, 256)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    fun encode(pin: String): String {
        require(pin.matches(digits)) { "口令必须是 6 位数字" }
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val encoder = Base64.getEncoder()
        return listOf("v1", encoder.encodeToString(salt), encoder.encodeToString(derive(pin, salt))).joinToString(".")
    }

    fun matches(pin: String, encoded: String): Boolean {
        if (!pin.matches(digits)) return false
        val parts = encoded.split('.')
        if (parts.size != 3 || parts[0] != "v1") return false
        val decoder = Base64.getDecoder()
        return runCatching {
            MessageDigest.isEqual(derive(pin, decoder.decode(parts[1])), decoder.decode(parts[2]))
        }.getOrDefault(false)
    }
}
