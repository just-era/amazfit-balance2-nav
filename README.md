# Amazfit Balance 2 Free Navigation (Zepp OS + Android)

Kerangka aplikasi navigasi **100% gratis (Rp 0)** mirip G Navigation untuk **Amazfit Balance 2**, menggunakan **OpenStreetMap + Photon + OSRM** tanpa API Key berbayar.

## Struktur Proyek
- `watch-zepp/` — Aplikasi jam **Zepp OS 3.0+** (480×480) + **Side Service** untuk mengambil data dari HP via `http://127.0.0.1:8765/nav`.
- `android-companion/` — Aplikasi Android (Kotlin + `osmdroid`) dengan pencarian alamat, hitung rute OSRM, tracking GPS, dan server HTTP lokal di `127.0.0.1:8765`.

## Cara Menjalankan

### 1. Pasang Aplikasi Jam ke Amazfit Balance 2
1. Install Zeus CLI di komputer Anda:
   ```bash
   npm install -g @zeppos/zeus-cli
   ```
2. Masuk ke folder `watch-zepp`, install dependency, lalu jalankan preview:
   ```bash
   cd watch-zepp
   npm install
   zeus preview
   ```
3. Di HP, buka aplikasi **Zepp** → **Profile** → **Settings** → **About** → ketuk logo Zepp 7× untuk mengaktifkan **Developer Mode**.
4. Masuk ke **Device** → **Amazfit Balance 2** → **Developer Mode** → **Scan QR Code** yang muncul dari `zeus preview`.

### 2. Pasang Aplikasi Android Companion ke HP
1. Buka folder `android-companion/` menggunakan **Android Studio**.
2. Sambungkan HP Android (USB Debugging aktif) lalu klik **Run ▶** (atau *Build APK* lalu install manual di HP).
3. Berikan izin **Lokasi (GPS)**.
4. Cari tujuan di kolom pencarian (atau tekan lama pada peta) untuk mulai navigasi.

### 3. Hubungkan Keduanya
- Pastikan aplikasi **Zepp** berjalan di latar belakang (matikan *Battery Optimization* untuk Zepp agar koneksi BLE Side Service tidak putus).
- Buka aplikasi **Amazfit Nav** di jam Amazfit Balance 2 Anda.
- Jam akan otomatis menampilkan panah belokan, jarak, nama jalan, ETA, kecepatan, dan mini-map vektor garis rute secara *real-time*.
