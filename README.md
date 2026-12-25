# Elvano Billing Android

Workspace aplikasi Android Elvano Station dengan dua aplikasi terpisah:

- `tv-client/`: klien Android TV untuk layar unit rental.
- `admin-hp/`: aplikasi admin/kasir untuk ponsel Android.

## Dokumen desain

- [Elvano Billing 2.0 — UI/UX & Engineering Specification](docs/ELVANO_BILLING_2_UI_UX_SPEC.md)

## Sprint 0–1 — status implementasi Admin HP

Sudah diterapkan pada branch kerja:
- Satu sumber konfigurasi enam unit: PS1–PS4 adalah PS3 (Rp5.000/jam), PS5 adalah PS4 (Rp7.000/jam), PS6 adalah Steam Deck (Rp7.000/jam).
- Design tokens dark Elvano: background navy, surface slate, electric blue, lime, fox orange, dan semantic danger.
- Dashboard Admin dibangun ulang dengan ringkasan pendapatan, jumlah unit aktif, kartu unit, status TV, timer, dan aksi utama.
- Bottom navigation lima tab: Dashboard, Transaksi, Pelanggan, Laporan, Pengaturan.
- Riwayat transaksi ditampilkan sebagai halaman, bukan dialog panjang.
- Tombol tambah waktu diselaraskan ke +30 menit.
- PricingCalculator memakai integer Rupiah dan pembulatan ke blok 30 menit; unit test disertakan.

Quick Rental dengan preset durasi, refactor TV Client, foreground service, dan reconnect/snapshot WebSocket tetap menjadi sprint berikutnya. Database transaksi lokal lama dipertahankan; sinkronisasi Supabase belum diklaim tersedia.

## Build lokal

Jalankan dari folder modul masing-masing:

```bash
gradle assembleDebug
```

APK debug akan berada di `app/build/outputs/apk/debug/`.
