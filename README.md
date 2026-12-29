# ELVANO STATION — Android Billing Workspace

Repository ini berisi dua aplikasi Android native:

- admin-hp/: aplikasi Android phone untuk kasir/admin.
- tv-client/: aplikasi Android TV untuk pairing, host WebSocket, HUD timer, standby, dan layar waktu habis.

## Arsitektur terverifikasi

### Admin HP
- UI utama, alur kasir, state unit, perhitungan tarif, sesi, dan transaksi lokal berada di MainActivity.kt beserta helper terkait.
- Koneksi langsung ke TV memakai NSD/mDNS dan WebSocket melalui TvDirectConnectionManager.
- Supabase saat ini digunakan untuk cloud backup/authentication melalui SupabaseCloudBackup, bukan backend billing realtime bersama.

### TV Client
- Pairing/configuration berada di MainActivity; UI standby/HUD dibangun melalui TvUiComponents.
- BillingOverlayService mengelola HUD overlay, host WebSocket, lifecycle tampilan, dan pemulihan sesi.
- Sesi TV dipersistenkan menggunakan Room melalui SessionRepository dan ElvanoSessionDatabase.
- BootReceiver, Device Admin, kiosk, overlay permission, serta HDMI controller adalah bagian operasional penting dan tidak boleh dihapus oleh redesign.

## Batas integrasi

- Jangan mengganti WebSocket/NSD atau skema Room demi perubahan tampilan.
- TV tidak boleh mengarang nominal tagihan. Admin tetap menjadi asal perintah dan data billing yang dikirim melalui protokol saat ini.
- Supabase backup harus tetap terpisah dari jalur billing LAN.
- Hindari mengubah format pesan antar-aplikasi tanpa pengujian kedua sisi.

## Build

Build setiap modul dari direktori masing-masing dengan gradle assembleDebug. APK debug berada di app/build/outputs/apk/debug/ pada modul terkait.

GitHub Actions memiliki build terpisah untuk Admin HP dan TV Client. Gunakan artifact dari run yang sukses untuk instalasi uji perangkat.

## Design system

Token resmi ada di kedua file ElvanoTheme.kt dan docs/elvano-ui-guideline.md. Layout Admin dan TV tetap berbeda: Admin berorientasi portrait dan operasi kasir; TV berorientasi landscape dan keterbacaan jarak jauh.
