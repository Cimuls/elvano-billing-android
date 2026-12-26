package com.elvano.admin.branding

/** Stable keys for every user-replaceable visual asset in Elvano Station. */
enum class ImageSlot(val title: String, val description: String, val background: Boolean = false) {
    BRAND_LOGO("Logo utama", "Logo untuk header dan identitas aplikasi"),
    WORDMARK_HORIZONTAL("Wordmark horizontal", "Logo horizontal ELVANO STATION"),
    WORDMARK_STACKED("Wordmark stacked", "Logo vertikal ELVANO STATION"),
    SPLASH_LOGO("Logo splash", "Identitas saat aplikasi dibuka"),
    LOGIN_MASCOT("Maskot login", "Pose maskot untuk layar PIN kasir"),
    DASHBOARD_MASCOT("Maskot dashboard", "Pose maskot untuk dashboard admin"),
    STANDBY_MASCOT("Maskot standby TV", "Pose maskot saat unit belum digunakan"),
    EXPIRED_MASCOT("Maskot waktu habis", "Pose maskot saat sesi berakhir"),
    STANDBY_BACKGROUND("Background standby", "Wallpaper layar standby TV", true),
    EXPIRED_BACKGROUND("Background waktu habis", "Wallpaper layar waktu habis", true),
    PROMO_BANNER("Banner promo", "Banner promo dan event"),
    DEFAULT_AVATAR("Avatar default", "Avatar kasir atau pelanggan"),
    RECEIPT_LOGO("Logo struk", "Logo pada nota transaksi"),
    OPENING_IMAGE("Gambar pesan pembuka", "Gambar untuk pesan pembuka"),
    CLOSING_IMAGE("Gambar pesan penutup", "Gambar untuk pesan penutup")
}

enum class AssetScaleMode { FIT, CROP }

data class BrandAssetMetadata(
    val slot: ImageSlot,
    val fileName: String,
    val scaleMode: AssetScaleMode = AssetScaleMode.FIT,
    val opacityPercent: Int = 100
)
