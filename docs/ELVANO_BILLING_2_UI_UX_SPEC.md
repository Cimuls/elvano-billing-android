# Elvano Billing 2.0 — UI/UX & Engineering Specification

Status: approved design baseline  
Branch: `design/elvano-billing-2-uiux-spec`  
Scope: Android Admin HP + Android TV Client  
Language: Bahasa Indonesia

## 1. Keputusan desain yang dikunci

| Area | Keputusan |
|---|---|
| Tema | Dark futuristic Elvano |
| Navigasi Admin | Bottom navigation |
| Form rental | Quick rental |
| TV Client | Minimal overlay |
| Cakupan | Admin HP dan TV Client |

Dokumen ini menjadi acuan implementasi. Jangan mengubah keputusan tersebut tanpa persetujuan pemilik produk.

## 2. Prinsip produk

1. Kasir dapat melihat kondisi keenam unit dalam sekali pandang.
2. Memulai rental harus selesai dalam beberapa sentuhan, tanpa form panjang.
3. Status timer dan transaksi tetap benar walaupun aplikasi Admin tertutup, HP restart, atau TV terputus.
4. Admin HP adalah sumber kebenaran untuk status sesi dan perhitungan tagihan. TV hanya menampilkan status yang diterima.
5. Putus koneksi TV tidak boleh menghentikan atau menghapus sesi rental.
6. Tampilan TV tidak boleh menutupi permainan saat sesi aktif; overlay kecil dan tidak mengambil fokus.
7. UI harus terbaca di layar HP ukuran kecil dan tetap dapat dioperasikan dengan satu tangan.

## 3. Design system

### 3.1 Warna

| Token | Hex | Penggunaan |
|---|---|---|
| `background` | `#080D18` | Latar utama |
| `surface` | `#151F30` | Kartu dan panel |
| `surfaceElevated` | `#1D2A3D` | Dialog, bottom sheet |
| `primary` | `#38BDF8` | Aksi utama, timer aktif |
| `success` | `#A3E635` | Online, tersedia, berhasil |
| `accent` | `#F97316` | Identitas fox Elvano, aksen |
| `danger` | `#EF4444` | Waktu habis, stop destruktif |
| `textPrimary` | `#F8FAFC` | Teks utama |
| `textSecondary` | `#94A3B8` | Label dan metadata |
| `divider` | `#293548` | Garis pemisah |

Jangan memakai neon pada semua elemen. Warna aksen hanya menandai status atau aksi penting.

### 3.2 Tipografi dan ukuran

- Font UI: Roboto (fallback sistem); Inter boleh ditambahkan sebagai asset lokal bila lisensi dan ukuran APK memungkinkan.
- Timer: monospace / `monospace`, angka tabular.
- Judul halaman: 22–24sp, semibold.
- Judul kartu: 16sp, semibold.
- Isi: 14sp; metadata minimum 12sp.
- Tombol dan target sentuh minimum 48dp.
- Radius kartu 16dp; radius tombol 12dp.
- Spacing dasar kelipatan 4dp; padding layar 16dp.
- Animasi transisi 150–220ms; hormati pengaturan reduced motion sistem.

### 3.3 Komponen reusable Admin

Buat komponen terpisah, bukan membangun seluruh layar di satu fungsi:
- `ElvanoTopBar`: judul, tanggal/jam, indikator server.
- `IncomeSummaryCard`: pendapatan hari ini dan jumlah sesi aktif.
- `UnitStatusCard`: nomor/nama unit, tipe konsol, status TV, pelanggan, timer, biaya berjalan, CTA.
- `StatusChip`: ONLINE, OFFLINE, TERSEDIA, BERMAIN, PAUSE, HABIS.
- `PrimaryButton`, `SecondaryButton`, `DangerButton`.
- `QuickRentalSheet`: nama pelanggan, pilihan durasi, ringkasan tarif, tombol mulai.
- `ConfirmActionDialog`: konfirmasi stop dan aksi berisiko.
- `EmptyState`, `LoadingState`, `ErrorState`.
- `ElvanoBottomNavigation`.

