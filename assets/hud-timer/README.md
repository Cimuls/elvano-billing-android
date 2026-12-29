# Elvano Station — HUD Timer Assets

Kumpulan aset overlay HUD timer transparan (format PNG RGBA, rasio aspek 2.5:1)
untuk sistem manajemen sesi Elvano Station. Semua file diurutkan dengan prefix
`01`–`06` mengikuti alur siklus sesi.

## Spesifikasi File
- Format: `.png` (lossless, mendukung transparansi penuh / alpha channel)
- Rasio aspek: `2.5:1` (landscape)
- Slot timer: Area kosong di dalam frame disediakan untuk teks angka hitung mundur dinamis

## Asset Mapping

| File | State Key | Kondisi / Trigger | Fungsi |
| :--- | :--- | :--- | :--- |
| `elvano-hud-timer-01-starting-soon.png` | `STARTING_SOON` | Sebelum sesi dimulai | Status persiapan / standby sebelum timer aktif. |
| `elvano-hud-timer-02-active-running.png` | `ACTIVE_RUNNING` | Sisa waktu > 10 menit | Tampilan normal saat sesi sedang berlangsung. |
| `elvano-hud-timer-03-warning-10m.png` | `WARNING_10M` | 1 menit < sisa waktu <= 10 menit | Pengingat awal bahwa sesi segera berakhir. |
| `elvano-hud-timer-04-critical-1m.png` | `CRITICAL_1M` | 0 < sisa waktu <= 1 menit | Peringatan mendesak menjelang waktu habis. |
| `elvano-hud-timer-05-paused.png` | `PAUSED` | Timer dihentikan sementara | Menandakan waktu sesi sedang dijeda (`pause`). |
| `elvano-hud-timer-06-time-up.png` | `TIME_UP` | Sisa waktu == 00:00 | Status akhir ketika sesi selesai / waktu habis. |

## Prioritas Kondisi (State Priority)
1. Jika sesi belum dimulai → `STARTING_SOON`
2. Jika timer sedang di-pause → `PAUSED` (mengalahkan status berjalan/warning)
3. Jika sisa waktu `00:00` → `TIME_UP`
4. Jika sisa waktu `<= 60` detik → `CRITICAL_1M`
5. Jika sisa waktu `<= 600` detik → `WARNING_10M`
6. Selain kondisi di atas → `ACTIVE_RUNNING`
