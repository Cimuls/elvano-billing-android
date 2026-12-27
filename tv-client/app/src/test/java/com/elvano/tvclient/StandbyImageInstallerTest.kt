package com.elvano.tvclient

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StandbyImageInstallerTest {
    @Test fun onlyPrivateIpv4LanHostsAreAllowed() {
        assertTrue(StandbyImageInstaller.isPrivateLanHost("192.168.1.20"))
        assertTrue(StandbyImageInstaller.isPrivateLanHost("10.0.0.5"))
        assertTrue(StandbyImageInstaller.isPrivateLanHost("172.20.10.4"))
        assertFalse(StandbyImageInstaller.isPrivateLanHost("172.32.0.1"))
        assertFalse(StandbyImageInstaller.isPrivateLanHost("8.8.8.8"))
        assertFalse(StandbyImageInstaller.isPrivateLanHost("localhost"))
        assertFalse(StandbyImageInstaller.isPrivateLanHost("192.168.1.999"))
    }

    @Test fun invalidMetadataIsRejectedBeforeAnyNetworkOrStorageAccess() {
        assertEquals("INVALID_METADATA",
            StandbyImageInstaller.validateRequest("http://192.168.1.10:9000/image", 0L, 1L))
        assertEquals("INVALID_METADATA",
            StandbyImageInstaller.validateRequest("http://192.168.1.10:9000/image", 100L, 0L))
    }

    @Test fun resetUrlCannotEscapePrivateLan() {
        assertEquals("URL_NOT_LAN",
            StandbyImageInstaller.validateRequest("http://example.com/image", 10L, 1L))
        assertEquals("INVALID_URL",
            StandbyImageInstaller.validateRequest("not-a-url", 10L, 1L))
    }
}