Implementasi awal boleh memakai Android Views yang sudah digunakan repository. Pisahkan builder/layout ke file komponen. Jangan menambah Jetpack Compose hanya untuk kosmetik; bila migrasi Compose dipilih, lakukan sebagai pekerjaan terpisah dan konsisten.

## 4. Struktur halaman Admin HP

Navigasi bawah memiliki lima tab:

1. Dashboard
2. Transaksi
3. Pelanggan
4. Laporan
5. Pengaturan

### 4.1 Dashboard

Tujuan: pusat kendali enam unit.

Urutan konten:
1. Top bar: logo/wordmark Elvano, judul "Dashboard", status WebSocket Server.
2. Ringkasan: Pendapatan Hari Ini, Unit Aktif (x/6), TV Online (x/6).
3. Filter cepat: Semua, Tersedia, Bermain, Offline.
4. Grid/list enam kartu unit.
5. Bottom navigation.

Kartu unit menampilkan:
- Label PS1–PS6 dan jenis perangkat.
- Status sesi dan koneksi TV sebagai dua status berbeda.
- Timer besar untuk sesi aktif.
- Nama pelanggan; sembunyikan jika kosong.
- Estimasi biaya saat ini.
- CTA utama: "Mulai" bila tersedia; "Kelola" bila sesi berjalan.
- Menu sekunder: Tambah waktu, Pause/Lanjut, Akhiri.

Layout adaptif:
- HP sempit: satu kolom atau dua kolom hanya jika lebar kartu tetap cukup untuk timer.
- HP lebar/tablet: dua kolom.
- Jangan memaksa enam kartu kecil dalam dua kolom pada layar sempit.

### 4.2 Detail Unit / Kelola Sesi

Dibuka dari kartu unit. Tampilkan identitas unit, status koneksi, pelanggan, waktu mulai, waktu selesai, sisa waktu, durasi tertagih, dan estimasi biaya.

Aksi:
- Tambah waktu
- Pause / Lanjut
- Akhiri sesi

Aksi Akhiri wajib konfirmasi. Jika TV offline, tampilkan peringatan bahwa sesi kasir tetap akan ditutup dan perintah STOP akan dikirim ulang saat koneksi pulih.

### 4.3 Quick Rental Sheet

Buka sebagai bottom sheet dari tombol Mulai.

Input wajib:
- Nama pelanggan (opsional; default "Player").
- Durasi pilihan cepat: 30 menit, 1 jam, 2 jam, 3 jam, 5 jam.
- Kontrol durasi lain: input menit atau stepper bila diperlukan.

Ringkasan langsung:
- Unit dan jenis konsol.
- Tarif per jam.
- Durasi dipilih.
- Estimasi harga.

Tombol utama: "Mulai Rental". Validasi durasi positif dan maksimal 24 jam. Hindari meminta nomor telepon atau data pelanggan yang tidak diperlukan untuk transaksi cepat.

Tarif default:
- PS1–PS4 (PS3): Rp5.000/jam.
- PS5 (PS4): Rp7.000/jam.
- PS6 (Steam Deck): Rp7.000/jam.
- Harga dasar termasuk dua controller; controller ketiga +Rp1.000/jam bila fitur controller diaktifkan.
- Pembulatan billing: kelipatan 30 menit. Durasi dan nilai transaksi harus memakai satu aturan yang konsisten.

### 4.4 Tambah Waktu

Pilihan cepat: +30 menit, +1 jam, +2 jam, dan durasi khusus. Tampilkan tambahan biaya sebelum konfirmasi. Sesi paused tetap paused setelah penambahan waktu. Sesi berjalan memperbarui end timestamp.

### 4.5 Pause / Lanjut

Gunakan status jelas dan satu CTA sesuai status. Pause menyimpan sisa detik dan tidak menghitung waktu selama pause. Resume menghitung end timestamp baru dari waktu saat ini + sisa detik.

### 4.6 Transaksi

