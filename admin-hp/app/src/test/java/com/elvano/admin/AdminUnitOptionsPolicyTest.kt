package com.elvano.admin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdminUnitOptionsPolicyTest {
    @Test fun onlineUnitOffersOpenTvClientButNotDuplicateConfigurationAction() {
        val choices = AdminUnitOptionsPolicy.choices(isOnline = true, hasSavedIp = true)
        assertTrue("Buka TV Client" in choices)
        assertFalse("Buka Konfigurasi TV" in choices)
        assertFalse(choices.any { it.equals("Buka Konfigurasi TV", ignoreCase = true) })
        assertTrue("Kirim Pesan ke TV" in choices)
    }

    @Test fun offlineUnitKeepsOpenTvClientAndConnectionRecoveryActions() {
        val choices = AdminUnitOptionsPolicy.choices(isOnline = false, hasSavedIp = true)
        assertEquals("Buka TV Client", choices.first())
        assertTrue("Coba Sambungkan Ulang" in choices)
        assertFalse("Buka Konfigurasi TV" in choices)
    }
}
