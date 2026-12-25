# Integrasi Elvano UI Kit

Design tokens dan komponen UI programatik dipasang terpisah pada dua modul:
- `admin-hp`: package `com.elvano.admin.ui`
- `tv-client`: package `com.elvano.tvclient.ui`

Resource warna ditempatkan pada `res/values/elvano_colors.xml`, bukan `colors.xml`,
agar resource yang mungkin sudah dimiliki aplikasi tidak tertimpa.

Status visual yang direkomendasikan:
- BERJALAN: border ElectricBlue, badge LimeGreen.
- Kurang dari 5 menit: border dan badge FoxOrange.
- HABIS: FoxOrangeDark.
- KOSONG: BgAlternative; tombol mulai ElectricBlue.

Komponen ini merupakan helper tampilan. Logika timer, transaksi, WebSocket,
service, dan pemulihan sesi tetap berada pada implementasi modul masing-masing.
