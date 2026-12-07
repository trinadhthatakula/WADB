package com.trinadhthatakula.wadb

import com.trinadhthatakula.wadb.internal.spake2.Spake2Context
import com.trinadhthatakula.wadb.internal.spake2.Spake2Role
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class PairingProtocolTest {
    private val clientKey = "example-public-key WADB\u0000".toByteArray()
    private val deviceGuid = "adb-test-device-guid"
    private val firstCode = ByteArray(70) { index -> index.toByte() }

    @Test(timeout = 10_000)
    fun exchangesAuthenticatedPeerIdentityAndClientPublicKey() {
        val (guid, received) = exchangeWithPeer(firstCode, firstCode)

        assertEquals(deviceGuid, guid)
        assertEquals(0, received[0].toInt())
        assertArrayEquals(clientKey, received.copyOfRange(1, 1 + clientKey.size))
        assertEquals(8192, received.size)
    }

    @Test(timeout = 10_000)
    fun rejectsAPeerWithADifferentPairingSecret() {
        val otherCode = firstCode.copyOf().apply { this[0] = 42 }

        val failure = assertThrows(IOException::class.java) {
            exchangeWithPeer(firstCode, otherCode)
        }

        assertEquals("Wireless debugging pairing authentication failed.", failure.message)
    }

    @Test(timeout = 10_000)
    fun rejectsTheSameCodeOnADifferentTlsChannel() {
        // The first six bytes encode the code. The remaining bytes come from this TLS session.
        val otherChannel = firstCode.copyOf().apply { this[lastIndex]++ }
        val failure = assertThrows(IOException::class.java) {
            exchangeWithPeer(firstCode, otherChannel)
        }
        assertEquals("Wireless debugging pairing authentication failed.", failure.message)
    }

    @Test(timeout = 10_000)
    fun rejectsAnAuthenticatedPeerWithoutADeviceGuid() {
        val failure = assertThrows(IOException::class.java) {
            exchangeWithPeer(firstCode, firstCode, peerType = 0)
        }

        assertEquals("The pairing peer did not return a valid device identity.", failure.message)
    }

    @Test
    fun rejectsAnUnexpectedLengthBeforeReadingAPayload() {
        val malformedPacket = ByteArrayOutputStream().apply {
            DataOutputStream(this).writeHeader(type = 0, size = Int.MAX_VALUE)
        }.toByteArray()

        val failure = assertThrows(IOException::class.java) {
            PairingProtocol.exchange(
                malformedPacket.inputStream(),
                ByteArrayOutputStream(),
                firstCode,
                PairingProtocol.clientInfo(clientKey),
            )
        }

        assertEquals("Unexpected wireless debugging pairing packet.", failure.message)
    }

    private fun exchangeWithPeer(
        clientSecret: ByteArray,
        peerSecret: ByteArray,
        peerType: Byte = 1,
    ): Pair<String, ByteArray> {
        val clientInput = PipedInputStream(16_384)
        val clientOutput = PipedOutputStream()
        val peerInput = PipedInputStream(clientOutput, 16_384)
        val peerOutput = PipedOutputStream(clientInput)
        val executor = Executors.newSingleThreadExecutor()
        val peer = executor.submit<ByteArray> {
            runPeer(DataInputStream(peerInput), DataOutputStream(peerOutput), peerSecret, peerType)
        }

        try {
            val guid = PairingProtocol.exchange(
                clientInput,
                clientOutput,
                clientSecret,
                PairingProtocol.clientInfo(clientKey),
            )
            return guid to peer.get(5, TimeUnit.SECONDS)
        } finally {
            peer.cancel(true)
            clientInput.close()
            clientOutput.close()
            peerInput.close()
            peerOutput.close()
            executor.shutdownNow()
        }
    }

    private fun runPeer(
        input: DataInputStream,
        output: DataOutputStream,
        secret: ByteArray,
        peerType: Byte,
    ): ByteArray {
        val spake = Spake2Context(
            Spake2Role.BOB,
            "adb pair server\u0000".toByteArray(),
            "adb pair client\u0000".toByteArray(),
        )
        try {
            val serverMessage = spake.generateMessage(secret)
            output.writeHeader(type = 0, size = serverMessage.size)
            output.write(serverMessage)
            output.flush()

            val clientMessage = input.readPayload(type = 0, size = 32)
            val key = authKey(spake.processMessage(clientMessage))
            val identity = ByteArray(8192).apply {
                this[0] = peerType
                deviceGuid.toByteArray().copyInto(this, destinationOffset = 1)
            }
            val encryptedIdentity = crypt(Cipher.ENCRYPT_MODE, key, identity)
            output.writeHeader(type = 1, size = encryptedIdentity.size)
            output.write(encryptedIdentity)
            output.flush()
            return crypt(Cipher.DECRYPT_MODE, key, input.readPayload(type = 1, size = 8208))
        } finally {
            spake.destroy()
        }
    }

    private fun authKey(secret: ByteArray): SecretKeySpec {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(ByteArray(32), "HmacSHA256"))
        mac.init(SecretKeySpec(mac.doFinal(secret), "HmacSHA256"))
        return SecretKeySpec(mac.doFinal("adb pairing_auth aes-128-gcm key\u0001".toByteArray()), 0, 16, "AES")
    }

    private fun crypt(mode: Int, key: SecretKeySpec, input: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(mode, key, GCMParameterSpec(128, ByteArray(12)))
        return cipher.doFinal(input)
    }

    private fun DataOutputStream.writeHeader(type: Int, size: Int) {
        writeByte(1)
        writeByte(type)
        writeInt(size)
    }

    private fun DataInputStream.readPayload(type: Int, size: Int): ByteArray {
        assertEquals(1, readUnsignedByte())
        assertEquals(type, readUnsignedByte())
        assertEquals(size, readInt())
        return ByteArray(size).also(::readFully)
    }
}
