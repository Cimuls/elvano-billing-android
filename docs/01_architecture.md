# ELVANO STATION — Arsitektur Sistem Billing
**Dokumen:** STEP 1 / 01  
**Rental ID:** \`elvano_station\`  
**Status:** Architecture baseline  
**Target:** Flutter Phone + Flutter Android TV, satu domain dan satu codebase

## 1. Ringkasan arsitektur

Sistem dibangun sebagai Flutter monorepo dengan dua entry point yang menghasilkan dua aplikasi Android:

- \`main_admin.dart\`: aplikasi kasir/admin, orientasi portrait, interaksi sentuh, autentikasi email/password, PIN unlock lokal.
- \`main_tv.dart\`: aplikasi display Android TV, orientasi landscape, \`LEANBACK_LAUNCHER\`, navigasi D-pad, immersive display, dan wake-lock saat sesi aktif.

Kedua entry point menggunakan package/domain/data yang sama. Perbedaan perangkat ditempatkan pada composition root, konfigurasi platform, route, dan widget presentation. TV tidak menjadi sumber otoritatif transaksi. HP/admin berwenang membuat perubahan bisnis; TV menerima command dan mengirim acknowledgement, presence, serta alert.

Target seed awal adalah enam unit:
| Unit | Device ID | Konsol | Tarif/jam |
|---|---|---|---:|
| Station 01 | station_01 | PS3 | Rp5.000 |
| Station 02 | station_02 | PS4 | Rp7.000 |
| Station 03 | station_03 | PS4 | Rp7.000 |
| Station 04 | station_04 | PS3 | Rp5.000 |
| Station 05 | station_05 | STEAM_DECK | Rp7.000 |
| Station 06 | station_06 | STEAM_DECK | Rp7.000 |

Komposisi konsol di atas adalah seed operasional awal yang konkret dan dapat diubah OWNER sebelum produksi. Tarif disimpan dalam integer Rupiah, bukan floating point.

### 1.1 Target platform

**Phone/Admin**
- Android phone, portrait; layout adaptif untuk layar kecil.
- Login Firebase email/password; PIN hanya untuk unlock lokal setelah sesi Auth yang valid.
- Status koneksi, sinkronisasi, dan operasi tertunda terlihat jelas.
- Navigasi sentuh dan konfirmasi untuk tindakan destruktif (STOP, REFUND, reset pairing).

**TV/Display**
- Android TV landscape; deklarasi launcher Leanback melalui manifest flavor TV.
- D-pad: up/down/left/right/center/back; fokus selalu terlihat.
- Wake-lock aktif selama sesi berjalan dan dilepas saat standby sesuai kebijakan perangkat.
- Countdown, tagihan, dan status pembayaran tampil tanpa bergantung pada tick jaringan.
- Audio alert memakai aset lokal dan tunduk pada volume/mute perangkat.

## 2. Arsitektur berlapis

### 2.1 Presentation
- Admin: dashboard enam station, detail station, form sesi, pembayaran, riwayat, pairing, pengaturan.
- TV: standby/promo, active session HUD, warning 5m, warning 1m, time-up, offline/reconnect.
- Riverpod mengelola state UI, lifecycle listener, dan dependency injection.
- Widget tidak mengakses Firebase/Hive langsung; widget memanggil use case/provider.

### 2.2 Domain
Entitas dan aturan murni: User, Device, Session, Transaction, PaymentStatus, SessionStatus, Command, Alert, Pairing. Use case minimum: StartSession, ExtendSession, PauseSession, ResumeSession, StopSession, RecordPayment, PairTv, UnpairTv, DispatchCommand, AcknowledgeCommand, ReconcileOutbox, CalculateRemainingTime.

Domain bergantung pada interface repository dan \`TransportAdapter\`, bukan Firebase SDK.

### 2.3 Data
Implementasi repository untuk Firestore, RTDB, Firebase Auth, Hive, connectivity. Mapper mengubah DTO ke domain. Hive cache dan outbox tahan restart. Firebase server timestamp dipakai untuk audit; waktu lokal tidak menggantikan server timestamp permanen.

### 2.4 TransportAdapter

Kontrak konseptual:
- \`sendCommand(deviceId, command)\`
- \`watchCommands(deviceId)\`
- \`acknowledge(commandId, result)\`
- \`publishLiveState(deviceId, state)\`
- \`watchLiveState(deviceId)\`
- \`publishPresence(deviceId, presence)\`
- \`watchPresence(deviceId)\`
- \`publishAlert(rentalId, alert)\`
- \`watchAlerts(rentalId)\`

Adapter awal: Firebase RTDB TransportAdapter. Adapter masa depan: WebSocket LAN port 8080. Use case dan UI hanya mengenal interface tersebut. Firestore repository tetap menjadi penyimpanan permanen; adapter LAN hanya mempercepat distribusi command/state dan tidak boleh menjadi ledger permanen. Setiap adapter wajib mempertahankan commandId, idempotencyKey, sequence/version, ack semantics, dan validasi rental/device binding.

## 3. Justifikasi hybrid backend

| Layanan | Tanggung jawab | Alasan / batas |
|---|---|---|
| Firebase RTDB | command HP→TV, \`live_state\`, presence, \`onDisconnect()\`, alert TV→HP, pairing code sementara | Jalur realtime berpayload kecil. Target desain p95 HP→TV di bawah 200 ms pada LAN/internet sehat, bukan SLA Firebase yang dijamin. Uji pada jaringan produksi. |
| Cloud Firestore | source of truth permanen: users, devices, sessions, transactions; laporan harian/bulanan; metadata promo; offline persistence | Query terindeks, transaksi/batch, histori dan audit. Firestore offline cache membantu pembacaan dan write queue SDK, tetapi Hive outbox tetap menjadi antrean command bisnis yang eksplisit. |
| Firebase Auth | kasir email/password; TV Anonymous Auth | Identitas kasir terikat UID. TV anonymous UID menjadi identitas perangkat setelah pairing; akses dibatasi ke device yang bound. |
| Hive | cache lokal, konfigurasi perangkat, snapshot sesi terakhir, outbox, dedupe key | Tetap tersedia saat jaringan terputus; data lokal tidak dianggap telah tersimpan cloud sampai server mengonfirmasi. |

RTDB dan Firestore bukan dua source of truth yang bersaing: Firestore adalah ledger dan metadata permanen; RTDB adalah jalur distribusi state/command sementara.

## 4. Timer Anti-Delay — Zero-Tick-Sync

**Larangan:** tidak boleh menulis tick countdown per detik ke Firebase, Firestore, atau RTDB. Tick hanya untuk render lokal.

Waktu tersisa dihitung dari jam lokal yang dikoreksi offset server:

\`estimatedServerNow = deviceWallClockNow + serverTimeOffset\`

\`effectiveElapsed = max(0, estimatedServerNow - startedAt - totalPausedMs)\`

\`remainingMs = max(0, expectedEndAt - estimatedServerNow)\`

Formula `remainingMs = max(0, expectedEndAt - estimatedServerNow)` berlaku saat RUNNING. Saat PAUSED, sisa waktu dibekukan pada `max(0, expectedEndAt - pausedAt)`; jangan mengurangi `totalPausedMs` lagi karena `expectedEndAt` akan digeser saat resume. Dengan model timestamp epoch millisecond UTC, simpan `pausedAt`; pada RESUME hitung `pauseDuration = resumedAt - pausedAt`, lalu lakukan `expectedEndAt += pauseDuration`, `totalPausedMs += pauseDuration`, dan kosongkan `pausedAt`. Dengan konvensi ini, `effectiveElapsed = max(0, estimatedServerNow - startedAt - totalPausedMs)` dan `remainingMs = max(0, expectedEndAt - estimatedServerNow)` konsisten saat RUNNING.

\`serverTimeOffset\` diperoleh dari RTDB \`.info/serverTimeOffset\`. Offset diperbarui ketika koneksi pulih. Pada cold start offline, gunakan timestamp/snapshot terakhir dan monotonic clock selama proses hidup agar perubahan jam sistem tidak mengganggu countdown. Setelah restart offline, monotonic clock sebelumnya tidak tersedia; tampilkan indikator waktu estimasi/offline dan gunakan wall clock lokal sebagai estimasi sampai offset server diperbarui.

Saat START, server/admin menetapkan \`startedAt\` dan \`expectedEndAt\`. Saat EXTEND, admin append event dan memperbarui \`expectedEndAt\` secara atomik sesuai versi sesi. TV menghitung angka per frame/second lokal. Alert 5m/1m/time-up dipicu lokal satu kali per sessionId + threshold, disimpan dalam \`alertsTriggered\` lokal lalu dikirim sebagai alert event idempotent. Server/admin dapat melakukan rekonsiliasi alert agar notifikasi tidak hilang bila TV restart.

## 5. Diagram alur data dua arah

\`\`\`text
                 ELVANO STATION / rentalId
+----------------------------+       +----------------------------+
| HP ADMIN (Flutter Phone)   |       | ANDROID TV (Flutter TV)    |
| Presentation / Riverpod   |       | HUD / D-pad / Wake-lock    |
| Domain Use Cases           |       | Domain Timer / Command     |
| Repositories               |       | Repositories               |
| Hive Cache + Outbox        |       | Hive Snapshot + Inbox      |
+-------------+--------------+       +--------------+-------------+
              |                                     ^
              | Downlink                            | Uplink
              v                                     |
       +------+-------------------------------------+------+
       |                TransportAdapter                    |
       |        Firebase RTDB (initial adapter)             |
       +----------------------+-----------------------------+
                              |
             +----------------+------------------+
             |                                   |
       /commands/{deviceId}                /live_state/{deviceId}
       PENDING -> ACKED/FAILED             countdown snapshot/state
       START / EXTEND / PAUSE              status / payment / promo
       RESUME / STOP
       SET_PAYMENT_STATUS
       UPDATE_PROMO
       RESET_PAIRING
             |                                   ^
             v                                   |
       +-----+-----------------------------------+------+
       | Firebase RTDB: presence / alerts / pairing_codes|
       | onDisconnect presence; TV alert uplink           |
       +----------------------+---------------------------+
                              |
                   Cloud Firestore (durable)
             users / devices / sessions / transactions
                  audit log + daily/monthly reports
                              ^
                              |
                    Firebase Authentication
               Admin email/password; TV anonymous UID

Downlink: HP -> Hive pending outbox -> RTDB command -> TV inbox
          -> validate rental/device/version -> execute once
          -> ACK -> RTDB + Firestore reconciliation -> HP SYNCED

Uplink:   TV -> presence + live_state + alerts -> RTDB
          -> HP listeners -> local notification/dashboard
          -> durable alert/audit write where required
\`\`\`

### 5.1 Downlink HP → TV
- START: sessionId, deviceId, commandId, idempotencyKey, startedAt, expectedEndAt, durationMinutes, hourlyRateSnapshot, totalBill, paymentStatus, version.
- EXTEND: sessionId, extensionId/transactionId, addedMinutes, amount, newExpectedEndAt, version.
- PAUSE: sessionId, pausedAt, version.
- RESUME: sessionId, resumedAt, newExpectedEndAt, totalPausedMs, version.
- STOP: sessionId, stoppedAt, reason, version.
- SET_PAYMENT_STATUS: sessionId, paidAmount, totalBill, paymentStatus, version.
- UPDATE_PROMO: promoBannerText, promoVersion, updatedAt.
- RESET_PAIRING: target deviceId, resetNonce, issuedBy, issuedAt.

### 5.2 Uplink TV → HP
- presence: online/offline, lastSeenAt, appVersion, tvUid, activeSessionId.
- lastAckCommandId: command terakhir yang telah diproses.
- WARN_5M, WARN_1M, TIME_UP: alert event dengan sessionId, deviceId, eventId, triggeredAt.
- TV_OFFLINE: disimpulkan dari RTDB \`onDisconnect()\` presence dan heartbeat timeout; bukan mengandalkan TV yang mati untuk mengirim pesan.

## 6. Pairing HP ↔ TV

1. TV melakukan Firebase Anonymous Auth dan memperoleh UID.
2. TV meminta pairing code melalui fungsi backend tepercaya (Cloud Function/endpoint terautentikasi) yang membuat kode acak 6 karakter dari alfabet \`ABCDEFGHJKLMNPQRSTUVWXYZ23456789\`. Karakter ambigu O/0/I/1 tidak digunakan. Kode memiliki TTL 5 menit, status UNUSED, rentalId, tvUid, createdAt, expiresAt.
3. TV menampilkan kode dan QR JSON persis: \`{"v":1,"code":"ABC234","rentalId":"elvano_station"}\`. Contoh kode bersifat ilustratif; kode aktif harus dibuat kriptografis acak.
4. Kasir login, memilih Station, lalu memasukkan kode atau scan QR.
5. Backend memvalidasi role, rentalId, TTL, status UNUSED, dan UID. Dalam transaksi atomik, backend mengubah device \`boundTvUid\` ke UID TV, menandai kode USED, mencatat pairedAt/pairedBy, dan membuat binding.
6. Setelah sukses, hapus node pairing code sekali pakai atau pindahkan metadata minimal ke audit; jangan menyimpan kode aktif di device.
7. TV membaca binding dan hanya subscribe ke node device miliknya. Pairing code tidak pernah memberi hak baca global.

Unpair: OWNER (atau kebijakan OWNER yang memberi hak CASHIER) menjalankan unpair; backend menghapus boundTvUid, mencabut akses RTDB, mengirim RESET_PAIRING bila TV online, dan menulis audit. Reset pairing harus memakai nonce/command unik, bukan hanya menghapus UI. Kode kedaluwarsa, sudah dipakai, atau beda rentalId ditolak.

## 7. Offline-first dan auto-sync

### 7.1 Local-write first
Setiap operasi bisnis membentuk event lokal dengan UUID v4 \`localIdempotencyKey\`, disimpan di Hive sebelum dianggap diterima UI. Status sinkronisasi:
- PENDING: tersimpan lokal, belum dikonfirmasi server.
- SYNCED: server mengakui operasi dan dokumen permanen.
- FAILED: validasi permanen gagal; tampilkan alasan dan sediakan tindakan koreksi/retry yang aman.

Jangan menyamakan PENDING dengan pembayaran lunas. Receipt lokal diberi label belum tersinkron.

### 7.2 Outbox FIFO
Outbox berurutan per device/session. Setiap item berisi localIdempotencyKey, aggregateId, operationType, payload, createdAt, retryCount, nextAttemptAt, status. Kirim satu operasi pada satu waktu per aggregate. Server menegakkan idempotensi melalui dokumen dedupe \`/idempotency/{key}\` atau pencarian transaksi berdasarkan key di transaksi Firestore; transaksi dan perubahan session dilakukan atomik. Pengulangan key yang sama mengembalikan hasil sebelumnya, bukan menambah charge kedua.

Deteksi koneksi memakai \`connectivity_plus\` untuk perubahan jaringan dan RTDB \`.info/connected\` untuk konektivitas ke RTDB. Wi-Fi/mobile connected tidak membuktikan internet/backend tersedia. Retry exponential backoff: 2s, 5s, 15s, 30s, kemudian 30s dengan jitter sampai berhasil; reset counter setelah sukses. Jangan retry validasi permanen tanpa perubahan payload.

### 7.3 Skenario offline
- **Internet putus saat sesi aktif di TV:** timer lokal tetap berjalan dari snapshot terakhir. TV menampilkan indikator OFFLINE. Tidak ada tick write. Alert lokal tetap berbunyi satu kali. Saat reconnect, kirim presence, lastAckCommandId, state dan alert yang tertunda. Admin tidak boleh mengklaim perubahan cloud telah diterima.
- **Internet putus saat kasir input/extend/bayar:** operasi masuk Hive outbox dan diberi PENDING. UI menampilkan nominal sebagai draft lokal. Untuk mencegah dua kasir membuat perubahan berlawanan, operasi sensitif (START/EXTEND/SETTLEMENT/REFUND) tidak boleh dianggap final sebelum server mengunci versi sesi dan mengakui idempotency key. Mode offline hanya boleh mengizinkan satu admin writer yang ditetapkan lokal; jika multi-admin tidak dapat dibuktikan eksklusif, blokir transaksi finansial offline atau tandai sebagai provisional dan wajib rekonsiliasi OWNER.
- **App/TV restart atau mati listrik:** Hive memulihkan outbox dan snapshot. TV memuat session snapshot terakhir, mengoreksi server offset saat online, lalu menghitung ulang. Presence akan offline melalui onDisconnect atau TTL heartbeat. Jika perangkat mati ketika sesi aktif, waktu tetap berlalu berdasarkan expectedEndAt; jangan menggeser end time hanya karena app mati. Kasir dapat melihat status lastSeen dan menyelesaikan sesi.
- **Admin restart:** replay outbox FIFO dengan idempotency key yang sama; jangan buat UUID baru saat retry.
- **Firestore offline persistence:** dipakai sebagai cache/query offline tambahan, bukan pengganti Hive command journal.

### 7.4 Konflik dan otoritas
EXTEND dan Transaction append-only. Dua extension bersamaan memakai transaksi server dengan expected \`version\`; hanya satu commit versi yang cocok. Operasi kedua membaca ulang sesi dan menghitung ulang end time sebelum retry dengan persetujuan aturan bisnis. Transaction tidak diubah/hapus; koreksi dilakukan REFUND/VOID dengan audit.

Metadata ringan seperti promoBannerText memakai Last-Write-Wins berdasarkan \`updatedAt\` server dan \`version\`; versi lebih tinggi menang. Untuk sesi, hindari LWW: gunakan state transition tervalidasi, version compare-and-set, dan server transaction.

| Data/aksi | Otoritas | TV boleh |
|---|---|---|
| User, role, PIN hash | OWNER/Admin backend | Tidak |
| Device, tarif, pairing | OWNER/Admin backend | Baca subset device terikat |
| START/EXTEND/PAUSE/RESUME/STOP | Admin/kasir terotorisasi + backend validasi | Eksekusi command; tidak membuat transaksi |
| Transaction/payment ledger | Admin + backend | Baca status ringkas saja |
| Countdown render | TV dari snapshot sesi | Hitung lokal; tidak menulis tick |
| Presence/lastSeen | TV RTDB presence | Tulis hanya UID terikat |
| Alerts | TV menghasilkan event; backend memvalidasi | Buat alert untuk device terikat |
| Promo | Admin/OWNER | Baca dan render |

**Batasan jujur:** ketika internet mati total, sistem tidak dapat menjamin sinkronisasi dua arah, otorisasi server terkini, atau konsistensi multi-kasir. Timer lokal tetap berjalan; operasi lokal dapat diantrekan, tetapi bukan bukti commit cloud. Sinkronisasi akan terjadi setelah koneksi pulih dan konflik diselesaikan.

## 8. Security, audit, dan operasional

- Firebase Security Rules default-deny; validasi role dan rentalId pada setiap path.
- PIN tidak disimpan plaintext. Hash salted SHA-256 disimpan sebagai salt + digest; SHA-256 cepat bukan KDF ideal untuk PIN. Untuk produksi, gunakan PBKDF2/scrypt/Argon2id melalui implementasi yang sesuai platform, rate limit, lockout bertahap, dan salt acak per user. Bila kontrak mengharuskan salted SHA-256, tambahkan pepper yang tidak disimpan di Firestore dan batasi percobaan; rencanakan migrasi ke KDF lambat.
- TV anonymous UID hanya memperoleh hak untuk device yang bound; pairing dan perubahan binding dilakukan backend tepercaya.
- Timestamp audit server-side; simpan actorUid, commandId, idempotencyKey, version.
- Jangan menyimpan data kartu/credential QRIS; paymentMethod hanya mencatat kanal pembayaran. QRIS provider/reference dapat ditambahkan kemudian dengan data non-rahasia.
- Gunakan App Check bila kompatibel dengan target Android TV; monitor crash, outbox age, command ack latency, dan offline duration.

## 9. Checklist acceptance STEP 1

- [ ] Dua entry point terdefinisi: admin phone portrait dan TV landscape/Leanback.
- [ ] Domain tidak mengimpor Firebase, Hive, atau widget Flutter.
- [ ] Semua akses transport melewati TransportAdapter.
- [ ] Firestore ditetapkan sebagai ledger permanen; RTDB hanya realtime ephemeral.
- [ ] Rumus timer dan konvensi pause/resume ditetapkan; tidak ada tick write.
- [ ] Command downlink dan uplink mempunyai commandId/eventId dan idempotensi.
- [ ] Pairing enam karakter, alfabet tanpa karakter ambigu, TTL 300 detik, dan single-use.
- [ ] Pairing atomik memvalidasi rentalId dan boundTvUid.
- [ ] Hive outbox FIFO memiliki UUID v4 stabil selama retry.
- [ ] Server mencegah double charge melalui idempotency key dan transaksi atomik.
- [ ] EXTEND/Transaction append-only; konflik session memakai version compare-and-set.
- [ ] Status PENDING/SYNCED/FAILED terlihat dan tidak menyamarkan pembayaran.
- [ ] TV tetap countdown saat internet terputus dan tidak menulis tick.
- [ ] Reboot/power-loss recovery memakai snapshot + expectedEndAt.
- [ ] Security Rules membatasi TV ke device yang terikat.
- [ ] Acceptance test mengukur p95 command latency target <200 ms pada jaringan uji yang ditentukan, tanpa menyatakan SLA universal.
- [ ] Palette, typography, HUD geometry, dan mascot state dipetakan ke design token JSON.
- [ ] Enam unit dan tarif seed cocok dengan kontrak data dan file design tokens.

**Gate:** STEP 2 boleh dimulai setelah dokumen ini dan kontrak data/design tokens disetujui. Tidak ada implementasi Dart/Flutter pada STEP 1.
