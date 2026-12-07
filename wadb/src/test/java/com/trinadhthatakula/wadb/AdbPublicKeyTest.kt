package com.trinadhthatakula.wadb

import java.math.BigInteger
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyPairGenerator
import java.security.interfaces.RSAPublicKey
import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class AdbPublicKeyTest {
    @Test
    fun encodesTheAdbRsaStructureAndDisplayName() {
        val key = newKey(2048)
        val encoded = AdbPublicKey.encode(key, "WADB 世界").toString(Charsets.UTF_8)
        val payload = Base64.getDecoder().decode(encoded.substringBefore(' '))
        val words = ByteBuffer.wrap(payload).order(ByteOrder.LITTLE_ENDIAN)
        val wordRange = BigInteger.ONE.shiftLeft(32)

        assertEquals("WADB 世界\u0000", encoded.substringAfter(' '))
        assertEquals(524, payload.size)
        assertEquals(64, words.int)
        val negativeInverse = BigInteger.valueOf(Integer.toUnsignedLong(words.int))
        assertEquals(wordRange.subtract(BigInteger.ONE), key.modulus.multiply(negativeInverse).mod(wordRange))
        assertEquals(key.modulus, words.readPublicInteger())
        assertEquals(BigInteger.ONE.shiftLeft(4096).mod(key.modulus), words.readPublicInteger())
        assertEquals(key.publicExponent.toInt(), words.int)
        assertEquals(0, words.remaining())
    }

    @Test
    fun rejectsUnsupportedPublicKeysAndControlCharacters() {
        assertThrows(IllegalArgumentException::class.java) {
            AdbPublicKey.encode(newKey(1024), "WADB")
        }
        assertThrows(IllegalArgumentException::class.java) {
            AdbPublicKey.validateDisplayName("WADB\u0000")
        }
    }

    private fun newKey(bits: Int): RSAPublicKey =
        KeyPairGenerator.getInstance("RSA").apply { initialize(bits) }.generateKeyPair().public as RSAPublicKey

    private fun ByteBuffer.readPublicInteger(): BigInteger {
        val bytes = ByteArray(256)
        get(bytes)
        return BigInteger(1, bytes.reversedArray())
    }
}
