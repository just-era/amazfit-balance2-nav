# Panduan Huawei Watch (v3.0) — Watch Fit 5, GT 3–6, Ultimate, D2 & Watch 3–6

Dokumen ini menjelaskan cara mengaktifkan navigasi **100% gratis (Rp 0)** pada **semua seri Huawei Watch** menggunakan aplikasi Android Companion **v3.0** dan akun **Huawei Developer** Anda.

---

## Pilih Mode yang Anda Inginkan

| Mode | Fitur | Waktu Setup | Cocok Untuk |
| :--- | :--- | :--- | :--- |
| **1. Mode Notifikasi Belokan** | Pop-up nama jalan, jarak belokan, panah, dan getar di jam lewat **Huawei Health** | **30 detik** (langsung jalan sekarang!) | Semua jam Huawei (termasuk Band & seri lama) |
| **2. Mode Peta Full-Screen (Wear Engine)** | Peta OpenStreetMap real-time *heading-up*, panah vektor, rambu batas kecepatan, tombol zoom `+`/`-` (& Digital Crown), getar belokan & overspeed | **~15 menit** (pakai DevEco Studio + akun Huawei Developer) | **Watch Fit 5 / 4 / 3**, **GT 3 / 4 / 5 / 6**, **Ultimate**, **D2**, **Watch 3 / 4 / 5 / 6** |

---

## Opsi A — Mode Notifikasi Belokan (Langsung Pakai Sekarang!)

Jika Anda ingin langsung mencoba di **Huawei Watch Fit 5** tanpa membuka komputer dulu:
1. Install **APK v3.0** (`amazfit-balance2-nav.apk`) di HP Android Anda.
2. Buka aplikasi **Amazfit Nav** → tekan **`⚙️ Pengaturan`** → aktifkan **Notifikasi Belokan (GTR 1 / Jam Lama / Universal)**.
3. Buka aplikasi **Huawei Health** di HP → **Perangkat** → pilih **Huawei Watch Fit 5** → **Notifikasi** → aktifkan toggle untuk **Amazfit Nav**.
4. Mulai navigasi di HP — setiap instruksi belokan & peringatan kecepatan langsung masuk dan bergetar di jam!

---

## Opsi B — Mode Peta Full-Screen via Huawei Wear Engine (Semua Huawei Watch)

### 1. Pilih Folder Proyek Watch Sesuai Seri Jam Anda

| Folder di Repo | Engine / SDK | Seri Huawei Watch yang Didukung | Resolusi & Bentuk Layar |
| :--- | :--- | :--- | :--- |
| **[`watch-huawei-lite/`](../watch-huawei-lite/)** | **Lite Wearable JS** (`deviceType: ["liteWearable", "wearable"]`) | **Watch Fit 5, Fit 5 Pro, Fit 4, Fit 4 Pro, Fit 3**, **Watch GT 3, GT 4, GT 5, GT 6, GT 6 Pro**, **Watch Ultimate**, **Watch D2**, serta **Watch 3 / 4 / 5** | Auto-adaptif **408×480 Kotak** (Fit) & **466×466 Bulat** (GT/Watch) |
| **[`watch-huawei-arkts/`](../watch-huawei-arkts/)** | **HarmonyOS 5+ Stage Model ArkTS** (`@kit.WearEngine`, API 12+) | **Huawei Watch 3, Watch 4, Watch 5, Watch 6 & HarmonyOS NEXT** (mendukung zoom putar **Digital Crown**) | Auto-adaptif **466×466 Bulat** & layar kotak HarmonyOS NEXT |

> **Khusus Huawei Watch Fit 5 / Fit 5 Pro / Fit 4 / Fit 3 & GT 3–6:** Gunakan folder **`watch-huawei-lite/`** — satu proyek ini otomatis mendeteksi layar kotak (`408×480`) pada seri Fit dan layar bundar (`466×466`) pada seri GT!

---

### 2. Aktivasi Huawei Wear Engine di AppGallery Connect (Gratis)

Karena Huawei mewajibkan izin **Wear Engine** agar aplikasi Android bisa mengirim data & file peta langsung ke jam Huawei via Bluetooth:

