package com.vyl.app

import com.vyl.app.core.SecureChannel
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SecureChannelTest {

    private fun sharedKeyPair(): Pair<ByteArray, ByteArray> {
        val a = SecureChannel.newKeyPair()
        val b = SecureChannel.newKeyPair()
        val secretA = SecureChannel.sharedSecret(a.private, b.public)
        val secretB = SecureChannel.sharedSecret(b.private, a.public)
        assertArrayEquals(secretA, secretB)
        return SecureChannel.deriveKey(secretA, "vyl-chat-v1|a|b") to
            SecureChannel.deriveKey(secretB, "vyl-chat-v1|a|b")
    }

    @Test
    fun ecdhDerivesTheSameSessionKeyOnBothSides() {
        val (keyA, keyB) = sharedKeyPair()
        assertArrayEquals(keyA, keyB)
        assertEquals(32, keyA.size)
    }

    @Test
    fun differentPeersDeriveDifferentKeys() {
        val a = SecureChannel.newKeyPair()
        val b = SecureChannel.newKeyPair()
        val c = SecureChannel.newKeyPair()
        val ab = SecureChannel.deriveKey(SecureChannel.sharedSecret(a.private, b.public), "x")
        val ac = SecureChannel.deriveKey(SecureChannel.sharedSecret(a.private, c.public), "x")
        assertFalse(ab.contentEquals(ac))
    }

    @Test
    fun sealedMessageRoundTrips() {
        val (keyA, keyB) = sharedKeyPair()
        val plaintext = "{\"type\":\"msg\",\"text\":\"hello 北京\"}".toByteArray()
        val sealed = SecureChannel.seal(keyA, plaintext)
        assertArrayEquals(plaintext, SecureChannel.open(keyB, sealed))
    }

    @Test
    fun tamperedOrWrongKeyPayloadIsRejected() {
        val (keyA, keyB) = sharedKeyPair()
        val sealed = SecureChannel.seal(keyA, "secret".toByteArray())
        val tampered = sealed.substring(0, 10) +
            (if (sealed[10] == 'A') 'B' else 'A') +
            sealed.substring(11)
        assertNull(SecureChannel.open(keyA, tampered))
        val other = SecureChannel.newKeyPair()
        val wrongKey = SecureChannel.deriveKey(SecureChannel.sharedSecret(other.private, other.public), "x")
        assertNull(SecureChannel.open(wrongKey, sealed))
        assertNull(SecureChannel.open(keyB, "not base64 at all!"))
    }

    @Test
    fun voiceFramesAreBoundToTheirSequenceNumber() {
        val (txKey, rxKey) = sharedKeyPair()
        val frame = SecureChannel.sealFrame(txKey, 7L, ByteArray(640) { 1 })
        assertNotNull(SecureChannel.openFrame(rxKey, 7L, frame))
        assertNull(SecureChannel.openFrame(rxKey, 8L, frame))
    }

    @Test
    fun publicKeyEncodingRoundTrips() {
        val pair = SecureChannel.newKeyPair()
        val encoded = SecureChannel.encodePublicKey(pair.public)
        val decoded = SecureChannel.decodePublicKey(encoded)
        assertTrue(decoded.encoded.contentEquals(pair.public.encoded))
        assertTrue(SecureChannel.fingerprint(decoded).isNotBlank())
    }
}
