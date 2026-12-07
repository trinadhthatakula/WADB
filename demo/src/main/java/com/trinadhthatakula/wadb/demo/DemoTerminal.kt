package com.trinadhthatakula.wadb.demo

import android.app.Activity
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.ScrollView
import android.widget.TextView
import com.trinadhthatakula.wadb.Wadb
import com.trinadhthatakula.wadb.WadbTerminal
import java.util.concurrent.Semaphore
import java.io.Closeable
import kotlin.concurrent.thread

internal class DemoTerminal(private val activity: Activity) {
    private val main = Handler(Looper.getMainLooper())
    private val panel = activity.findViewById<View>(R.id.terminal)
    private val setup = activity.findViewById<View>(R.id.pairing_controls)
    private val status = activity.findViewById<TextView>(R.id.connection_status)
    private val connect = activity.findViewById<Button>(R.id.connect_shell)
    private val run = activity.findViewById<Button>(R.id.run_command)
    private val input = activity.findViewById<EditText>(R.id.command)
    private val output = activity.findViewById<TextView>(R.id.transcript)
    private val scroll = activity.findViewById<ScrollView>(R.id.transcript_scroll)
    private var generation = 0
    private var looking = false
    private val preferences = activity.getSharedPreferences("wireless_debugging", Activity.MODE_PRIVATE)
    private var discovery: Closeable? = null
    private var session: WadbTerminal? = null
    private val interrupt = activity.findViewById<Button>(R.id.interrupt_command)
    private val transcript = TerminalTranscript()
    private val expired = Runnable { reset(activity.getString(R.string.connection_missing)) }

    init {
        run.setOnClickListener { execute() }
        interrupt.setOnClickListener { send { it.interrupt() } }
        input.setOnEditorActionListener { _, action, _ ->
            if (action == EditorInfo.IME_ACTION_GO) { execute(); true } else false
        }
    }

    fun connectIfPaired(explicit: Boolean) {
        if (looking || session != null) return
        looking = true
        val attempt = ++generation
        connect.isEnabled = false
        thread(name = "WADB check identity") {
            val exists = runCatching { Wadb.hasIdentity("demo") }
            main.post {
                if (generation != attempt) return@post
                exists.onFailure { fail(it) }.onSuccess { paired ->
                    if (paired) {
                        val cached = preferences.getInt("last_verified_port", 0)
                        if (cached in 1..65535) open(cached, attempt, cached = true) else discover(attempt)
                    } else {
                        reset(if (explicit) activity.getString(R.string.shell_needs_pairing) else "")
                    }
                }
            }
        }
    }

    private fun discover(attempt: Int) {
        showStatus(activity.getString(R.string.looking_for_connection))
        main.postDelayed(expired, 12_000)
        try {
            discovery = Wadb.discoverConnectionPort(activity, { found ->
                if (generation == attempt && found != null) {
                    discovery?.close()
                    discovery = null
                    open(found, attempt)
                }
            }, { if (generation == attempt) fail(it) })
        } catch (error: Exception) {
            fail(error)
        }
    }

    private fun open(found: Int, attempt: Int, cached: Boolean = false) {
        main.removeCallbacks(expired)
        showStatus(activity.getString(R.string.authenticating))
        thread(name = "WADB connect") {
            val result = runCatching {
                val connection = Wadb.connect(found, "demo", timeoutMillis = if (cached) 2500 else 10_000)
                try { connection.openTerminal() } catch (error: Exception) {
                    connection.close()
                    throw error
                }
            }
            main.post {
                if (attempt != generation) {
                    result.getOrNull()?.let(::closeSession)
                    return@post
                }
                result.onFailure {
                    if (cached) {
                        preferences.edit().remove("last_verified_port").apply()
                        discover(attempt)
                    } else fail(it)
                }.onSuccess {
                    preferences.edit().putInt("last_verified_port", found).apply()
                    session = it
                    looking = false
                    showStatus(activity.getString(R.string.shell_connected))
                    setup.visibility = View.GONE
                    connect.visibility = View.GONE
                    panel.visibility = View.VISIBLE
                    input.isEnabled = true
                    run.isEnabled = true
                    interrupt.isEnabled = true
                    readOutput(it)
                }
            }
        }
    }

    private fun execute() {
        val command = input.text.toString()
        if (!run.isEnabled) return
        input.text.clear()
        send { it.sendLine(command) }
    }

    private fun send(action: (WadbTerminal) -> Unit) {
        val live = session ?: return
        run.isEnabled = false
        interrupt.isEnabled = false
        thread(name = "WADB terminal input") {
            val result = runCatching { action(live) }
            main.post {
                if (session !== live) return@post
                run.isEnabled = true
                interrupt.isEnabled = true
                result.onFailure {
                    if (it is IllegalArgumentException) showStatus(it.message.orEmpty()) else fail(it)
                }
            }
        }
    }

    private fun readOutput(live: WadbTerminal) {
        thread(name = "WADB terminal output") {
            val uiReady = Semaphore(1)
            val result = runCatching {
                live.output.reader(Charsets.UTF_8).use { reader ->
                    val buffer = CharArray(4096)
                    while (true) {
                        val n = reader.read(buffer)
                        if (n < 0) break
                        val text = String(buffer, 0, n)
                        uiReady.acquire()
                        main.post {
                            try {
                                if (session === live) append(text)
                            } finally {
                                uiReady.release()
                            }
                        }
                    }
                }
            }
            main.post {
                if (session !== live) return@post
                result.onSuccess { reset(activity.getString(R.string.shell_exited)) }.onFailure(::fail)
            }
        }
    }

    private fun append(text: String) {
        output.text = transcript.append(text)
        scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
    }

    private fun fail(error: Throwable) {
        android.util.Log.w("WadbDemo", "Shell transport error", error)
        reset(activity.getString(R.string.shell_error, error.localizedMessage ?: error.javaClass.simpleName))
    }

    private fun showStatus(message: String) {
        status.text = message
        status.visibility = if (message.isEmpty()) View.GONE else View.VISIBLE
    }

    fun reset(message: String = "") {
        ++generation
        main.removeCallbacks(expired)
        discovery?.close()
        discovery = null
        session?.let(::closeSession)
        session = null
        looking = false
        connect.isEnabled = true
        connect.visibility = View.VISIBLE
        val keepTranscript = message.isNotEmpty() && output.text.isNotEmpty()
        panel.visibility = if (keepTranscript) View.VISIBLE else View.GONE
        run.isEnabled = false
        input.isEnabled = false
        interrupt.isEnabled = false
        setup.visibility = if (keepTranscript) View.GONE else View.VISIBLE
        showStatus(message)
    }

    private fun closeSession(session: WadbTerminal) {
        thread(name = "WADB disconnect") { runCatching { session.close() } }
    }
}
