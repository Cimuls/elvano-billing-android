# ELVANO STATION — Data Contract
**Dokumen:** STEP 1 / 02  
**Rental ID:** \`elvano_station\`  
**Konvensi:** Firestore permanen; RTDB sementara/realtime; waktu UTC epoch milliseconds pada payload aplikasi kecuali field audit server timestamp.

## 1. Konvensi umum

- Semua nilai uang adalah integer Rupiah (IDR), tidak menggunakan float.
- ID dokumen dibuat UUID/ULID; deviceId seed adalah \`station_01\` sampai \`station_06\`.
- \`rentalId\` wajib ada pada setiap dokumen tenant-scoped.
- Timestamp bisnis menggunakan UTC; \`createdAt\`, \`updatedAt\`, dan audit commit menggunakan server timestamp.
- Nullable ditulis \`null\`; field opsional yang belum ada tidak boleh diisi string kosong.
- Firestore tidak menyediakan unique constraint umum. Idempotency ditegakkan dengan dokumen dedupe yang ditulis atomik bersama perubahan transaksi/session.
- Enum disimpan uppercase agar konsisten.

## 2. Entitas Firestore

### 2.1 User — \`/users/{uid}\`

| Field | Tipe | Wajib | Default/null | Definisi |
|---|---|---:|---|---|
| uid | string | Ya | UID Auth | Sama dengan document ID |
| rentalId | string | Ya | \`elvano_station\` | Tenant |
| displayName | string | Ya | — | Nama tampilan |
| email | string | Ya | — | Email Auth |
| role | string enum | Ya | \`CASHIER\` | \`OWNER\` / \`CASHIER\` |
| pinSalt | string | Ya bila PIN aktif | null | Salt acak per user, base64 |
| pinHash | string | Ya bila PIN aktif | null | Digest salted SHA-256; bukan plaintext |
| pinHashAlgorithm | string | Ya bila PIN aktif | \`SHA-256\` | Versi algoritma |
| isActive | boolean | Ya | true | Akses aktif |
| createdAt | timestamp | Ya | server | Audit |
| updatedAt | timestamp | Ya | server | Audit |
| lastLoginAt | timestamp | Tidak | null | Login terakhir |

Indeks: \`rentalId ASC, role ASC, isActive ASC\`; \`rentalId ASC, displayName ASC\`. Email unik dikelola Firebase Auth, bukan query Firestore. PIN wajib dilindungi rate-limit/lockout; salted SHA-256 bukan KDF ideal untuk PIN pendek. Produksi disarankan migrasi ke PBKDF2/scrypt/Argon2id.

Contoh:
\`\`\`json
{
  "uid": "auth_uid_owner_01",
  "rentalId": "elvano_station",
  "displayName": "Owner Elvano",
  "email": "owner@elvanostation.id",
  "role": "OWNER",
  "pinSalt": "b64-random-salt",
  "pinHash": "sha256-hex-digest",
  "pinHashAlgorithm": "SHA-256",
  "isActive": true,
  "createdAt": "SERVER_TIMESTAMP",
  "updatedAt": "SERVER_TIMESTAMP",
  "lastLoginAt": null
}
\`\`\`

### 2.2 Device — \`/devices/{deviceId}\`

| Field | Tipe | Wajib | Default/null | Definisi |
|---|---|---:|---|---|
| deviceId | string | Ya | document ID | station_01..station_06 |
| rentalId | string | Ya | elvano_station | Tenant |
| stationNumber | integer | Ya | 1..6 | Nomor unit |
| displayName | string | Ya | Station NN | Label UI |
| consoleType | string enum | Ya | PS3/PS4/STEAM_DECK | Jenis konsol |
| hourlyRate | integer | Ya | sesuai seed | Rupiah/jam |
| currency | string | Ya | IDR | Mata uang |
| boundTvUid | string | Tidak | null | Firebase anonymous UID TV |
| pairingStatus | string enum | Ya | UNPAIRED | UNPAIRED/PAIRED |
| promoBannerText | string | Ya | promo default | Maksimum 120 karakter |
| isEnabled | boolean | Ya | true | Unit dapat dipakai |
| createdAt | timestamp | Ya | server | Audit |
| updatedAt | timestamp | Ya | server | Audit |
| version | integer | Ya | 1 | Optimistic concurrency |

Indeks: \`rentalId ASC, stationNumber ASC\`; \`rentalId ASC, isEnabled ASC, stationNumber ASC\`; \`rentalId ASC, consoleType ASC\`. Jangan query semua device lintas tenant.

Seed awal:
\`\`\`json
[
  {"deviceId":"station_01","rentalId":"elvano_station","stationNumber":1,"displayName":"Station 01","consoleType":"PS3","hourlyRate":5000,"currency":"IDR","boundTvUid":null,"pairingStatus":"UNPAIRED","promoBannerText":"WELCOME TO ELVANO STATION","isEnabled":true,"version":1},
  {"deviceId":"station_02","rentalId":"elvano_station","stationNumber":2,"displayName":"Station 02","consoleType":"PS4","hourlyRate":7000,"currency":"IDR","boundTvUid":null,"pairingStatus":"UNPAIRED","promoBannerText":"PLAY MORE. WIN MORE.","isEnabled":true,"version":1},
  {"deviceId":"station_03","rentalId":"elvano_station","stationNumber":3,"displayName":"Station 03","consoleType":"PS4","hourlyRate":7000,"currency":"IDR","boundTvUid":null,"pairingStatus":"UNPAIRED","promoBannerText":"WELCOME TO ELVANO STATION","isEnabled":true,"version":1},
  {"deviceId":"station_04","rentalId":"elvano_station","stationNumber":4,"displayName":"Station 04","consoleType":"PS3","hourlyRate":5000,"currency":"IDR","boundTvUid":null,"pairingStatus":"UNPAIRED","promoBannerText":"WELCOME TO ELVANO STATION","isEnabled":true,"version":1},
  {"deviceId":"station_05","rentalId":"elvano_station","stationNumber":5,"displayName":"Station 05","consoleType":"STEAM_DECK","hourlyRate":7000,"currency":"IDR","boundTvUid":null,"pairingStatus":"UNPAIRED","promoBannerText":"WELCOME TO ELVANO STATION","isEnabled":true,"version":1},
  {"deviceId":"station_06","rentalId":"elvano_station","stationNumber":6,"displayName":"Station 06","consoleType":"STEAM_DECK","hourlyRate":7000,"currency":"IDR","boundTvUid":null,"pairingStatus":"UNPAIRED","promoBannerText":"WELCOME TO ELVANO STATION","isEnabled":true,"version":1}
]
\`\`\`

### 2.3 Session — \`/sessions/{sessionId}\`

Status enum: \`RUNNING\`, \`PAUSED\`, \`STOPPED\`, \`EXPIRED\`, \`CANCELLED\`. Payment status: \`UNPAID\`, \`PARTIAL\`, \`PAID\`.

| Field | Tipe | Wajib | Default/null | Definisi |
|---|---|---:|---|---|
| sessionId | string | Ya | document ID | UUID |
| rentalId | string | Ya | elvano_station | Tenant |
| deviceId | string | Ya | — | Station |
| deviceNameSnapshot | string | Ya | — | Nama saat sesi dibuat |
| consoleTypeSnapshot | string enum | Ya | — | Tipe konsol saat mulai |
| cashierUid | string | Ya | — | Actor pembuat |
| status | string enum | Ya | RUNNING | Status lifecycle |
| hourlyRateSnapshot | integer | Ya | tarif saat START | Harga dikunci saat sesi |
| durationMinutes | integer | Ya | >0 | Total menit yang dibeli termasuk extension |
| startedAt | integer | Ya | UTC epoch ms | Waktu mulai |
| expectedEndAt | integer | Ya | UTC epoch ms | Batas akhir efektif terkini |
| pausedAt | integer | Tidak | null | Epoch ms saat pause |
| totalPausedMs | integer | Ya | 0 | Akumulasi durasi pause |
| stoppedAt | integer | Tidak | null | Epoch ms stop |
| totalBill | integer | Ya | 0 | Total tagihan Rupiah |
| paidAmount | integer | Ya | 0 | Total pembayaran valid dikurangi refund valid |
| paymentStatus | string enum | Ya | UNPAID | UNPAID/PARTIAL/PAID |
| alertsTriggered | array<string> | Ya | [] | WARN_5M/WARN_1M/TIME_UP |
| version | integer | Ya | 1 | Increment setiap perubahan lifecycle |
| syncStatus | string enum | Ya | SYNCED | PENDING/SYNCED/FAILED; status sinkronisasi lokal/server |
| createdAt | timestamp | Ya | server | Audit |
| updatedAt | timestamp | Ya | server | Audit |

Aturan: \`hourlyRateSnapshot\` tidak berubah ketika tarif device berubah. \`durationMinutes\` bertambah hanya lewat EXTEND event yang committed. \`totalBill\` dihitung dari menit dan snapshot rate dengan aturan pembulatan yang ditetapkan bisnis; default tarif prorata per menit: \`ceil(hourlyRateSnapshot * durationMinutes / 60)\` untuk menghindari undercharge. Untuk durasi jam bulat, hasil tepat. \`paidAmount\` berasal dari ledger, bukan input bebas. \`paymentStatus\` dihitung: 0=UNPAID, 0<paidAmount<totalBill=PARTIAL, paidAmount>=totalBill=PAID. STOP tidak otomatis berarti PAID.

Indeks: \`rentalId ASC, deviceId ASC, status ASC\`; \`rentalId ASC, startedAt DESC\`; \`rentalId ASC, status ASC, expectedEndAt ASC\`; \`rentalId ASC, createdAt DESC\`. Laporan harian menggunakan rentang startedAt/createdAt dengan timezone bisnis yang dikonfigurasi, lalu agregasi berdasarkan hari lokal.

Contoh:
\`\`\`json
{
  "sessionId":"sess_20261228_station02_001",
  "rentalId":"elvano_station",
  "deviceId":"station_02",
  "deviceNameSnapshot":"Station 02",
  "consoleTypeSnapshot":"PS4",
  "cashierUid":"auth_uid_cashier_01",
  "status":"RUNNING",
  "hourlyRateSnapshot":7000,
  "durationMinutes":180,
  "startedAt":1798416000000,
  "expectedEndAt":1798426800000,
  "pausedAt":null,
  "totalPausedMs":0,
  "stoppedAt":null,
  "totalBill":21000,
  "paidAmount":21000,
  "paymentStatus":"PAID",
  "alertsTriggered":[],
  "version":2,
  "syncStatus":"SYNCED",
  "createdAt":"SERVER_TIMESTAMP",
  "updatedAt":"SERVER_TIMESTAMP"
}
\`\`\`

### 2.4 Transaction — \`/transactions/{txId}\`

Ledger append-only. Dokumen yang sudah committed tidak diedit atau dihapus. Koreksi memakai transaksi baru REFUND atau status VOID hanya jika transaksi belum settled sesuai aturan audit. Type: \`INITIAL\`, \`EXTEND\`, \`SETTLEMENT\`, \`REFUND\`. Payment method: \`CASH\`, \`TRANSFER\`, \`QRIS\`. Status: \`PAID\`, \`VOID\`.

| Field | Tipe | Wajib | Default/null | Definisi |
|---|---|---:|---|---|
| txId | string | Ya | document ID | UUID |
| rentalId | string | Ya | elvano_station | Tenant |
| sessionId | string | Ya | — | Sesi terkait |
| deviceId | string | Ya | — | Station |
| localIdempotencyKey | string | Ya | UUID v4 | Anti duplikasi |
| type | string enum | Ya | — | INITIAL/EXTEND/SETTLEMENT/REFUND |
| addedMinutes | integer | Ya | 0 | Menit tambahan; INITIAL juga berisi durasi awal |
| amount | integer | Ya | >=0 | Nilai Rupiah; REFUND dicatat sebagai nilai refund positif |
| paymentMethod | string enum | Ya | — | CASH/TRANSFER/QRIS |
| status | string enum | Ya | PAID | PAID/VOID |
| actorUid | string | Ya | — | Kasir |
| reference | string | Tidak | null | Referensi non-rahasia transfer/QRIS |
| relatedTxId | string | Tidak | null | Transaksi asal untuk REFUND |
| createdAt | timestamp | Ya | server | Waktu commit |
| note | string | Tidak | null | Catatan audit |

Indeks: \`rentalId ASC, createdAt DESC\`; \`rentalId ASC, sessionId ASC, createdAt ASC\`; \`rentalId ASC, type ASC, createdAt DESC\`; \`rentalId ASC, localIdempotencyKey ASC\` (dedupe tetap wajib memakai dokumen idempotency deterministik/transaction, bukan mengandalkan indeks sebagai unique constraint).

Contoh:
\`\`\`json
{
  "txId":"tx_initial_001",
  "rentalId":"elvano_station",
  "sessionId":"sess_20261228_station02_001",
  "deviceId":"station_02",
  "localIdempotencyKey":"8e6b4b18-8d25-4c57-9c62-0d9c3b8e0001",
  "type":"INITIAL",
  "addedMinutes":120,
  "amount":14000,
  "paymentMethod":"CASH",
  "status":"PAID",
  "actorUid":"auth_uid_cashier_01",
  "reference":null,
  "relatedTxId":null,
  "createdAt":"SERVER_TIMESTAMP",
  "note":"Pembayaran awal 2 jam"
}
\`\`\`

## 3. Kontrak Firebase RTDB

Semua node di bawah tenant-scoped secara logis; path ditetapkan sesuai permintaan. Rules harus memvalidasi rentalId dan UID terikat. Timestamp payload adalah epoch ms.

### 3.1 \`/pairing_codes/{code}\`

\`\`\`json
{
  "v": 1,
  "rentalId": "elvano_station",
  "tvUid": "firebase_anonymous_uid",
  "deviceId": null,
  "status": "UNUSED",
  "createdAt": 1798416000000,
  "expiresAt": 1798416300000,
  "usedAt": null,
  "boundTvUid": null
}
\`\`\`
Status: UNUSED/USED/EXPIRED. TTL 300000 ms. Node dibuat dan dikonsumsi oleh backend tepercaya; client tidak boleh mengubah status sendiri. Setelah USED/EXPIRED, hapus node aktif dan pertahankan audit minimal bila dibutuhkan.

### 3.2 \`/commands/{deviceId}/{commandId}\`

\`\`\`json
{
  "commandId": "cmd_01J...",
  "rentalId": "elvano_station",
  "deviceId": "station_02",
  "sessionId": "sess_20261228_station02_001",
  "type": "START",
  "status": "PENDING",
  "idempotencyKey": "8e6b4b18-8d25-4c57-9c62-0d9c3b8e0001",
  "issuedAt": 1798416000000,
  "expiresAt": 1798426800000,
  "issuedBy": "auth_uid_cashier_01",
  "expectedVersion": 0,
  "payload": {
    "startedAt": 1798416000000,
    "expectedEndAt": 1798423200000,
    "durationMinutes": 120,
    "hourlyRateSnapshot": 7000,
    "totalBill": 14000,
    "paidAmount": 14000,
    "paymentStatus": "PAID"
  },
  "ackAt": null,
  "ackByTvUid": null,
  "errorCode": null
}
\`\`\`
Status PENDING/ACKED/FAILED. Type: START/EXTEND/PAUSE/RESUME/STOP/SET_PAYMENT_STATUS/UPDATE_PROMO/RESET_PAIRING. TV hanya meng-ACK command yang deviceId dan UID-nya cocok. Command memiliki expiry; command lifecycle sensitif yang expired tidak boleh dieksekusi terlambat. Backend membuat command dan mengatur status awal. TV mengirim ack dengan hasil; server memvalidasi.

### 3.3 \`/live_state/{deviceId}\`

\`\`\`json
{
  "rentalId": "elvano_station",
  "deviceId": "station_02",
  "tvUid": "firebase_anonymous_uid",
  "connectionState": "ONLINE",
  "sessionId": "sess_20261228_station02_001",
  "sessionStatus": "RUNNING",
  "startedAt": 1798416000000,
  "expectedEndAt": 1798426800000,
  "totalPausedMs": 0,
  "hourlyRateSnapshot": 7000,
  "durationMinutes": 180,
  "totalBill": 21000,
  "paidAmount": 21000,
  "paymentStatus": "PAID",
  "promoBannerText": "PLAY MORE. WIN MORE.",
  "version": 2,
  "lastAckCommandId": "cmd_extend_001",
  "updatedAt": 1798419600000
}
\`\`\`
Live state adalah snapshot ringkas, bukan ledger. Dilarang menulis remainingSeconds per detik. TV boleh publish saat transisi/ack/reconnect saja. HP dapat membaca status dan menampilkan nilai timer yang dihitung lokal.

### 3.4 \`/presence/{deviceId}\`

\`\`\`json
{
  "rentalId": "elvano_station",
  "tvUid": "firebase_anonymous_uid",
  "state": "ONLINE",
  "connectedAt": 1798415900000,
  "lastSeenAt": 1798416000000,
  "appVersion": "1.0.0",
  "activeSessionId": "sess_20261228_station02_001"
}
\`\`\`
State ONLINE/OFFLINE. Saat connect, tulis ONLINE dan pasang \`onDisconnect().update({state:"OFFLINE", lastSeenAt: serverTimestamp})\` dengan konfigurasi yang didukung RTDB. Heartbeat berkala hanya untuk presence (mis. 30 detik), bukan countdown. Tentukan stale timeout 90 detik untuk fallback jika onDisconnect tidak terkirim.

### 3.5 \`/alerts/{rentalId}/{alertId}\`

\`\`\`json
{
  "alertId": "alert_sess_station02_warn5m",
  "rentalId": "elvano_station",
  "deviceId": "station_02",
  "sessionId": "sess_20261228_station02_001",
  "type": "WARN_5M",
  "triggeredAt": 1798426500000,
  "sourceTvUid": "firebase_anonymous_uid",
  "status": "NEW",
  "message": "Station 02 tersisa 5 menit"
}
\`\`\`
Type WARN_5M/WARN_1M/TIME_UP/TV_OFFLINE. Status NEW/SEEN/ACKNOWLEDGED. alertId deterministik dari sessionId + type agar retry tidak menghasilkan alert ganda. TV_OFFLINE biasanya dibuat backend/HP setelah presence berubah atau timeout, bukan oleh TV yang sudah offline.

## 4. Skenario end-to-end: Station 02 PS4, 2 jam + extend 1 jam

Waktu contoh memakai epoch millisecond ilustratif; server harus memasok nilai aktual. Tarif snapshot Rp7.000/jam.

### 4.1 START dan pembayaran awal CASH
Command START memulai sesi dua jam. Total awal Rp14.000 dan dibayar CASH.

\`\`\`json
{
  "session": {
    "sessionId": "sess_20261228_station02_001",
    "rentalId": "elvano_station",
    "deviceId": "station_02",
    "deviceNameSnapshot": "Station 02",
    "consoleTypeSnapshot": "PS4",
    "cashierUid": "auth_uid_cashier_01",
    "status": "RUNNING",
    "hourlyRateSnapshot": 7000,
    "durationMinutes": 120,
    "startedAt": 1798416000000,
    "expectedEndAt": 1798423200000,
    "pausedAt": null,
    "totalPausedMs": 0,
    "stoppedAt": null,
    "totalBill": 14000,
    "paidAmount": 14000,
    "paymentStatus": "PAID",
    "alertsTriggered": [],
    "version": 1,
    "syncStatus": "SYNCED",
    "createdAt": "SERVER_TIMESTAMP",
    "updatedAt": "SERVER_TIMESTAMP"
  },
  "transaction": {
    "txId": "tx_initial_001",
    "rentalId": "elvano_station",
    "sessionId": "sess_20261228_station02_001",
    "deviceId": "station_02",
    "localIdempotencyKey": "8e6b4b18-8d25-4c57-9c62-0d9c3b8e0001",
    "type": "INITIAL",
    "addedMinutes": 120,
    "amount": 14000,
    "paymentMethod": "CASH",
    "status": "PAID",
    "actorUid": "auth_uid_cashier_01",
    "reference": null,
    "relatedTxId": null,
    "createdAt": "SERVER_TIMESTAMP",
    "note": "Pembayaran awal 2 jam"
  },
  "command": {
    "commandId": "cmd_start_001",
    "rentalId": "elvano_station",
    "deviceId": "station_02",
    "sessionId": "sess_20261228_station02_001",
    "type": "START",
    "status": "PENDING",
    "idempotencyKey": "8e6b4b18-8d25-4c57-9c62-0d9c3b8e0001",
    "issuedAt": 1798416000000,
    "expectedVersion": 0,
    "payload": {
      "startedAt": 1798416000000,
      "expectedEndAt": 1798423200000,
      "durationMinutes": 120,
      "hourlyRateSnapshot": 7000,
      "totalBill": 14000,
      "paidAmount": 14000,
      "paymentStatus": "PAID"
    }
  },
  "live_state": {
    "rentalId": "elvano_station",
    "deviceId": "station_02",
    "sessionId": "sess_20261228_station02_001",
    "sessionStatus": "RUNNING",
    "startedAt": 1798416000000,
    "expectedEndAt": 1798423200000,
    "totalPausedMs": 0,
    "hourlyRateSnapshot": 7000,
    "durationMinutes": 120,
    "totalBill": 14000,
    "paidAmount": 14000,
    "paymentStatus": "PAID",
    "version": 1,
    "lastAckCommandId": "cmd_start_001",
    "updatedAt": 1798416000000
  }
}
\`\`\`

### 4.2 EXTEND satu jam dan pembayaran QRIS
Extension menambah 60 menit dan Rp7.000. End time bergeser 3.600.000 ms; transaction baru, bukan mengedit INITIAL. Total sesi Rp21.000, paid Rp21.000.

\`\`\`json
{
  "sessionPatchAfterCommit": {
    "sessionId": "sess_20261228_station02_001",
    "durationMinutes": 180,
    "expectedEndAt": 1798426800000,
    "totalBill": 21000,
    "paidAmount": 21000,
    "paymentStatus": "PAID",
    "version": 2,
    "updatedAt": "SERVER_TIMESTAMP"
  },
  "transaction": {
    "txId": "tx_extend_001",
    "rentalId": "elvano_station",
    "sessionId": "sess_20261228_station02_001",
    "deviceId": "station_02",
    "localIdempotencyKey": "8e6b4b18-8d25-4c57-9c62-0d9c3b8e0002",
    "type": "EXTEND",
    "addedMinutes": 60,
    "amount": 7000,
    "paymentMethod": "QRIS",
    "status": "PAID",
    "actorUid": "auth_uid_cashier_01",
    "reference": "QRIS-REF-20261228-0002",
    "relatedTxId": null,
    "createdAt": "SERVER_TIMESTAMP",
    "note": "Perpanjangan 1 jam"
  },
  "command": {
    "commandId": "cmd_extend_001",
    "rentalId": "elvano_station",
    "deviceId": "station_02",
    "sessionId": "sess_20261228_station02_001",
    "type": "EXTEND",
    "status": "PENDING",
    "idempotencyKey": "8e6b4b18-8d25-4c57-9c62-0d9c3b8e0002",
    "issuedAt": 1798419600000,
    "expectedVersion": 1,
    "payload": {
      "addedMinutes": 60,
      "amount": 7000,
      "newExpectedEndAt": 1798426800000,
      "durationMinutes": 180,
      "totalBill": 21000,
      "paidAmount": 21000,
      "paymentStatus": "PAID",
      "version": 2
    }
  },
  "live_state": {
    "rentalId": "elvano_station",
    "deviceId": "station_02",
    "sessionId": "sess_20261228_station02_001",
    "sessionStatus": "RUNNING",
    "startedAt": 1798416000000,
    "expectedEndAt": 1798426800000,
    "totalPausedMs": 0,
    "hourlyRateSnapshot": 7000,
    "durationMinutes": 180,
    "totalBill": 21000,
    "paidAmount": 21000,
    "paymentStatus": "PAID",
    "version": 2,
    "lastAckCommandId": "cmd_extend_001",
    "updatedAt": 1798419600000
  }
}
\`\`\`

**Konsistensi:** INITIAL dan EXTEND masing-masing memiliki idempotency key berbeda; retry untuk event yang sama wajib menggunakan key yang sama. Server menulis transaction + session aggregate + dedupe record dalam satu Firestore transaction. Command RTDB dibuat setelah commit durable, atau lewat transactional outbox server agar command tidak hilang jika proses berhenti di antara dua layanan. RTDB dan Firestore tidak mendukung satu transaksi atomik lintas layanan.

## 5. Otorisasi tingkat tinggi

| Path | OWNER | CASHIER | TV paired | TV belum paired |
|---|---|---|---|---|
| \`/users/{uid}\` | Read/write user dalam rental; perubahan role dibatasi OWNER | Read profil sendiri | Deny | Deny |
| \`/devices/{deviceId}\` Firestore | Read/write | Read; update operasional terbatas melalui backend | Read subset device terikat | Deny |
| \`/sessions/{sessionId}\` | Read/write via use case/backend | Read dan create/update via use case sesuai role | Read subset untuk device terikat | Deny |
| \`/transactions/{txId}\` | Read; append refund/void via backend | Read; append transaksi sah via backend | Read payment summary saja | Deny |
| \`/pairing_codes/{code}\` RTDB | Minta/consume via backend | Minta/consume via backend jika diberi izin | Create code sendiri via backend; read code sendiri terbatas | Hanya proses pairing awal terbatas |
| \`/commands/{deviceId}/{commandId}\` | Create via backend | Create command bisnis via backend | Read command milik device; ACK command yang diterima | Deny |
| \`/live_state/{deviceId}\` | Read | Read | Read/write state milik device sendiri | Deny |
| \`/presence/{deviceId}\` | Read | Read | Write presence milik device sendiri | Write hanya tahap koneksi/pairing terbatas |
| \`/alerts/{rentalId}/{alertId}\` | Read/ack | Read/ack | Create alert device sendiri | Deny |
| \`/idempotency/{key}\` | Backend only | Backend only | Deny | Deny |

Security Rules bukan satu-satunya validasi: operasi yang menyentuh ledger, pairing, role, tarif, dan version harus melewati trusted backend/Cloud Functions agar multi-document atomicity dan idempotensi terjamin. Client tidak boleh mengubah paidAmount secara langsung. CASHIER tidak boleh mengubah role atau binding perangkat tanpa hak eksplisit OWNER. TV tidak pernah membaca daftar user, seluruh transaksi, atau device lain.

## 6. Ketentuan indeks dan laporan

- Query dashboard: devices oleh rentalId + stationNumber; live_state melalui listener RTDB.
- Sesi aktif: sessions dengan rentalId + status IN (RUNNING, PAUSED), filter deviceId bila detail station.
- Riwayat harian: transactions dengan rentalId + createdAt range; timezone bisnis diterapkan pada batas query.
- Laporan bulanan: transactions dengan rentalId + createdAt range; agregasi per hari/metode dilakukan backend atau agregasi terkontrol, bukan download seluruh histori ke TV.
- Siapkan composite indexes sesuai error Firestore saat query final diuji; jangan mengandalkan single-field index untuk kombinasi multi-filter/order.
- TTL RTDB pairing_codes ditangani scheduler/backend; RTDB TTL tidak otomatis hanya karena expiresAt field ada.
