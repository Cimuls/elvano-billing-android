# STEP 3 — Firebase Setup ELVANO STATION

Project ID contoh: elvano-station-billing. Satu Firebase project dipakai oleh dua Android application ID.

## 1. Buat Firebase project dan layanan

1. Buka Firebase Console, buat project bernama elvano-station-billing (Project ID harus unik).
2. Authentication → Sign-in method: aktifkan Email/Password untuk HP Owner/Kasir dan Anonymous untuk TV.
3. Firestore Database → Create database → production mode → pilih region `asia-southeast1` (Singapore). Region database tidak dapat dipindah setelah dibuat.
4. Realtime Database → Create Database → pilih lokasi Singapore / `asia-southeast1`. Salin URL instance dari Console. Untuk lokasi selain `us-central1`, URL ini wajib masuk ke `FirebaseOptions.databaseURL` dan/atau diteruskan eksplisit ke `FirebaseDatabase.instanceFor(app: app, databaseURL: url)`.
5. Deploy rules dan indexes dari repo setelah pengujian Emulator: `firebase deploy --only firestore:rules,firestore:indexes,database`.
6. Produksi: aktifkan Firebase App Check (Android Play Integrity) untuk Firestore/RTDB setelah aplikasi terdaftar dan alur token tervalidasi.

## 2. Daftarkan dua Android app

Daftarkan keduanya pada project Firebase yang sama:

| Flavor | Android package |
|---|---|
| HP Kasir | `id.elvanostation.elvano_billing.admin` |
| Android TV | `id.elvanostation.elvano_billing.tv` |

Jangan daftarkan package dasar `id.elvanostation.elvano_billing` sebagai app flavor.

Install CLI sekali:

```bash
dart pub global activate flutterfire_cli
firebase login
```

Generate konfigurasi Dart untuk masing-masing package secara terpisah. Jalankan command saat berada di root Flutter project; pilih project `elvano-station-billing`, Android saja, lalu pastikan package name yang dipilih sesuai flavor.

```bash
flutterfire configure --project=elvano-station-billing --platforms=android --android-package-name=id.elvanostation.elvano_billing.admin --out=lib/core/firebase/firebase_options_admin.dart
flutterfire configure --project=elvano-station-billing --platforms=android --android-package-name=id.elvanostation.elvano_billing.tv --out=lib/core/firebase/firebase_options_tv.dart
```

Jika versi FlutterFire CLI yang terpasang tidak menerima `--android-package-name`, jalankan wizard interaktif dua kali dan pilih package yang tepat. Pastikan file Google Services JSON berakhir di lokasi flavor berikut (bukan satu file bersama di `src/main`):

- `android/app/src/admin/google-services.json`
- `android/app/src/tv/google-services.json`

Saat CLI mengunduh `google-services.json` ke `android/app/google-services.json`, pindahkan hasil run admin ke `src/admin/` sebelum menjalankan konfigurasi TV, lalu pindahkan hasil TV ke `src/tv/`. Periksa bahwa client package di masing-masing JSON cocok dengan application ID flavor. Jangan commit file tersebut bila repo publik.

## 3. Google Services Gradle plugin

Di `android/settings.gradle.kts`, tambahkan deklarasi plugin pada blok `plugins` yang sudah ada:

```kotlin
plugins {
    id("dev.flutter.flutter-plugin-loader") version "1.0.0"
    id("com.android.application") version "8.7.3" apply false
    id("org.jetbrains.kotlin.android") version "2.1.0" apply false
    id("com.google.gms.google-services") version "4.4.2" apply false
}
```

Di `android/app/build.gradle.kts`, tambahkan plugin:

```kotlin
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("dev.flutter.flutter-gradle-plugin")
    id("com.google.gms.google-services")
}
```

Jika project menggunakan Groovy, tambahkan classpath `com.google.gms:google-services:4.4.2` pada `buildscript.dependencies`, lalu `id 'com.google.gms.google-services'` di `app/build.gradle`. Verifikasi plugin membaca JSON dari source set flavor masing-masing.

## 4. Bootstrap OWNER pertama dan role mirror

