package com.trinadhthatakula.wadb.demo

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.WindowInsets
import android.widget.Button
import android.widget.EditText
import android.widget.TextView

class PairingActivity : Activity() {
    private lateinit var terminal: DemoTerminal
    private val statusListener: (PairingStatus) -> Unit = { status ->
        findViewById<TextView>(R.id.pairing_status).setText(status.message)
        findViewById<Button>(R.id.pair).isEnabled = status.port != null && !status.working
        findViewById<Button>(R.id.start_pairing).isEnabled = !status.working
        if (status.message == R.string.success && canDiscover()) terminal.connectIfPaired(false)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_pairing)
        terminal = DemoTerminal(this)
        findViewById<Button>(R.id.connect_shell).setOnClickListener {
            if (canDiscover()) terminal.connectIfPaired(true)
            else {
                requestPermissions(arrayOf(Manifest.permission.ACCESS_LOCAL_NETWORK), SHELL_PERMISSION_REQUEST)
            }
        }
        val screen = findViewById<android.view.View>(R.id.pairing_screen)
        val margin = screen.paddingLeft
        screen.setOnApplyWindowInsetsListener { view, insets ->
            val safe = insets.getInsets(
                WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime(),
            )
            view.setPadding(margin + safe.left, margin + safe.top, margin + safe.right, margin + safe.bottom)
            insets
        }
        findViewById<Button>(R.id.start_pairing).setOnClickListener {
            val permissions = buildList {
                if (Build.VERSION.SDK_INT >= 37) add(Manifest.permission.ACCESS_LOCAL_NETWORK)
                if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
            }.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
            if (permissions.isEmpty()) startPairing()
            else requestPermissions(permissions.toTypedArray(), PERMISSIONS_REQUEST)
        }
        findViewById<Button>(R.id.pair).setOnClickListener {
            val port = DemoPairing.status.port ?: return@setOnClickListener
            val field = findViewById<EditText>(R.id.pairing_code)
            startService(PairingService.intent(this, PairingService.SUBMIT)
                .putExtra(PairingService.PORT, port).putExtra(PairingService.CODE, field.text.toString()))
            field.text.clear()
        }
    }

    override fun onStart() {
        super.onStart()
        DemoPairing.observe(statusListener)
        if (canDiscover()) terminal.connectIfPaired(false)
    }

    override fun onStop() {
        DemoPairing.removeObserver(statusListener)
        terminal.reset()
        super.onStop()
    }

    private fun canDiscover() = Build.VERSION.SDK_INT < 37 ||
        checkSelfPermission(Manifest.permission.ACCESS_LOCAL_NETWORK) == PackageManager.PERMISSION_GRANTED

    private fun startPairing() {
        terminal.reset()
        startForegroundService(PairingService.intent(this, PairingService.START))
        try {
            startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: ActivityNotFoundException) {
            startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray,
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == SHELL_PERMISSION_REQUEST) {
            if (canDiscover()) terminal.connectIfPaired(true)
            else terminal.reset(getString(R.string.local_permission))
            return
        }
        if (requestCode != PERMISSIONS_REQUEST || grantResults.isEmpty()) return
        if (Build.VERSION.SDK_INT >= 37 &&
            checkSelfPermission(Manifest.permission.ACCESS_LOCAL_NETWORK) != PackageManager.PERMISSION_GRANTED
        ) {
            DemoPairing.update(R.string.local_permission)
        } else {
            startPairing()
        }
    }

    private companion object {
        const val PERMISSIONS_REQUEST = 100
        const val SHELL_PERMISSION_REQUEST = 101
    }
}
