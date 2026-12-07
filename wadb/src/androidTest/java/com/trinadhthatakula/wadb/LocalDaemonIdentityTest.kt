package com.trinadhthatakula.wadb

import android.net.LocalServerSocket
import android.net.LocalSocket
import android.net.LocalSocketAddress
import android.os.Process
import java.io.IOException
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class LocalDaemonIdentityTest {
    @Test(timeout = 5_000)
    fun ordinaryAppReceivesNoChallenge() {
        val address = LocalSocketAddress("wadb-test-" + UUID.randomUUID())
        LocalServerSocket(address.name).use { server ->
            LocalSocket().use { client ->
                client.connect(address)
                server.accept().use { peer ->
                    assertEquals(Process.myUid(), peer.peerCredentials.uid)
                    val error = assertThrows(IOException::class.java) {
                        WadbSession.writeDaemonChallenge(peer, ByteArray(32) { 42 })
                    }
                    assertEquals("The local endpoint is not the Android debugging daemon.", error.message)
                }
                assertEquals(-1, client.inputStream.read())
            }
        }
    }
}