1. Buat akun Owner pertama lewat Firebase Console → Authentication → Add user (email/password). Jangan menaruh password ke repo atau aplikasi.
2. Salin UID hasil pembuatan akun.
3. Melalui Firestore Console, buat `users/{UID}` dengan field: `uid`, `rentalId: elvano_station`, `name`, `email`, `role: OWNER`, `isActive: true`, `createdAt` (server timestamp). PIN hanya boleh disimpan sebagai salted hash, bukan plaintext.
4. Melalui Realtime Database Console, buat `staff_roles/elvano_station/{UID}` dengan nilai string `OWNER`.
5. Mirror role RTDB hanya dikelola Console/Admin SDK tepercaya. Client tidak boleh menulis node `staff_roles`; jangan memberi role OWNER dari client onboarding.
6. Tambahkan kasir berikutnya sebagai Auth user, buat dokumen Firestore role CASHIER, lalu mirror CASHIER melalui Console/Admin SDK.

## 5. Kredensial dan .gitignore

File sensitif yang wajib diabaikan:
- `service-account*.json`, `*adminsdk*.json`
- `.env`, `.env.*`
- `*.jks`, `*.keystore`, `key.properties`, `secrets.properties`
- `google-services.json` (opsional tetapi dianjurkan untuk repo publik; simpan lokal/secret CI dan jangan commit bila publik).

Firebase client API key bukan service-account secret, tetapi tetap jangan menaruh kredensial Admin SDK atau private key ke aplikasi. Template repository tidak berisi key, password, service account, atau PIN plaintext.

## 6. Emulator Suite

Dengan Node.js dan Firebase CLI terpasang:

```bash
npm install -g firebase-tools
firebase login
firebase emulators:start --only auth,firestore,database
```

Buka Emulator UI di port 4000. Sebelum deploy, jalankan rules test menggunakan akun simulasi OWNER, CASHIER, dan TV anonymous. Jangan menguji security rules hanya dari UI aplikasi.

## 7. Checklist pengujian Security Rules (minimum)

- [ ] TV anonymous membaca `/transactions/{txId}` di Firestore → DENIED.
- [ ] TV ter-pairing membaca sesi yang sesuai → ALLOWED; mencoba update `totalBill` → DENIED.
- [ ] Kasir mengubah role dirinya dari CASHIER menjadi OWNER → DENIED.
- [ ] Kasir membuat transaksi PAID dengan `transactionId == localIdempotencyKey` → ALLOWED.
- [ ] Retry create transaksi dengan ID/idempotency key sama → DENIED (document already exists); client membaca hasil awal untuk idempotent reconciliation, tidak membuat ID baru.
- [ ] Kasir mengubah transaksi PAID menjadi VOID → DENIED.
- [ ] OWNER mengubah PAID menjadi VOID hanya dengan field status/notes/updatedAt → ALLOWED.
- [ ] TV mengubah `/live_state/{deviceId}` atau mengirim presence untuk device lain → DENIED.
- [ ] TV bound mengirim presence device sendiri dan alert enum valid → ALLOWED.
- [ ] Client menulis `/staff_roles` atau membaca seluruh `/pairing_codes` → DENIED.
- [ ] Kasir mencoba update tarif atau consoleType device → DENIED; OWNER boleh.
- [ ] Kasir membuat sesi dengan cashierId UID sendiri, rate dan durasi positif, version bertambah satu pada update → ALLOWED; mengubah immutable fields → DENIED.

## 8. Kontrak field yang harus diselaraskan sebelum deploy

Dokumen STEP 1 memakai sebagian nama legacy seperti `displayName`, `cashierUid`, `startedAt`, `expectedEndAt`, dan status `RUNNING/STOPPED`. Model STEP 3 menggunakan field eksplisit `name`, `cashierId`, `startedAtMs`, `expectedEndAtMs`, dan status `ACTIVE/COMPLETED`. Mapper model menerima alias legacy yang relevan, tetapi Firestore Rules harus menggunakan satu schema final. Sebelum deploy, pilih satu kontrak dan samakan rules, indexes, model, dan dokumen STEP 1. Rules saat ini mengikuti nama model STEP 3. STEP 1 mendokumentasikan nilai refund positif sebagai nominal refund, sedangkan kontrak STEP 3 meminta amount REFUND negatif untuk ledger bertanda; rules STEP 3 memakai nilai negatif. Pastikan agregasi laporan memperlakukan REFUND sebagai pengurang dan migrasikan data lama secara eksplisit bila sudah ada transaksi.
