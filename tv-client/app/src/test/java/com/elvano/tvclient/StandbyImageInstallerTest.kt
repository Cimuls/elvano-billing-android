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
        val result = StandbyImageInstaller.install(
            context = null as android.content.Context,
            urlText = "http://192.168.1.10:9000/image",
            expectedSize = 0L,
            expectedSha256 = "deadbeef",
            version = 1L
        )
        assertFalse(result.success)
        assertEquals("INVALID_METADATA", result.code)
    }

    @Test fun resetUrlCannotEscapePrivateLan() {
        val result = StandbyImageInstaller.install(
            context = null as android.content.Context,
            urlText = "http://example.com/image",
            expectedSize = 10L,
            expectedSha256 = "00",
            version = 1L
        )
        assertFalse(result.success)
        assertEquals("URL_NOT_LAN", result.code)
    }
}