Daftar transaksi dengan:
- Tanggal/waktu
- Nama pelanggan
- Unit
- Durasi tertagih
- Nominal
- Alasan selesai (waktu habis / dihentikan kasir)

Fitur: filter hari ini/rentang tanggal, cari nama pelanggan, detail transaksi. Empty state bila belum ada transaksi. Jangan menampilkan 100 transaksi sebagai teks dalam dialog.

### 4.7 Detail Transaksi

Rincian transaksi, rincian hitungan durasi dan tarif, waktu mulai/selesai, metode penutupan, dan status sinkronisasi. Transaksi final bersifat immutable; koreksi dilakukan lewat catatan penyesuaian, bukan mengubah histori diam-diam.

### 4.8 Pelanggan

Daftar pelanggan yang pernah tercatat, pencarian nama, jumlah kunjungan, total durasi, dan total transaksi. Pendaftaran pelanggan baru tetap opsional pada alur quick rental.

### 4.9 Laporan

Ringkasan pendapatan hari ini, 7 hari, bulan ini, dan rentang khusus. Tampilkan jumlah sesi, jam rental, pendapatan per unit, serta tren harian. Semua angka harus bersumber dari transaksi tersimpan, bukan timer sesi aktif saja. Ekspor CSV/PDF dapat menyusul.

### 4.10 Pengaturan

Subhalaman:
- Unit & Tarif: nama, tipe, tarif, aktif/nonaktif. Default enam unit mengikuti konfigurasi resmi.
- Server & TV: status server, alamat IP HP admin, port 8080, enam status koneksi, tombol salin alamat dan tes koneksi.
- Notifikasi: bunyi, pengumuman suara, interval pengulangan, volume, tombol uji.
- Keamanan: ubah PIN, logout/kunci layar. Jangan memakai PIN default 1234 pada instalasi produksi.
- Umum: tema tetap dark untuk versi ini, format Rupiah, zona waktu perangkat, versi aplikasi.

## 5. TV Client — minimal UI

TV memiliki dua permukaan utama:

### 5.1 Halaman pairing / konfigurasi

- Identitas Elvano Station.
- Pilih Unit ID 1–6.
- IP Admin HP.
- Port default 8080.
- Status koneksi: Menghubungkan, Online, Offline.
- Tombol Simpan & Hubungkan.
- Tombol Tes tampilan (khusus admin).
- Tampilkan petunjuk singkat: HP Admin dan TV harus berada di jaringan Wi-Fi/LAN yang sama.

Konfigurasi tersimpan lokal. Validasi Unit ID dan alamat IP sebelum koneksi. Jangan tampilkan konfigurasi teknis di overlay saat bermain.

### 5.2 Overlay saat bermain

Overlay kecil di pojok kanan atas:
- Label unit, contoh "PS1".
- Timer besar HH:MM:SS.
- Status kecil: BERMAIN / PAUSE / TV TERPUTUS.
- Tidak menampilkan nama lengkap pelanggan secara default.
- Background semi-transparan gelap, tanpa animasi berkedip terus-menerus.

Saat tersisa 5 menit: ubah aksen warna dan tampilkan peringatan singkat satu kali. Jangan mengganggu permainan dengan layar penuh sebelum waktu benar-benar habis.

### 5.3 Waktu habis

Ketika timer berakhir:
- Tampilkan layar penuh sederhana "WAKTU HABIS — SILAKAN HUBUNGI KASIR".
- Beep ganda lalu suara bahasa Indonesia.
- Pengumuman berulang sesuai interval yang dapat diatur.
- STOP dari Admin menghentikan suara dan menghapus layar habis.
- Jika perintah START baru datang, hentikan alarm lama sebelum memulai sesi baru.

### 5.4 Ketahanan koneksi

- Reconnect otomatis dengan exponential backoff dan batas maksimum.
- Kirim REGISTER:<unitId> setelah koneksi berhasil.
- Tampilkan status offline kecil, tetapi jangan menghentikan timer lokal secara diam-diam.
- Saat reconnect, Admin mengirim snapshot sesi terbaru (status, endAt, paused, nama tampilan), bukan hanya perintah incremental yang mungkin terlewat.
- Abaikan pesan duplikat menggunakan sessionId/commandId.

