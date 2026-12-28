# Repository Audit — Elvano Station UI/UX Redesign

## 1. Struktur dan teknologi

| Area | Temuan |
|---|---|
| Admin HP | Kotlin + Android Views; Activity utama native; modul Gradle mandiri |
| TV Client | Kotlin + Android Views; Android TV/Leanback support; modul Gradle mandiri |
| Build | Android Gradle Plugin 8.5.2, Kotlin 1.9.24, Java 17 |
| Admin ↔ TV | NSD/mDNS + WebSocket; manager admin dan host TV |
| TV persistence | Room database + SessionRepository |
| Cloud | Supabase Auth + private Storage untuk cloud backup admin; bukan billing realtime |
| Device lifecycle TV | Foreground service, BootReceiver, Device Admin, kiosk dan overlay |

## 2. Peta layar yang ditemukan

### Admin HP
- Dashboard/unit monitoring: MainActivity.buildUnitTab() dan buildUnitCard().
- Riwayat: buildHistoryTab(), pencarian/pagination, dan detail transaksi.
- Pengaturan: buildSettingsTab(), tarif, PIN, cloud backup, HUD TV, branding, pairing.
- Billing: start, pause/resume, add/reduce time, stop/finish, payment/history.
- Bottom navigation native; history dapat dibuka melalui swipe dari unit.

### TV Client
- Pairing/configuration: MainActivity.
- Standby, lock/finished, dan HUD: TvUiComponents.
- Overlay orchestration, warning, connection lifecycle, WebSocket, session restore: BillingOverlayService.
- Session persistence dan validation: SessionRepository, Room DAO/entity/database.

## 3. Batasan wajib

1. Jangan memindahkan perhitungan billing dari Admin ke TV.
2. Jangan membuat timer UI kedua; tampilan mengikuti state sesi yang sudah berjalan.
3. Jangan mengubah payload WebSocket, pairing, retry, reconnect, dan command acknowledgement dalam pekerjaan visual.
4. Jangan menghapus Room persistence, restore guard/tombstone, BootReceiver, foreground service, kiosk, atau HDMI settings.
5. Jangan menyamakan layar TV dengan layout HP; TV tetap broadcast/HUD landscape.
6. Jangan menyebut Supabase sebagai backend billing realtime: implementasi yang ditemukan adalah cloud backup.

## 4. Risiko visual

- Sebagian warna lama masih di-hardcode di Activity dan TV HUD; perubahan token tidak otomatis mengubah semua literal warna.
- Admin MainActivity besar dan menggabungkan rendering serta business logic. Perubahan struktur besar berisiko memengaruhi alur kasir.
- TV HUD memakai overlay WindowManager dan harus diuji untuk overscan, resolusi, serta lifecycle panjang.
- Ketersediaan koneksi harus dibedakan dari status sesi lokal yang tersimpan.

## 5. Tahapan

- Phase 1 — Audit arsitektur dan batas integrasi: selesai untuk source yang diperiksa.
- Phase 2 — Design tokens: token bersama diperbarui dan guideline diselaraskan.
- Phase 3 — Admin: perbaiki hierarki dashboard/unit/riwayat/settings tanpa mengganti callback billing.
- Phase 4 — TV: selaraskan standby/active/warning/finished/offline dengan token, jaga timer dan service.
- Phase 5 — Integration: verifikasi pairing, realtime LAN, billing, pause/resume, expiry, reconnect.
- Phase 6 — QA: build kedua APK dan uji perangkat nyata; CI build saja bukan bukti runtime.

## 6. Status

Audit ini adalah pemetaan source, bukan klaim bahwa seluruh kriteria UX atau runtime telah lulus. Screenshot, perangkat Android, dan skenario offline/reconnect tetap diperlukan untuk menutup QA.
