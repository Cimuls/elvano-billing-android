# Elvano Station UI Guideline

Panduan visual untuk aplikasi Admin HP dan TV Client. Seluruh layar harus menggunakan token warna yang sama; dialog sistem, popup, pesan dan overlay tidak boleh kembali ke warna bawaan Android.

## Identitas visual

| Token | Warna | Penggunaan |
|---|---|---|
| Obsidian | #080B12 | Latar utama dan latar overlay |
| Dark slate | #151B27 | Kartu, panel dan pesan |
| Border | #252D3A | Garis pemisah dan outline netral |
| Electric blue | #0866FF | Aksi utama dan fokus |
| Electric blue glow | #00A3FF | Aksen, judul dan timer overlay |
| Lime | #B7FF00 | Status berjalan dan identitas brand |
| Fox orange | #FF7518 | Peringatan dan waktu hampir habis |
| Fox orange dark | #C94D13 | Aksi berbahaya dan sesi habis |
| Text primary | #F8FAFC | Teks utama |
| Text secondary | #94A3B8 | Keterangan |

Warna yang pernah tersimpan dari versi sebelumnya (#38BDF8, #00E5FF, #0F172A, #FFFFFF, #A3E635) dimigrasikan saat pengaturan dibuka atau konfigurasi TV dibaca.

## Admin HP

- Dashboard menampilkan identitas Elvano, status server, ringkasan unit aktif dan omzet hari ini.
- Enam unit ditampilkan dalam grid dua kolom dengan ukuran target sentuh yang nyaman.
- Kartu unit menampilkan nomor, status, timer monospace, nama pemain, estimasi biaya, dan aksi.
- Status berjalan memakai border biru dan badge lime; jeda/peringatan memakai fox orange; kosong memakai border netral.
- Menu kontrol unit memakai dialog custom bertema Elvano, bukan PopupMenu Android standar.
- Dialog mulai sesi, akhiri sesi, riwayat, PIN dan pengaturan menggunakan style dialog yang sama.
- Navigasi utama tetap Unit, Riwayat dan Setting.

## Pengaturan overlay TV

- Nama brand, warna judul, warna timer, ukuran teks, warna latar dan transparansi dapat diatur.
- Posisi overlay tersedia di kanan atas, kiri atas, kanan bawah dan kiri bawah.
- Tombol **Kembalikan Tema Default Elvano** mengembalikan warna, ukuran dan posisi bawaan.
- Default: aksen #00A3FF, timer #F8FAFC, latar #080B12 dan transparansi 92%.
- Pengaturan disimpan di perangkat Admin dan dikirim ke TV melalui konfigurasi WebSocket.

## Pesan layar dan peringatan

- Pesan pembuka dikirim ketika sesi dimulai.
- Pesan penutup dikirim ketika sesi dihentikan.
- Keduanya mendukung teks, warna latar, warna teks, ukuran tulisan dan gambar.
- Tombol **Gunakan Warna Tema Elvano** mengembalikan warna pesan ke dark slate dan teks putih.
- Peringatan dapat dikirim ke semua unit atau satu unit, dengan warna fox orange sebagai default.
- Semua warna divalidasi sebelum disimpan/dikirim. Nilai invalid tidak boleh diteruskan ke TV.

## TV Client

- Overlay timer tetap ringkas agar tidak menutupi permainan.
- Aksen normal memakai electric blue; status warning memakai fox orange; status expired memakai fox orange dark.
- Background overlay memakai obsidian, dan tagline memakai lime.
- Pesan pembuka, penutup, peringatan, lock screen, alarm dan TTS tetap mengikuti mekanisme yang tersedia.

## Batas integrasi

Perubahan UI tidak boleh mengubah perhitungan tarif, penyimpanan transaksi, timer, perintah STOP, WebSocket, reconnect, alarm atau TTS. Perubahan protokol billing harus dibuat dan diuji terpisah.
