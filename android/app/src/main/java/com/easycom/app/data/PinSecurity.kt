package com.easycom.app.data

import java.security.MessageDigest
import java.security.SecureRandom

object PinSecurity {
    private const val DELIMITER = ":"

    fun hashPin(pin: String, saltHex: String = generateSaltHex()): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("$saltHex:$pin".toByteArray(Charsets.UTF_8))
        val hashHex = digest.joinToString("") { "%02x".format(it) }
        return "$saltHex$DELIMITER$hashHex"
    }

    fun verifyPin(pin: String, storedHash: String): Boolean {
        val parts = storedHash.split(DELIMITER)
        if (parts.size != 2) return false
        val salt = parts[0]
        return hashPin(pin, salt) == storedHash
    }

    fun isValidPinFormat(pin: String): Boolean {
        return pin.length in 4..8 && pin.all { it.isDigit() }
    }

    private fun generateSaltHex(): String {
        val bytes = ByteArray(8)
        SecureRandom().nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
