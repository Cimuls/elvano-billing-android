# Elvano Billing Android

Workspace aplikasi Android Elvano Station dengan dua aplikasi terpisah:

- `tv-client/`: klien Android TV untuk layar unit rental.
- `admin-hp/`: aplikasi admin/kasir untuk ponsel Android.

## Dokumen desain dan implementasi

- [Elvano Billing 2.0 — UI/UX & Engineering Specification](docs/ELVANO_BILLING_2_UI_UX_SPEC.md)

Dokumen tersebut mengunci keputusan desain dark futuristic, bottom navigation, quick rental, TV minimal, serta cakupan Admin HP dan TV Client. Dokumen juga memuat struktur halaman, design system, struktur paket Kotlin, model data, aturan billing, kontrak WebSocket versi 2, rencana sprint, dan kriteria penerimaan.

## Status proyek

Repository masih dalam tahap scaffold/refactor. Jangan menganggap seluruh halaman atau integrasi Supabase sudah selesai hanya karena spesifikasinya tersedia. Implementasi harus dilakukan bertahap dan diuji pada kedua aplikasi.

## Build lokal

Jalankan dari folder modul masing-masing:

```bash
gradle assembleDebug
```

APK debug akan berada di `app/build/outputs/apk/debug/`.
