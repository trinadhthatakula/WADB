package com.trinadhthatakula.wadb.demo

internal data class PairingStatus(val message: Int, val port: Int? = null, val working: Boolean = false)

/** Mirrors the service's latest status while the activity is in Settings or split screen. */
internal object DemoPairing {
    private val listeners = mutableSetOf<(PairingStatus) -> Unit>()
    var status = PairingStatus(R.string.ready)
        private set

    fun observe(listener: (PairingStatus) -> Unit) {
        listeners.add(listener)
        listener(status)
    }

    fun removeObserver(listener: (PairingStatus) -> Unit) {
        listeners.remove(listener)
    }

    fun update(message: Int, port: Int? = null, working: Boolean = false) {
        status = PairingStatus(message, port, working)
        listeners.toList().forEach { it(status) }
    }
}