## 6. Struktur kode yang dituju

Pertahankan dua modul Gradle terpisah. Refactor bertahap dari Activity monolitik ke struktur berikut.

### 6.1 Admin HP

```text
admin-hp/app/src/main/java/com/elvano/admin/
  MainActivity.kt
  data/
    model/
      BillingUnit.kt
      RentalSession.kt
      Transaction.kt
      Customer.kt
    local/
      BillingDb.kt
      SessionStore.kt
    repository/
      BillingRepository.kt
      UnitRepository.kt
  domain/
    pricing/
      PricingCalculator.kt
    session/
      RentalSessionManager.kt
  network/
    BillingServer.kt
    TvConnectionRegistry.kt
    BillingMessage.kt
  service/
    BillingForegroundService.kt
  ui/
    theme/
      ElvanoColors.kt
      ElvanoTypography.kt
      ElvanoDimens.kt
    components/
      UnitStatusCard.kt
      StatusChip.kt
      IncomeSummaryCard.kt
      QuickRentalSheet.kt
      ElvanoBottomNavigation.kt
    dashboard/
      DashboardFragment.kt
      DashboardViewModel.kt
    transactions/
      TransactionListFragment.kt
      TransactionDetailActivity.kt
    customers/
      CustomerListFragment.kt
    reports/
      ReportsFragment.kt
    settings/
      SettingsFragment.kt
      UnitSettingsFragment.kt
      TvServerSettingsFragment.kt
```

Gunakan struktur paket ini sebagai target, bukan alasan untuk memindahkan seluruh file sekaligus. Pertahankan namespace `com.elvano.admin` dan applicationId yang sudah ada.

### 6.2 TV Client

```text
tv-client/app/src/main/java/com/elvano/tvclient/
  MainActivity.kt
  data/
    TvPreferences.kt
  network/
    BillingSocketClient.kt
    ReconnectPolicy.kt
  service/
    BillingOverlayService.kt
  ui/
    PairingActivity.kt
    OverlayRenderer.kt
    ExpiredScreenRenderer.kt
```

Pertahankan namespace `com.elvano.tvclient`. Hindari dua Activity berbeda dengan launcher intent filter yang saling bertabrakan.

## 7. Model domain dan konfigurasi resmi

Konfigurasi awal harus satu sumber:

| Unit ID | Label | Tipe | Tarif/jam |
|---:|---|---|---:|
| 1 | PS1 | PS3 | Rp5.000 |
| 2 | PS2 | PS3 | Rp5.000 |
| 3 | PS3 | PS3 | Rp5.000 |
| 4 | PS4 | PS3 | Rp5.000 |
| 5 | PS5 | PS4 | Rp7.000 |
| 6 | PS6 | Steam Deck | Rp7.000 |

Model minimum:
- `BillingUnit(id, code, displayName, deviceType, hourlyRate, isEnabled)`
- `RentalSession(sessionId, unitId, customerId?, customerName, startedAt, endAt, pausedRemainingSeconds?, billedSeconds, status)`
- `Transaction(id, sessionId, unitId, customerName, startedAt, endedAt, billedSeconds, amount, closeReason, createdAt, syncStatus)`
- `TvConnection(unitId, isConnected, lastSeenAt, ipAddress)`

Status sesi: `AVAILABLE`, `RUNNING`, `PAUSED`, `EXPIRED_PENDING_CONFIRMATION` (jika diperlukan), `CLOSED`. Status koneksi TV adalah state terpisah dari status sesi.

## 8. Aturan harga dan waktu

