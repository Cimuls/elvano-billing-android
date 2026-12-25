# Elvano Station UI Guideline

Dokumen ini menerjemahkan referensi visual terbaru menjadi UI native Android untuk modul kasir dan TV Client.

## Identitas visual

- Latar utama: obsidian black (#080B12).
- Surface/kartu: dark slate (#151B27).
- Border netral: #252D3A.
- Aksen utama: electric blue (#0866FF).
- Status aktif: lime green (#B7FF00).
- Peringatan dan waktu habis: fox orange (#FF7518 / #C94D13).
- Teks utama: #F8FAFC; teks sekunder: #94A3B8.

## Admin HP

- Header brand Elvano Station dan status server.
- Ringkasan jumlah unit aktif dan omzet hari ini.
- Grid enam unit dengan dua kolom pada layar ponsel.
- Setiap kartu menampilkan nomor unit, status, timer monospace, nama pemain, biaya, dan aksi.
- Status:
  - BERJALAN: border electric blue, badge lime green.
  - <5 MENIT: border dan badge fox orange.
  - HABIS: fox orange gelap.
  - KOSONG: border netral dan tombol + MULAI biru.
  - DIJEDA: fox orange.
- Aksi unit aktif berada di menu KONTROL agar kartu tetap ringkas: jeda/lanjutkan, tambah 15 menit, dan akhiri sesi.
- Navigasi bawah: Unit, Riwayat, Setting. Pengaturan lama tetap tersedia di menu Setting.

## TV Client

- Overlay timer saat sesi berjalan tetap ringkas dan tidak mengambil alih layar permainan.
- Saat waktu habis, tampil layar lock screen penuh dengan latar gelap, bingkai electric blue, aksen lime, maskot teks rubah, judul fox orange, nomor unit/platform, serta instruksi menghubungi kasir.
- Alarm beep dan pengumuman suara tetap memakai mekanisme yang sudah ada.

## Batas integrasi

Perubahan ini hanya menyentuh tampilan dashboard Admin HP dan lock screen TV Client. Penyimpanan transaksi, perhitungan tarif, timer, WebSocket, reconnect, TTS, dan alarm tidak diubah.

Referensi visual menampilkan nominal total pada layar habis. Nilai tersebut belum ditampilkan di TV Client karena protokol pesan saat ini tidak mengirimkan total tagihan ke TV. Penambahan nominal memerlukan perubahan protokol terpisah dan harus diuji bersama Admin serta TV Client.
