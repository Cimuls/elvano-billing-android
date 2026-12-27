package com.elvano.admin

/** Keeps unit action-sheet choices in one testable place. */
object AdminUnitOptionsPolicy {
    fun choices(isOnline: Boolean, hasSavedIp: Boolean): List<String> {
        if (!isOnline) {
            return buildList {
                add("Buka TV Client")
                add("Scan QR Pairing")
                add("Input IP Manual")
                if (hasSavedIp) add("Coba Sambungkan Ulang")
            }
        }
        return listOf(
            "Buka TV Client",
            "Kirim Pesan ke TV",
            "Sinkronkan Pengaturan / Refresh Koneksi",
            "Pairing Ulang • Scan QR",
            "Atur IP Manual",
            "Putuskan Koneksi"
        )
    }
}
