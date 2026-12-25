# Elvano TV Client

Aplikasi Android TV untuk pairing ke Admin HP Elvano Station dan menampilkan overlay timer rental.

## Pairing PS1–PS6
1. Sambungkan HP Admin dan Android TV ke jaringan Wi-Fi/LAN yang sama.
2. Jalankan Admin Elvano Billing dan buka Dashboard.
3. Catat IP server yang tampil di Dashboard, port WebSocket adalah `8080`.
4. Di TV Client, pilih unit fisik yang benar (PS1 sampai PS6), lalu masukkan IP HP Admin.
5. Pilih **PAIR & HUBUNGKAN** dan izinkan **Display over other apps**.
6. Ulangi pada masing-masing TV. Setiap TV harus memakai ID unit yang unik.

| Unit | Perangkat | Tarif Admin |
|---|---|---:|
| PS1–PS4 | PS3 | Rp5.000/jam |
| PS5 | PS4 | Rp7.000/jam |
| PS6 | Steam Deck | Rp7.000/jam |

## Perilaku koneksi dan sesi
- TV mendaftar dengan protokol kompatibel `REGISTER:<1..6>`.
- Koneksi ulang otomatis memakai jeda bertahap 2–30 detik.
- Saat TV tersambung kembali, Admin mengirim ulang snapshot sesi aktif; status TV tidak menjadi sumber tagihan.
- Timer memakai waktu akhir absolut lokal agar countdown tetap berjalan ketika WebSocket terputus.
- Snapshot sesi TV disimpan agar timer dapat dipulihkan jika service dibuat ulang.
- Overlay minimal menampilkan label unit, status, dan hitung mundur.
- Peringatan lima menit dan alarm waktu habis menggunakan beep ganda serta pengumuman Bahasa Indonesia berulang setiap 15 detik sampai perintah STOP diterima.

## Catatan operasional
- Semua perangkat harus berada pada jaringan yang saling terhubung; isolasi client/AP dapat memblokir koneksi.
- Gunakan DHCP reservation pada router agar IP HP Admin tidak berubah.
- Beri izin overlay dan pastikan Android TV tidak membatasi aplikasi foreground/background.
- Jika TV offline, timer dan tagihan tetap dikelola Admin HP.
- Pairing setiap TV dengan ID unik. Jangan memasang PS1 pada dua layar sekaligus.

## Build
GitHub Actions workflow `Build Elvano TV Client APK` berjalan saat file `tv-client/**` berubah di branch utama atau branch pengembangan Sprint 3. Artifact debug bernama `Elvano-TV-Client`.
