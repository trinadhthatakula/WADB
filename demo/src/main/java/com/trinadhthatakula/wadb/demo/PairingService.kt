package com.trinadhthatakula.wadb.demo

import android.app.RemoteInput
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import com.trinadhthatakula.wadb.Wadb
import java.io.Closeable
import java.net.SocketTimeoutException
import java.util.concurrent.Executors

class PairingService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val notifications by lazy { PairingNotification(this) }
    private var discovery: Closeable? = null
    private var port: Int? = null
    private var working = false
    private var ended = false
    private val deadline = Runnable { finish(R.string.search_expired) }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            START -> if (discovery == null && !ended) startDiscovery()
            SUBMIT -> {
                val code = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(CODE)?.toString()
                    ?: intent.getStringExtra(CODE).orEmpty()
                if (discovery == null) finish(R.string.search_expired)
                else if (!ended && !working && intent.getIntExtra(PORT, -1) == port) submit(code.trim())
            }
            else -> finish(R.string.ready)
        }
        return START_NOT_STICKY
    }

    private fun startDiscovery() {
        startForeground(PairingNotification.STATUS_ID, notifications.status(R.string.searching, true))
        DemoPairing.update(R.string.searching)
        main.postDelayed(deadline, 120_000)
        try {
            discovery = Wadb.discoverPairingPort(this, ::portChanged) { finish(R.string.discovery_failed) }
        } catch (_: SecurityException) {
            finish(R.string.local_permission)
        }
    }

    private fun portChanged(next: Int?) {
        if (ended || next == port) return
        port = next
        if (working) return
        if (next == null) {
            notifications.clearPrompt()
            DemoPairing.update(R.string.searching)
        } else {
            DemoPairing.update(R.string.enter_code, next)
            notifications.showPrompt(next)
        }
    }

    private fun submit(code: String) {
        val endpoint = port ?: return
        if (code.length != 6 || code.any { it !in '0'..'9' }) {
            DemoPairing.update(R.string.invalid_input, endpoint)
            notifications.showPrompt(endpoint, R.string.invalid_input)
            return
        }
        working = true
        notifications.clearPrompt()
        DemoPairing.update(R.string.pairing, working = true)
        worker.execute {
            val message = try {
                Wadb.pair(endpoint, code, "demo", "WADB-Demo", timeoutMillis = 6_500)
                Log.i("WadbDemo", "WADB pairing succeeded")
                R.string.success
            } catch (error: SocketTimeoutException) {
                Log.w("WadbDemo", "WADB pairing timed out", error)
                R.string.timed_out
            } catch (error: Exception) {
                Log.w("WadbDemo", "WADB pairing failed", error)
                R.string.pairing_failed
            }
            main.post {
                if (!ended) {
                    working = false
                    if (message == R.string.success) finish(message)
                    else {
                        DemoPairing.update(message, port)
                        startForeground(PairingNotification.STATUS_ID, notifications.status(message, true))
                        port?.let { notifications.showPrompt(it, message) }
                    }
                }
            }
        }
    }

    private fun finish(message: Int) {
        if (ended) return
        ended = true
        main.removeCallbacks(deadline)
        discovery?.close()
        discovery = null
        notifications.clearPrompt()
        stopForeground(STOP_FOREGROUND_REMOVE)
        DemoPairing.update(message)
        if (message != R.string.ready) notifications.showResult(message)
        stopSelf()
    }

    override fun onDestroy() {
        if (!ended) {
            ended = true
            discovery?.close()
            notifications.clearPrompt()
            DemoPairing.update(R.string.ready)
        }
        main.removeCallbacksAndMessages(null)
        worker.shutdown()
        super.onDestroy()
    }

    companion object {
        internal const val START = "start"
        internal const val STOP = "stop"
        internal const val SUBMIT = "submit"
        internal const val CODE = "pairing_code"
        internal const val PORT = "pairing_port"
        internal fun intent(context: Context, action: String): Intent =
            Intent(context, PairingService::class.java).setAction(action)
    }
}
