package com.trinadhthatakula.wadb

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.os.Handler
import android.os.Looper
import java.io.Closeable
import java.io.IOException
import java.net.NetworkInterface
import java.net.SocketException

/** A short-lived discovery session. Callbacks and close run on the main thread. */
@Suppress("DEPRECATION") // One-shot resolveService also supports Android 12.
internal class AdbDiscovery(
    context: Context,
    private val serviceType: String,
    private val onPortChanged: (Int?) -> Unit,
    private val onError: (IOException) -> Unit,
) : NsdManager.DiscoveryListener, Closeable {
    private val nsd = context.getSystemService(NsdManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val found = mutableMapOf<String, NsdServiceInfo>()
    private val pending = ArrayDeque<NsdServiceInfo>()
    private var resolving = false
    private var active: NsdServiceInfo? = null
    private var registered = false
    private var closed = false

    fun start() {
        check(Looper.myLooper() == Looper.getMainLooper())
        nsd.discoverServices(serviceType, NsdManager.PROTOCOL_DNS_SD, this)
        registered = true
    }

    override fun onServiceFound(info: NsdServiceInfo) {
        main.post {
            if (!closed && found.putIfAbsent(info.serviceName, info) == null) {
                pending.addLast(info)
                resolveNext()
            }
        }
    }

    override fun onServiceLost(info: NsdServiceInfo) {
        main.post {
            if (closed) return@post
            val lost = found.remove(info.serviceName)
            if (lost != null && active === lost) {
                active = null
                onPortChanged(null)
            }
        }
    }

    private fun resolveNext() {
        if (resolving || closed) return
        while (pending.isNotEmpty()) {
            val entry = pending.removeFirst()
            if (found[entry.serviceName] !== entry) continue
            resolving = true
            try {
                nsd.resolveService(entry, object : NsdManager.ResolveListener {
                    override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) {
                        main.post { resolved(entry, null) }
                    }
                    override fun onServiceResolved(info: NsdServiceInfo) {
                        main.post { resolved(entry, info) }
                    }
                })
                return
            } catch (error: SecurityException) {
                fail(IOException("Local network discovery permission is required.", error))
                return
            }
        }
    }

    private fun resolved(entry: NsdServiceInfo, info: NsdServiceInfo?) {
        resolving = false
        if (closed) return
        if (found[entry.serviceName] === entry && info != null && info.port in 1..65535) {
            val addresses = if (Build.VERSION.SDK_INT >= 34) info.hostAddresses else listOfNotNull(info.host)
            val local = addresses.any { address ->
                address.isLoopbackAddress || try {
                    NetworkInterface.getByInetAddress(address) != null
                } catch (_: SocketException) {
                    false
                }
            }
            if (local) {
                active = entry
                onPortChanged(info.port)
            }
        }
        resolveNext()
    }

    override fun onDiscoveryStarted(serviceType: String) = Unit
    override fun onDiscoveryStopped(serviceType: String) = Unit
    override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
    override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
        main.post { fail(IOException("Wireless debugging discovery failed (NSD error $errorCode).")) }
    }

    private fun fail(error: IOException) {
        if (!closed) {
            close()
            onError(error)
        }
    }

    override fun close() {
        check(Looper.myLooper() == Looper.getMainLooper())
        if (closed) return
        closed = true
        if (registered) {
            try {
                nsd.stopServiceDiscovery(this)
            } catch (_: IllegalArgumentException) {
                // NSD may already have removed a listener after a failed start.
            }
        }
        pending.clear()
        found.clear()
    }
}
