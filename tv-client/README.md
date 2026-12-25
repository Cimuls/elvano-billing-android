# Elvano TV Client

Aplikasi Android TV Elvano Station untuk menampilkan overlay hitung mundur sesi rental.

## Fitur
- Pengaturan Unit 1–6 dan alamat IP HP Admin.
- Menyimpan konfigurasi agar koneksi dipulihkan saat aplikasi dibuka kembali.
- Auto-start setelah Android TV boot (bergantung pada kebijakan firmware; paling andal bila Elvano dipilih sebagai Home/Launcher).
- Tampilan immersive fullscreen, navigation bar disembunyikan, dan layar dicegah tidur.
- Lock Task kiosk: true kiosk bila aplikasi diprovisikan sebagai Device Owner; selain itu Android hanya dapat menawarkan screen pinning.
- WebSocket auto-reconnect saat Wi-Fi/server terputus, dengan jeda 2, 4, 8, 16, lalu maksimal 30 detik.
- Overlay status dan hitung mundur, peringatan lima menit sebelum waktu habis, serta alarm saat sesi habis.

## Instalasi awal
1. Instal APK pada Android TV.
2. Buka Elvano TV Client, masukkan nomor Unit 1–6 dan IP HP Admin, lalu tekan **SIMPAN & HUBUNGKAN**.
3. Izinkan **Display over other apps** bila diminta.
4. Pastikan TV dan HP kasir berada pada jaringan Wi-Fi/LAN yang sama dan IP HP kasir tidak berubah (disarankan DHCP reservation di router).
5. Jadikan Elvano TV Client sebagai aplikasi Home/Launcher default jika TV menyediakan pilihan tersebut.

## Mengaktifkan kiosk penuh (opsional, disarankan untuk TV khusus rental)
Kiosk penuh membutuhkan Android Device Owner. Proses provisioning umumnya perlu dilakukan setelah factory reset, sebelum akun pengguna ditambahkan. Aktifkan USB debugging/network ADB, sambungkan ADB, instal APK, lalu jalankan:

```bash
adb shell dpm set-device-owner com.elvano.tvclient/.ElvanoDeviceAdminReceiver
```

Perintah ini hanya berhasil bila perangkat mendukung Device Owner dan masih memenuhi syarat provisioning Android. Jangan jalankan pada TV pribadi yang masih dipakai untuk akun/aplikasi lain tanpa memahami konsekuensi Device Owner. Untuk melepas pengelolaan, lakukan reset perangkat atau prosedur deprovisioning yang didukung perangkat.

Tanpa Device Owner, `startLockTask()` hanya menggunakan screen pinning biasa. Pengguna masih dapat keluar dengan kombinasi tombol remote yang ditentukan firmware TV. Ketersediaan dan perilaku kiosk berbeda antar merek/versi Android TV.

## Build
GitHub Actions menggunakan Java 17 dan Gradle 8.7. APK debug diunggah sebagai artifact `Elvano-TV-Client`.

## Catatan teknis
- Izin overlay harus diberikan manual oleh pengguna pada sebagian besar TV.
- Auto-start dari receiver dapat dibatasi Android versi baru. Memilih Elvano sebagai Home/Launcher default merupakan cara yang lebih andal.
- Reconnect menangani putus-sambung WebSocket. Billing server di HP Admin harus aktif dan menerima protokol perintah yang sama.
- Fitur belum dinyatakan teruji sampai APK berhasil dibuild dan diuji pada model TV yang digunakan di lokasi.