- Gunakan integer Rupiah (`Long`) dan detik (`Long`); jangan memakai floating point untuk nominal.
- Tarif dasar per jam.
- Tagihan dibulatkan ke blok 30 menit: `ceil(billedSeconds / 1800) * hourlyRate / 2`.
- Durasi tagihan adalah durasi sesi yang benar-benar ditagihkan. Tentukan kebijakan apakah pause mengurangi durasi tertagih; rekomendasi: waktu pause tidak ditagihkan.
- Semua timer aktif diturunkan dari `endAtEpochMillis`, bukan sekadar decrement counter.
- Pause menyimpan `remainingSeconds`; resume membuat `endAtEpochMillis = now + remainingSeconds * 1000`.
- Penambahan waktu menambah end timestamp dan billed duration secara konsisten.
- Pastikan sesi yang habis hanya menghasilkan satu transaksi, walaupun ticker dan proses recovery sama-sama mendeteksi waktu habis.

## 9. Kontrak WebSocket

Port default: 8080. Server Admin menerima enam TV Client.

### 9.1 Registrasi

TV mengirim teks: `REGISTER:<unitId>`  
Admin mengikat socket ke unit ID. Unit ID hanya boleh 1–6.

### 9.2 Envelope pesan versi 2

Semua pesan baru menggunakan JSON:
```json
{
  "version": 2,
  "commandId": "uuid",
  "sessionId": "uuid",
  "unitId": 1,
  "action": "START",
  "sentAt": 1798195200000,
  "payload": {
    "customerName": "Player",
    "endAt": 1798198800000,
    "remainingSeconds": 3600,
    "status": "RUNNING"
  }
}
```

Aksi: `SNAPSHOT`, `START`, `PAUSE`, `RESUME`, `ADD_TIME`, `STOP`, `PING`, `PONG`.

Kompatibilitas:
- Jangan menghapus dukungan envelope lama sebelum Admin dan TV Client diperbarui bersama.
- Saat registrasi ulang, server kirim snapshot kondisi unit terkini.
- Validasi `unitId`, `sessionId`, `commandId`, action, dan nilai durasi.
- Perintah mutasi harus idempotent agar retry tidak menambah waktu dua kali.
- Catat timestamp heartbeat dan tampilkan koneksi stale sebagai offline.

## 10. Arsitektur proses dan penyimpanan

- BillingServer sebaiknya hidup pada foreground service Admin agar tidak mati ketika Activity berpindah halaman.
- Repository menyimpan sesi aktif dan transaksi ke database lokal terlebih dahulu (local-first).
- Supabase sync menjadi lapisan berikutnya; kegagalan internet tidak boleh menghalangi rental LAN.
- Saat app/HP restart, pulihkan sesi dari database dan hitung ulang sisa waktu dari end timestamp.
- Saat TV reconnect, kirim snapshot terkini.
- Transaksi ditulis dengan unique sessionId agar sesi tidak tercatat ganda.
- Jangan mengubah skema database lama tanpa migrasi versi dan backup.
- PIN tidak boleh hardcoded sebagai default produksi; wajib alur set PIN awal dan penyimpanan aman.

## 11. Rencana implementasi berurutan

### Sprint 0 — Fondasi aman
- Tambahkan dokumen ini dan gunakan branch fitur.
- Buat konfigurasi enam unit satu sumber.
- Tambahkan test PricingCalculator.
- Perbaiki unit mapping yang saat ini belum sesuai.
- Pastikan build debug dua modul tetap berjalan.

### Sprint 1 — Admin shell dan dashboard
- Terapkan tema dan komponen reusable.
- Buat bottom navigation lima tab.
- Bangun dashboard, ringkasan, filter, dan kartu enam unit.
- Pindahkan riwayat dari AlertDialog ke halaman Transaksi.

### Sprint 2 — Quick rental dan kontrol sesi
- QuickRentalSheet dengan preset durasi.
- Tambah waktu dengan kelipatan 30 menit.
- Detail unit, pause/resume, stop confirmation.
- Validasi kalkulasi harga dan sesi pause.

### Sprint 3 — TV Client minimal
- Pairing screen yang lebih sederhana.
- Overlay timer minimal dan status koneksi.
- Expired screen, beep ganda, TTS, pengulangan, dan stop alarm.
- Pastikan nama unit dinamis berasal dari konfigurasi, bukan hardcoded "Unit N".