1. Login ke **[Huawei Developers / AppGallery Connect](https://developer.huawei.com/consumer/en/console)** menggunakan akun **Huawei Developer** Anda.
2. Buat project baru (atau pakai yang sudah ada) → **Add app**:
   - **Platform:** Android
   - **Package name:** `id.amazfit.navcompanion`
3. Dapatkan **SHA-256 certificate fingerprint** dari keystore Android Anda:
   ```bash
   # Contoh untuk debug keystore lokal:
   keytool -list -v -keystore ~/.android/debug.keystore -alias androiddebugkey -storepass android -keypass android
   ```
   Salin nilai **SHA-256** (hapus semua tanda titik dua `:`, contoh: `A1B2C3D4...`), lalu tempelkan di **AppGallery Connect → Project Settings → SHA-256 certificate fingerprint**.
4. Ajukan akses **Wear Engine** (gratis):
   - Masuk ke **Huawei Developer Console → Ecosystem Services → Wear Engine → Apply for Wear Engine**.
   - Pilih app Android Anda (`id.amazfit.navcompanion`), centang izin **Device management** & **Device-side P2P communication**, lalu **Submit** (biasanya disetujui Huawei dalam 1–2 hari kerja).
5. *(Untuk build APK release sendiri)* Unduh file **`agconnect-services.json`** dari AppGallery Connect, letakkan di `android-companion/app/agconnect-services.json`, dan tambahkan plugin `id("com.huawei.agconnect")` di `android-companion/app/build.gradle.kts` saat mem-build APK bertanda tangan Anda sendiri di Android Studio.

---

### 3. Build & Install Aplikasi Jam di DevEco Studio (PC / Mac)

1. Unduh & install **[HUAWEI DevEco Studio](https://developer.huawei.com/consumer/en/deveco-studio/)** (gratis).
2. Clone repository ini:
   ```bash
   git clone https://github.com/just-era/amazfit-balance2-nav.git
   ```
3. Buka folder proyek sesuai jam Anda di **DevEco Studio**:
   - **Watch Fit 5 / Fit 4 / Fit 3 / GT 3–6 / Ultimate / D2:** buka `amazfit-balance2-nav/watch-huawei-lite`
   - **Watch 3 / 4 / 5 / 6 (HarmonyOS 5+ ArkTS):** buka `amazfit-balance2-nav/watch-huawei-arkts`
4. Masukkan **SHA-256 Android** (tanpa tanda `:`) pada konstanta `PHONE_FINGERPRINT` di:
   - `watch-huawei-lite/entry/src/main/js/default/pages/index/index.js`, atau
   - `watch-huawei-arkts/entry/src/main/ets/pages/Index.ets`
5. Signing otomatis:
   - Di DevEco Studio, buka **File → Project Structure → Signing Configs**.
   - Centang **Automatically generate signature** dan login dengan akun **Huawei Developer** Anda.
   - Salin **SHA-256 Fingerprint sertifikat Watch** (dari file `.cer` / menu Signing Configs di DevEco Studio — tanpa tanda `:`).
6. Install ke **Huawei Watch Fit 5** (atau jam Huawei lainnya):
   - **Lite Wearable (`watch-huawei-lite/`):** Build HAP/APP di DevEco Studio (`Build → Build Hap(s)/APP(s)`), lalu install ke jam melalui **DevEco Assistant** (aplikasi pendamping Huawei di Android) atau fitur **Run ▶** via koneksi Huawei Health debug.
   - **HarmonyOS Watch (`watch-huawei-arkts/`):** Aktifkan **Developer Options → HDC Debugging** di jam (Wi-Fi/Bluetooth), hubungkan ke DevEco Studio, lalu klik **Run ▶**.

---

### 4. Hubungkan Aplikasi Android Companion (v3.0) ke Jam Huawei

1. Buka aplikasi **Amazfit Nav v3.0** di HP Android.
2. Tekan ikon **`⚙️ Pengaturan`**.
3. Di bagian **⌚ Huawei Watch (Fit 5 / GT / Watch)**:
   - Tekan **Konfigurasi Fingerprint & Package**.
   - Pastikan **Watch Package / Bundle Name** = `id.amazfit.navcompanion`.
   - Tempelkan **Watch SHA-256 Fingerprint** (tanpa tanda `:`) yang didapat dari DevEco Studio, lalu **Simpan**.
   - Aktifkan toggle **Huawei Watch (Wear Engine)**.
4. Saat pertama kali aktif, **Huawei Health** akan meminta izin otorisasi Wear Engine — tekan **Izinkan / Allow**.
5. Buka **Amazfit Nav** di **Huawei Watch Fit 5** Anda, lalu mulai navigasi dari HP:
   - Peta full-screen *heading-up* (dengan mode gelap/terang & cache offline bersama) otomatis terkirim ke jam!
   - Panah belokan vektor, jarak belokan, nama jalan, rambu batas kecepatan merah-putih, ETA, kecepatan, getar belokan, getar overspeed, dan tombol zoom **`+` / `-`** (serta putar **Digital Crown** di versi ArkTS) bekerja *real-time*!

---

### 5. (Opsional) Publikasi Gratis ke Huawei AppGallery Watch

Karena Anda memiliki akun **Huawei Developer**, Anda bisa merilis paket `.app` hasil build DevEco Studio secara **gratis** ke **Huawei AppGallery (kategori Wearable)**:
1. Di **AppGallery Connect**, buat entri aplikasi Wearable dengan bundle `id.amazfit.navcompanion`.
2. Upload paket release `.app` hasil **Build → Generate Signed APP** di DevEco Studio (Anda bisa menyertakan target *Lite Wearable* untuk seri Fit/GT dan *Wearable* untuk seri Watch).
3. Setelah lolos review AppGallery, siapa pun pemilik **Huawei Watch Fit 5 / GT / Watch** cukup klik **Install** langsung dari menu **AppGallery di Huawei Health** tanpa perlu komputer atau DevEco Studio!
