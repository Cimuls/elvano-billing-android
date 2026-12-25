# Elvano Station UI Guideline

Panduan ini menjaga aplikasi web billing dan Admin HP native memakai bahasa visual yang sama. Sumber token inti: `elvano-billing/style.css`.

## Identitas visual bersama

| Token | Warna |
|---|---|
| Latar utama | `#080B12` |
| Panel | `#111722` |
| Panel terang | `#192333` |
| Border | `#263246` |
| Electric blue | `#087CFF` |
| Lime | `#A5F52B` |
| Alert red | `#FF4E5B` |
| Teks utama | `#F4F7FB` |
| Teks sekunder | `#8995A8` |

Fox orange tetap tersedia sebagai aksen maskot/ilustrasi, bukan pengganti warna status utama.

## Admin HP

- Header brand Elvano Station dan indikator koneksi TV.
- Ringkasan jumlah unit aktif dan omzet hari ini.
- Grid enam unit dengan dua kolom pada layar ponsel.
- Setiap kartu menampilkan nomor unit, status, timer monospace, nama pemain, biaya, dan aksi.
- Status berjalan menggunakan border electric blue dan indikator lime.
- Status kurang dari lima menit dan dijeda menggunakan warna peringatan yang jelas.
- Status kosong memakai border netral dan tombol mulai biru.
- Aksi unit aktif berada di menu kontrol agar kartu tetap ringkas.
- Navigasi utama: Unit, Riwayat, Setting. Pengaturan lama tetap tersedia.

## Batas integrasi

Perubahan visual tidak boleh mengubah perhitungan tarif, timer, penyimpanan transaksi, pemulihan sesi, pairing, WebSocket, reconnect, atau protokol TV Client.

Perubahan protokol atau backend harus dikerjakan sebagai tahap terpisah dan diuji bersama Admin serta TV Client.
