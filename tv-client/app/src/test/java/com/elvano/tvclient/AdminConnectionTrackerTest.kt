package com.elvano.tvclient

import org.junit.Assert.assertEquals
import org.junit.Test

class AdminConnectionTrackerTest {
    @Test fun unauthenticatedSocketIsReconnectingNotConnected() {
        val tracker = AdminConnectionTracker()
        val socket = Any()

        assertEquals(AdminConnectionTracker.State.RECONNECTING, tracker.onOpened(socket))
        assertEquals(AdminConnectionTracker.State.CONNECTED, tracker.onAuthenticated(socket))
        assertEquals(AdminConnectionTracker.State.OFFLINE, tracker.onClosed(socket))
    }

    @Test fun authenticatedSocketClosingWhileAnotherUnauthenticatedSocketRemainsIsReconnecting() {
        val tracker = AdminConnectionTracker()
        val authenticated = Any()
        val pending = Any()

        tracker.onOpened(authenticated)
        tracker.onAuthenticated(authenticated)
        tracker.onOpened(pending)

        assertEquals(AdminConnectionTracker.State.RECONNECTING, tracker.onClosed(authenticated))
        assertEquals(AdminConnectionTracker.State.OFFLINE, tracker.onClosed(pending))
    }

    @Test fun oneAuthenticatedSocketKeepsConnectionOnlineWhenAnotherCloses() {
        val tracker = AdminConnectionTracker()
        val first = Any()
        val second = Any()

        tracker.onOpened(first)
        tracker.onAuthenticated(first)
        tracker.onOpened(second)
        tracker.onAuthenticated(second)

        assertEquals(AdminConnectionTracker.State.CONNECTED, tracker.onClosed(first))
        assertEquals(AdminConnectionTracker.State.OFFLINE, tracker.onClosed(second))
    }

    @Test fun resetClearsEverySocketAfterHostRestart() {
        val tracker = AdminConnectionTracker()
        val socket = Any()
        tracker.onOpened(socket)
        tracker.onAuthenticated(socket)

        assertEquals(AdminConnectionTracker.State.OFFLINE, tracker.reset())
        assertEquals(AdminConnectionTracker.State.OFFLINE, tracker.state())
    }
}
