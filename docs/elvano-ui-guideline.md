# Elvano Station UI Guideline

Dokumen ini adalah sumber resmi token visual untuk aplikasi Admin HP dan TV Client. Implementasi native berada pada `com.elvano.admin.ui` dan `com.elvano.tvclient.ui`.

## Design tokens

| Token | Nilai |
|---|---|
| bg_obsidian | `#080B12` |
| surface_card | `#151B27` |
| surface_elevated | `#1E2638` |
| border_subtle | `#2B354A` |
| text_primary | `#F1F5F9` |
| text_secondary | `#94A3B8` |
| brand_electric_blue | `#0866FF` |
| brand_blue_text | `#4D94FF` |
| accent_lime | `#B7FF00` |
| accent_fox_orange | `#FF7518` |
| status_danger | `#DC2626` |
| status_danger_light | `#EF4444` |
| status_danger_surface | `#231217` |

Kontras wajib:
- Teks pada Electric Blue: putih `#FFFFFF`.
- Teks pada Lime dan Fox Orange: obsidian `#080B12`.
- Teks pada Danger: putih `#FFFFFF`.
- Teks biru kecil di permukaan gelap: `#4D94FF`, bukan Electric Blue.

## Tipografi

- UI utama: sans-serif sistem modern; font Inter/Plus Jakarta Sans dapat ditambahkan sebagai aset lokal di tahap berikutnya.
- Timer dan nominal: monospace bold dengan `fontFeatureSettings="tnum"`.
- Admin HP: headline 20sp, unit 16sp, timer 24–28sp, badge 11sp, body 13–14sp.
- TV: overlay timer 26–32sp, warning 24–28sp, lock/standby 40–48sp, lock timer 64–96sp, admin setup minimal 16sp.

## Layout dan status

- HP: padding 16dp, jarak kartu 12dp, padding kartu 14dp, grid unit 2×3, bottom navigation 64–72dp.
- TV: safe margin minimum 48dp horizontal dan 27dp vertikal pada layout 1920×1080.
- Radius kartu 16dp, tombol/input 12dp, badge dan pill 999dp.
- Status kartu: KOSONG/STANDBY (border 1dp netral), BERJALAN/AKTIF (border biru, badge lime), PERINGATAN (border dan badge fox orange), HABIS/TERKUNCI (surface danger, badge merah), OFFLINE (indikator merah/oranye dan reconnect inline).

## TV display states

1. Standby: logo/maskot, badge unit siap dimainkan, instruksi hubungi kasir, dan dot koneksi.
2. Active Gameplay: pill ringkas berisi dot, nomor unit, dan timer.
3. Warning: strip top-center Fox Orange, animasi satu kali saat masuk ambang lima menit dan satu menit.
4. Lock Screen: latar obsidian, judul WAKTU HABIS, timer nol besar, dan instruksi singkat.

## Batas integrasi

Perubahan visual tidak boleh mengubah perhitungan tarif, timer engine, penyimpanan transaksi, pemulihan sesi, pairing, WebSocket, reconnect, Room database TV, BootReceiver, Device Admin Receiver, izin SYSTEM_ALERT_WINDOW, atau mode kiosk. Perubahan protokol/backend harus dikerjakan sebagai tahap terpisah dan diuji bersama kedua APK.
