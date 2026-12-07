package com.trinadhthatakula.wadb

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

class AdbShellTest {
    @Test fun splitHeadersMultibyteOutputStderrAndExit() {
        val output = ShellOutput(128)
        val frames = shellFrame(1, "héllo".toByteArray()) + shellFrame(2, "denied".toByteArray()) +
            shellFrame(3, byteArrayOf(7))
        frames.forEach { output.accept(byteArrayOf(it)) }
        assertEquals(WadbShellResult("héllo", "denied", 7, false), output.result())
    }

    @Test fun outputLimitStillDrainsToExit() {
        val output = ShellOutput(3)
        output.accept(shellFrame(1, "ok".toByteArray()) + shellFrame(2, "error".toByteArray()) +
            shellFrame(3, byteArrayOf(1)))
        assertEquals(WadbShellResult("ok", "e", 1, true), output.result())
    }

    @Test fun missingExitAndIncompleteFramesAreErrors() {
        val output = ShellOutput(64)
        output.accept(shellFrame(1, "x".toByteArray()).dropLast(1).toByteArray())
        assertThrows(IOException::class.java) { output.result() }
        output.accept("x".toByteArray())
        assertThrows(IOException::class.java) { output.result() }
    }

    @Test fun secureUpgradeRejectsPlaintextConnection() {
        val wire = AdbWire(packet("CNXN", 0x01000001, 4096).inputStream(), ByteArrayOutputStream())
        assertThrows(IOException::class.java) { wire.requestTls() }
    }

    @Test fun lateCloseFromPreviousCommandDoesNotDiscardNextCommand() {
        val packets = packet("OKAY", 9, 1) + packet("CLSE", 9, 1) +
            packet("CLSE", 9, 1) + packet("OKAY", 10, 2) +
            packet("WRTE", 10, 2, shellFrame(3, byteArrayOf(7))) + packet("CLSE", 10, 2)
        val wire = AdbWire(packets.inputStream(), ByteArrayOutputStream())
        wire.readService("localabstract:test") { }
        val output = ShellOutput(32)
        wire.readService("shell,v2,raw:exit 7", closeStdin = true, onData = output::accept)
        assertEquals(7, output.result().exitCode)
    }

    @Test fun interactiveStreamAcceptsMultipleLinesBeforeShellExit() {
        val packets = packet("OKAY", 7, 1) + packet("WRTE", 7, 1, "$ ".toByteArray()) +
            packet("OKAY", 7, 1) + packet("WRTE", 7, 1, "$ ".toByteArray()) +
            packet("OKAY", 7, 1) + packet("WRTE", 7, 1, "/system\r\n$ ".toByteArray()) + packet("CLSE", 7, 1)
        val sent = ByteArrayOutputStream()
        val wire = AdbWire(packets.inputStream(), sent)
        val stream = wire.openStream("shell,pty,TERM=dumb:")
        var acknowledgements = 0
        assertEquals("$ ", wire.readStream(stream)?.decodeToString())
        wire.writeStream(stream, "cd /system\n".toByteArray())
        assertEquals("$ ", wire.readStream(stream) { acknowledgements++ }?.decodeToString())
        wire.writeStream(stream, "pwd\n".toByteArray())
        assertEquals("/system\r\n$ ", wire.readStream(stream) { acknowledgements++ }?.decodeToString())
        assertEquals(2, acknowledgements)
        assertEquals(null, wire.readStream(stream))
    }

    @Test fun unexpectedStreamIsRejected() {
        val wire = AdbWire(packet("OKAY", 4, 2).inputStream(), ByteArrayOutputStream())
        assertThrows(IOException::class.java) { wire.readService("shell,v2,raw:id") { } }
    }

    private fun shellFrame(channel: Int, bytes: ByteArray) =
        ByteBuffer.allocate(5 + bytes.size).order(ByteOrder.LITTLE_ENDIAN)
            .put(channel.toByte()).putInt(bytes.size).put(bytes).array()

    private fun packet(type: String, first: Int, second: Int, data: ByteArray = byteArrayOf()): ByteArray {
        val tag = ByteBuffer.wrap(type.toByteArray()).order(ByteOrder.LITTLE_ENDIAN).int
        return ByteBuffer.allocate(24 + data.size).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(tag).putInt(first).putInt(second).putInt(data.size).putInt(0).putInt(tag.inv()).put(data).array()
    }
}
