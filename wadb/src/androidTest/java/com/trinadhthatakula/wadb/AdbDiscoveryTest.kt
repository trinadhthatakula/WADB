package com.trinadhthatakula.wadb

import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import androidx.test.platform.app.InstrumentationRegistry
import java.io.IOException
import java.net.InetAddress
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@Suppress("DEPRECATION")
class AdbDiscoveryTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val calls = LinkedBlockingQueue<Pair<NsdServiceInfo, NsdManager.ResolveListener>>()
    private val ports = LinkedBlockingQueue<Int>()
    private val errors = LinkedBlockingQueue<WadbDiscoveryException>()
    private val terminal = LinkedBlockingQueue<IOException>()
    private val discovery = AdbDiscovery(instrumentation.targetContext, "_adb-tls-connect._tcp",
        { port -> port?.let(ports::add) }, terminal::add, errors::add,
        resolve = { info, listener -> calls.add(info to listener) })

    private fun found(name: String) = NsdServiceInfo().apply {
        serviceName = name
        port = 12345
        host = InetAddress.getLoopbackAddress()
        discovery.onServiceFound(this)
    }

    private fun next(name: String): Pair<NsdServiceInfo, NsdManager.ResolveListener> =
        checkNotNull(calls.poll(3, TimeUnit.SECONDS)) { "Expected a lookup of $name" }.also {
            assertEquals(name, it.first.serviceName)
        }

    @Test fun otherServicesProceedWhileOneWaitsForRetry() {
        try {
            found("first")
            found("second")
            next("first").let { (s, l) -> l.onResolveFailed(s, NsdManager.FAILURE_ALREADY_ACTIVE) }
            next("second").let { (s, l) -> l.onServiceResolved(s) }
            next("first").let { (s, l) -> l.onServiceResolved(s) }
            repeat(2) { assertEquals(12345, ports.poll(2, TimeUnit.SECONDS)) }
            assertTrue(errors.isEmpty())
            assertTrue(terminal.isEmpty())
        } finally { instrumentation.runOnMainSync(discovery::close) }
    }

    @Test fun permissionFailureEndsWatchWithoutRetrying() {
        try {
            found("denied")
            next("denied").let { (s, l) -> l.onResolveFailed(s, NsdManager.FAILURE_PERMISSION_DENIED) }
            val error = checkNotNull(terminal.poll(2, TimeUnit.SECONDS)) as WadbDiscoveryException
            assertTrue(error.cause is SecurityException)
            assertTrue(!error.isTransient)
            found("later")
            assertNull(calls.poll(500, TimeUnit.MILLISECONDS))
            assertTrue(errors.isEmpty())
        } finally { instrumentation.runOnMainSync(discovery::close) }
    }

    @Test fun reportsExhaustionOnceAndContinuesDiscovery() {
        try {
            found("busy")
            repeat(3) {
                next("busy").let { (s, l) -> l.onResolveFailed(s, NsdManager.FAILURE_INTERNAL_ERROR) }
            }
            val failure = checkNotNull(errors.poll(2, TimeUnit.SECONDS))
            assertTrue(failure.isTransient)
            assertEquals(NsdManager.FAILURE_INTERNAL_ERROR, failure.errorCode)
            found("new")
            next("new").let { (s, l) -> l.onServiceResolved(s) }
            assertEquals(12345, ports.poll(2, TimeUnit.SECONDS))
            assertNull(calls.poll(500, TimeUnit.MILLISECONDS))
        } finally { instrumentation.runOnMainSync(discovery::close) }
    }

    @Test fun lossAndCloseCancelQueuedRetries() {
        try {
            val lost = found("lost")
            next("lost").let { (s, l) -> l.onResolveFailed(s, NsdManager.FAILURE_MAX_LIMIT) }
            discovery.onServiceLost(lost)
            found("closing")
            next("closing").let { (s, l) -> l.onResolveFailed(s, NsdManager.FAILURE_ALREADY_ACTIVE) }
            instrumentation.runOnMainSync(discovery::close)
            assertNull(calls.poll(500, TimeUnit.MILLISECONDS))
            assertTrue(errors.isEmpty())
        } finally { instrumentation.runOnMainSync(discovery::close) }
    }
}
