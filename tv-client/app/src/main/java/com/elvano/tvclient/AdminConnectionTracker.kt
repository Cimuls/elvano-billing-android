package com.elvano.tvclient

/**
 * Tracks Admin socket authentication independently from raw WebSocket availability.
 * A connected TV is reported only while at least one open socket has authenticated.
 */
internal class AdminConnectionTracker {
    enum class State { OFFLINE, RECONNECTING, CONNECTED }

    private val openSockets = mutableSetOf<Any>()
    private val authenticatedSockets = mutableSetOf<Any>()

    @Synchronized
    fun onOpened(socket: Any): State {
        openSockets.add(socket)
        return stateLocked()
    }

    @Synchronized
    fun onAuthenticated(socket: Any): State {
        openSockets.add(socket)
        authenticatedSockets.add(socket)
        return stateLocked()
    }

    @Synchronized
    fun onClosed(socket: Any): State {
        openSockets.remove(socket)
        authenticatedSockets.remove(socket)
        return stateLocked()
    }

    @Synchronized
    fun reset(): State {
        openSockets.clear()
        authenticatedSockets.clear()
        return State.OFFLINE
    }

    @Synchronized
    fun state(): State = stateLocked()

    private fun stateLocked(): State = when {
        authenticatedSockets.any { it in openSockets } -> State.CONNECTED
        openSockets.isNotEmpty() -> State.RECONNECTING
        else -> State.OFFLINE
    }
}
