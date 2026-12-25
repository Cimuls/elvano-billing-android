# Elvano Billing Android

Workspace aplikasi Android Elvano Station dengan dua aplikasi terpisah:

- `tv-client/`: klien Android TV untuk layar unit rental.
- `admin-hp/`: aplikasi admin/kasir untuk ponsel Android.

Keduanya direncanakan menggunakan backend Supabase yang sama dengan Elvano Billing.

## Status

Ini adalah kerangka awal proyek (scaffold), bukan aplikasi billing yang sudah terintegrasi penuh. Koneksi Supabase, autentikasi, sinkronisasi unit, timer rental, kontrol TV, serta alarm suara masih perlu diimplementasikan dan diuji.

## Build lokal

Jalankan dari folder proyek masing-masing:

```bash
gradle assembleDebug
```

APK debug akan berada di `app/build/outputs/apk/debug/`.
