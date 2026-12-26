# Integrasi Elvano UI Kit

Design tokens dan komponen native dipasang terpisah pada dua aplikasi:
- `admin-hp`: `com.elvano.admin.ui`
- `tv-client`: `com.elvano.tvclient.ui`

Sumber warna ada di `res/values/elvano_colors.xml`; token Kotlin ada di `ElvanoTheme.kt`. Keduanya wajib disinkronkan 1:1 sesuai `docs/elvano-ui-guideline.md`.

Komponen umum:
- `ElvanoUiComponents.cardBackground`
- `ElvanoUiComponents.createStatusBadge`
- `ElvanoUiComponents.createUnitCard`
- `ElvanoUiComponents.attachFocusState` untuk sinyal fokus TV (ring, scale, elevation).

Resource dimensi, strings, tema, ripple HP, dan selector fokus TV berada di `res/values` serta `res/drawable` masing-masing modul.

Status visual:
- BERJALAN: border Electric Blue, badge Lime dengan teks Obsidian.
- PERINGATAN: border dan badge Fox Orange dengan teks Obsidian.
- HABIS: surface `#231217`, badge Danger dengan teks putih.
- KOSONG: surface Card dan border Subtle.
- OFFLINE: indikator Danger/Orange dan aksi Hubungkan.

Komponen hanya mengatur presentasi. Logika billing, timer, transaksi, WebSocket, Room, service, kiosk, dan pemulihan sesi tetap berada di modul masing-masing. Jangan mengubah protokol LAN tanpa perubahan dan pengujian kedua aplikasi secara bersamaan.
