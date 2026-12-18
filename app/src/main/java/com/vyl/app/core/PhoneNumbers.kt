package com.vyl.app.core

import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Phone-number identity without a server.
 *
 * A device advertises a salted, slow hash of its owner's number. Another phone
 * hashes the numbers it knows (contacts, manually added people) with the same
 * salt and compares. The number itself never goes on the wire, and an observer
 * cannot cheaply test guesses because each guess costs a full PBKDF2 run.
 *
 * Pure JVM (JCA only) so it is unit-testable.
 */
object PhoneNumbers {

    private const val ITERATIONS = 12_000
    private const val KEY_BITS = 256

    /** Digits only: "+1 (555) 010-9999" and "15550109999" become "15550109999". */
    fun digits(raw: String): String = raw.filter { it.isDigit() }

    /** The last 10 digits, so numbers stored with and without a country code still match. */
    fun shortDigits(raw: String): String {
        val d = digits(raw)
        return if (d.length > 10) d.takeLast(10) else d
    }

    /** True when two written forms plausibly mean the same line. */
    fun sameNumber(a: String, b: String): Boolean {
        val da = digits(a)
        val db = digits(b)
        if (da.isEmpty() || db.isEmpty()) return false
        return da == db || shortDigits(da) == shortDigits(db)
    }

    fun newSalt(): String =
        ByteArray(8).also { SecureRandom().nextBytes(it) }
            .joinToString("") { "%02x".format(it) }

    /** Hash of the complete digit string. */
    fun fullHash(salt: String, number: String): String =
        hash(salt, digits(number))

    /** Hash of the last 10 digits (equals [fullHash] for short numbers). */
    fun shortHash(salt: String, number: String): String =
        hash(salt, shortDigits(number))

    private fun hash(salt: String, digits: String): String {
        if (digits.isEmpty()) return ""
        val spec = PBEKeySpec(digits.toCharArray(), salt.toByteArray(Charsets.UTF_8), ITERATIONS, KEY_BITS)
        val bytes = try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } catch (_: Exception) {
            // A device without PBKDF2-HMAC-SHA256 simply cannot match numbers.
            return ""
        } finally {
            spec.clearPassword()
        }
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes).take(22)
    }
}
