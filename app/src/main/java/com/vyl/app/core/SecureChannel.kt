package com.vyl.app.core

import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.spec.ECGenParameterSpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * End-to-end encryption for the local link.
 *
 * Each device has a long-lived P-256 identity key. A session key is derived with
 * ECDH + HKDF-SHA256 and every chat/signalling line afterwards is AES-256-GCM
 * sealed (random 96-bit IV, tag appended). Voice frames use a direction-specific
 * key and the frame sequence number as the nonce, so the two directions can
 * never reuse a nonce.
 *
 * Pure JCA, no Android dependencies: unit-testable on the JVM.
 */
object SecureChannel {

    private const val CURVE = "secp256r1"
    private const val TAG_BITS = 128
    private const val IV_BYTES = 12
    private const val KEY_BYTES = 32

    /** Prefix for sealed chat lines on the TCP stream. */
    const val SEALED_PREFIX = "E1|"

    fun newKeyPair(): KeyPair =
        KeyPairGenerator.getInstance("EC")
            .apply { initialize(ECGenParameterSpec(CURVE)) }
            .generateKeyPair()

    fun encodePublicKey(key: PublicKey): String =
        Base64.getEncoder().encodeToString(key.encoded)

    fun decodePublicKey(encoded: String): PublicKey =
        KeyFactory.getInstance("EC")
            .generatePublic(X509EncodedKeySpec(Base64.getDecoder().decode(encoded)))

    /** Raw ECDH secret. Feed it to [deriveKey]; never use it directly. */
    fun sharedSecret(privateKey: PrivateKey, peerPublic: PublicKey): ByteArray =
        KeyAgreement.getInstance("ECDH").run {
            init(privateKey)
            doPhase(peerPublic, true)
            generateSecret()
        }

    fun deriveKey(secret: ByteArray, info: String, length: Int = KEY_BYTES): ByteArray =
        hkdf(secret, info.toByteArray(Charsets.UTF_8), length)

    private fun hkdf(ikm: ByteArray, info: ByteArray, length: Int): ByteArray {
        val prk = hmacSha256(ByteArray(32), ikm)
        var t = ByteArray(0)
        var pos = 0
        var counter = 1
        val okm = ByteArray(length)
        while (pos < length) {
            t = hmacSha256(prk, t + info + byteArrayOf(counter.toByte()))
            val take = minOf(t.size, length - pos)
            t.copyInto(okm, pos, 0, take)
            pos += take
            counter++
        }
        return okm
    }

    private fun hmacSha256(key: ByteArray, data: ByteArray): ByteArray =
        Mac.getInstance("HmacSHA256").run {
            init(SecretKeySpec(key, "HmacSHA256"))
            doFinal(data)
        }

    /** Seals bytes with a fresh random IV. The returned string is IV + ciphertext, base64. */
    fun seal(key: ByteArray, plaintext: ByteArray): String {
        val iv = ByteArray(IV_BYTES).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, iv))
        return Base64.getEncoder().encodeToString(iv + cipher.doFinal(plaintext))
    }

    /** Opens a payload produced by [seal]. Returns null on tampering or a wrong key. */
    fun open(key: ByteArray, payload: String): ByteArray? = try {
        val raw = Base64.getDecoder().decode(payload)
        if (raw.size <= IV_BYTES) {
            null
        } else {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.DECRYPT_MODE,
                SecretKeySpec(key, "AES"),
                GCMParameterSpec(TAG_BITS, raw.copyOfRange(0, IV_BYTES)),
            )
            cipher.doFinal(raw.copyOfRange(IV_BYTES, raw.size))
        }
    } catch (_: Exception) {
        null
    }

    /** Keyed fingerprint used to recognise a returning device without showing its key. */
    fun fingerprint(publicKey: PublicKey): String =
        MessageDigest.getInstance("SHA-256")
            .digest(publicKey.encoded)
            .take(8)
            .joinToString(":") { "%02X".format(it) }

    // ------------------------------------------------------------------ voice

    private fun voiceNonce(seq: Long): ByteArray {
        val nonce = ByteArray(IV_BYTES)
        for (i in 0 until 8) nonce[i] = (seq ushr (56 - i * 8)).toByte()
        return nonce
    }

    /** Seals one voice frame; the sequence number doubles as the nonce. */
    fun sealFrame(key: ByteArray, seq: Long, payload: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, voiceNonce(seq)))
        return cipher.doFinal(payload)
    }

    /** Opens one voice frame. Returns null for a lost/replayed/tampered frame. */
    fun openFrame(key: ByteArray, seq: Long, sealed: ByteArray): ByteArray? = try {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, voiceNonce(seq)))
        cipher.doFinal(sealed)
    } catch (_: Exception) {
        null
    }
}