### Sprint 4 — Koneksi tangguh dan data
- Foreground service WebSocket.
- Heartbeat, reconnect, snapshot, command idempotency.
- Recovery setelah process death/reboot.
- Local-first repository dan antrean sinkronisasi Supabase.

### Sprint 5 — Halaman operasional
- Pelanggan, laporan, pengaturan unit/server/notifikasi/keamanan.
- Uji end-to-end enam TV Client bersamaan.

## 12. Kriteria penerimaan

### Admin
- [ ] Dashboard menampilkan tepat enam unit dengan pemetaan dan tarif yang benar.
- [ ] Status koneksi TV tidak disamakan dengan status sesi.
- [ ] Rental baru dapat dimulai dengan nama opsional dan preset durasi.
- [ ] Harga preview dan transaksi final memakai aturan 30 menit yang sama.
- [ ] Pause tidak menambah tagihan; resume melanjutkan sisa waktu.
- [ ] Stop menghasilkan satu transaksi saja.
- [ ] Navigasi bottom lima tab berfungsi dan state sesi tidak hilang saat pindah tab.
- [ ] Riwayat transaksi dapat dicari dan difilter.

### TV
- [ ] Unit ID dan IP Admin tersimpan setelah restart.
- [ ] TV reconnect dan register ulang setelah Wi-Fi kembali.
- [ ] Overlay aktif tidak menghalangi permainan secara berlebihan.
- [ ] Waktu habis menampilkan layar penuh dan memainkan beep ganda + TTS.
- [ ] STOP atau sesi baru menghentikan alarm sebelumnya.
- [ ] TV offline tidak menyebabkan sesi Admin hilang.

### Build dan QA
- [ ] `admin-hp` berhasil `assembleDebug`.
- [ ] `tv-client` berhasil `assembleDebug`.
- [ ] Unit test kalkulasi harga mencakup 1, 29, 30, 31, 60, dan 90 menit.
- [ ] Uji enam koneksi TV bersamaan.
- [ ] Uji Admin ditutup paksa, HP restart, dan TV offline selama sesi berjalan.

## 13. Catatan implementasi dari kondisi repository saat ini

- Admin saat ini merender dashboard secara programatik di `MainActivity.kt`; refactor bertahap diperlukan agar perubahan UI tidak merusak logika sesi.
- Kode saat ini menggunakan konfigurasi unit yang tidak sesuai keputusan bisnis terbaru. Ganti dengan mapping PS1–PS4 PS3, PS5 PS4, PS6 Steam Deck.
- Tombol tambah waktu saat ini +15 menit; ubah ke +30 menit agar selaras dengan kebijakan pembulatan billing.
- TV Client saat ini mengumumkan "Unit $currentUnitId"; gunakan displayName unit yang dikirim server.
- TV Client saat ini mengandalkan countdown lokal; protokol versi 2 harus membawa end timestamp dan snapshot.
- Jangan mengklaim sinkronisasi Supabase sudah tersedia sebelum repository, schema, retry, dan status sync benar-benar dibuat dan diuji.
- Dokumen ini adalah spesifikasi implementasi, bukan bukti bahwa semua halaman/fitur telah selesai dibuat atau lolos build.

---
Elvano Station • Play · Connect · Repeat


## Sprint 2 — Quick Rental dan kontrol sesi (implementasi)
- Quick Rental memakai preset 30 menit, 1, 2, 3, dan 5 jam; nama pelanggan opsional dan durasi khusus tetap tersedia.
- Preview menampilkan durasi yang dibulatkan dan estimasi biaya sebelum rental dimulai.
- Durasi sesi dinormalisasi ke blok 30 menit sehingga timer dan nominal tagihan konsisten.
- Tambah waktu menyediakan preset +30 menit, +1 jam, +2 jam, dan durasi khusus dengan konfirmasi biaya tambahan.
- Penambahan waktu pada sesi pause mempertahankan status pause; sesi berjalan memperbarui end timestamp.
- Detail kelola sesi menampilkan pelanggan, status, sisa waktu, dan estimasi tagihan; aksi akhir sesi tetap memerlukan konfirmasi.
- Unit test dikoreksi: 31 menit pada tarif PS3 dibulatkan menjadi 60 menit (Rp5.000), bukan Rp2.500.
- Catatan: kontrol sesi masih berjalan di Activity dan penyimpanan snapshot lokal; foreground service, protokol WebSocket v2/idempotensi lintas restart, dan migrasi database sesi adalah pekerjaan Sprint 4.


