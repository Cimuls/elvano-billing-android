# Elvano TV Client

Aplikasi Android TV Elvano Station untuk menampilkan overlay hitung mundur sesi rental.

## Fitur awal
- Pengaturan Unit ID 1–6 dan alamat IP HP Admin.
- Tes overlay dengan timer 15 detik.
- Overlay status dan hitung mundur.
- Peringatan lima menit sebelum waktu habis.
- Saat waktu habis: layar pemberitahuan, beep ganda, dan pengumuman suara berulang sampai perintah STOP diterima.
- Koneksi WebSocket ke HP Admin pada port 8080.

## Build
GitHub Actions menggunakan Java 17 dan Gradle 8.7. APK debug diunggah sebagai artifact `Elvano-TV-Client`.

Catatan: aplikasi HP Admin/server WebSocket belum tersedia pada proyek ini. Koneksi billing nyata baru berfungsi setelah server dengan protokol perintah yang cocok dibuat dan diuji. Overlay memerlukan izin "Display over other apps" pada Android TV.
