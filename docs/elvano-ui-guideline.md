# ELVANO STATION — Competitive Esports UI Guideline

Dokumen ini adalah sumber resmi identitas visual Admin HP dan TV Client. Implementasi native terpisah berada pada package `com.elvano.admin.ui` dan `com.elvano.tvclient.ui`.

## Design tokens

| Token | Nilai |
|---|---|
| Background utama | `#080B12` |
| Surface / Card | `#151B27` |
| Electric Blue | `#1677FF` |
| Lime Green | `#B7FF35` |
| Fox Orange | `#FF7628` |
| Primary Text | `#F5F7FC` |
| Secondary Text | `#8994A8` |
| Divider | `#263145` |
| Danger | `#FF405A` |

Electric Blue digunakan untuk aksi utama dan informasi sistem; Lime untuk sesi aktif/online; Fox Orange untuk peringatan; Danger untuk error dan penghentian kritis. Jaga kontras teks pada aksen terang dengan teks Obsidian.

## Tipografi dan layout

- Heading: sans-serif condensed bold; gunakan aset font lokal bila tersedia.
- Timer dan nominal uang: monospace bold dengan tabular numerals.
- Label status: uppercase, ringkas, dan tidak lebih kecil dari 11sp pada kontrol yang sering disentuh.
- Admin HP: portrait, target sentuh minimal 44dp, padding layar 16dp, kartu berjarak 12dp, bottom navigation ergonomis.
- TV Client: landscape 16:9, safe margin terhadap overscan, timer berukuran besar dan dapat dibaca dari jarak beberapa meter.
- Card: sudut terpotong/beveled secukupnya, border tipis, satu aksen dominan; hindari glow berlebihan.

## State TV

1. Standby: logo/maskot, identitas unit, status koneksi yang faktual, dan instruksi pelanggan.
2. Active: unit, status PLAYING, timer resmi sesi, serta waktu mulai/durasi/estimasi selesai jika tersedia.
3. Warning: Fox Orange saat melewati ambang peringatan; animasi singkat satu kali saat memasuki ambang.
4. Finished: status selesai dan ringkasan hanya dari data sesi resmi.
5. Offline: CONNECTION LOST, pertahankan snapshot terakhir yang valid dan jangan mengiklankan koneksi online.

## Batas integrasi

Perubahan visual tidak boleh mengubah perhitungan tarif, timer engine, penyimpanan transaksi, pemulihan sesi, pairing, WebSocket, Room database TV, BootReceiver, Device Admin Receiver, izin SYSTEM_ALERT_WINDOW, atau mode kiosk. TV hanya menampilkan data sesi yang diterima dari sumber otoritatif. Perubahan protokol/backend harus dikerjakan terpisah dan diuji bersama kedua APK.