## Sprint 3 — TV Client
- Pairing TV berbasis pilihan unit PS1–PS6 dan IP server Admin HP.
- Label unit fisik PS1–PS6 tampil pada overlay dan alarm.
- TV mempertahankan protokol `REGISTER:<1..6>` dan menerima START, PAUSE, RESUME, ADD_TIME, SUB_TIME, STOP.
- WebSocket reconnect otomatis dengan backoff 2–30 detik.
- Timer TV memakai end timestamp absolut; koneksi putus tidak menghentikan countdown lokal.
- Snapshot sesi lokal TV disimpan dan dipulihkan saat service dibuat ulang.
- Admin HP mengirim ulang snapshot sesi authoritative saat TV register kembali; sesi idle menerima STOP.
- Alarm waktu habis: layar notifikasi, beep ganda, pengumuman Bahasa Indonesia dinamis menyebut PS1–PS6, diulang setiap 15 detik sampai STOP.
- Status tagihan dan sesi tetap dimiliki Admin HP; TV hanya renderer dan alarm.
- Catatan: tetap perlu uji jaringan dan uji fisik pada keenam Android TV. Timer foreground Admin HP dan ketahanan terhadap reboot penuh masih perlu dituntaskan pada sprint reliability berikutnya.


## Sprint 4 — Reliability & Recovery (implementasi)

### Admin foreground runtime
- WebSocket server dimiliki oleh `BillingForegroundService`, bukan oleh lifecycle `MainActivity`.
- Service menggunakan notifikasi ongoing dan `START_STICKY`.
- `BillingBootReceiver` memulai service setelah perangkat menerima `BOOT_COMPLETED`.
- `BillingRuntime` menjadi pemilik server dalam process dan menyiarkan status koneksi TV ke Activity.
- Snapshot sesi otoritatif dikirim dari runtime ketika TV register ulang, termasuk ketika Activity belum dibuka.

### Heartbeat dan status TV
- Admin mengirim `PING` setiap 10 detik.
- TV membalas `PONG`; Admin menutup koneksi yang tidak membalas selama 35 detik.
- Status koneksi TV dipisahkan dari status sesi rental.
- Reconnect tetap menggunakan REGISTER dan snapshot sesi terbaru.

### Pemulihan sesi dan transaksi idempoten
- Setiap sesi baru memiliki UUID `sessionId` yang ikut disimpan di snapshot lokal.
- Database transaksi versi 2 memiliki unique key/index untuk `session_id`.
- Finalisasi memakai `insertWithOnConflict(CONFLICT_IGNORE)`; retry dari ticker dan recovery tidak membuat transaksi ganda.
- `BillingSessionRecovery` berjalan dalam foreground service, membaca deadline absolut, memfinalisasi sesi yang telah habis, lalu membersihkan snapshot.
- Sesi pause tidak dihitung habis sampai dilanjutkan.

### Batas QA
- Build CI perlu lulus sebelum APK Sprint 4 dinyatakan siap.
- Uji fisik wajib: tutup Activity, swipe app, matikan layar HP, reboot HP ketika sesi aktif, putus-sambung Wi-Fi TV, dan enam TV tersambung bersamaan.
- Force-stop dari Android Settings dapat menghentikan service dan mencegah boot receiver berjalan sampai aplikasi dibuka manual; jangan menyamakan force-stop dengan swipe Activity.
- Supabase sync dan penguatan autentikasi PIN tetap di luar cakupan Sprint 4.
