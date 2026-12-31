package com.example.utils

import java.security.MessageDigest

/**
 * Normalizes and SHA-256 hashes phone numbers locally so raw contact numbers
 * are never uploaded to servers during Discover People contact matching.
 */
object ContactHashHelper {
    fun normalizeDigits(raw: String): String? {
        val digitsOnly = raw.filter { it.isDigit() }
        if (digitsOnly.length < 7) return null
        return if (digitsOnly.length > 10) digitsOnly.takeLast(10) else digitsOnly
    }

    fun normalizeAndHashPhone(raw: String): String? {
        val normalized = normalizeDigits(raw) ?: return null
        val digest = MessageDigest.getInstance("SHA-256").digest(normalized.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}
