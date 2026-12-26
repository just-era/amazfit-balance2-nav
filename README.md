<div align="center">
  <img src="watch-zepp/assets/balance-2/icon.png" alt="Amazfit & Huawei Nav Logo" width="120" />
  <h1>Amazfit &amp; Huawei Watch Nav (v5.0)</h1>
  <p><strong>Aplikasi Navigasi All-in-One: Touring Motor Multi-Stop, Bersepeda ClimbPro, Hiking GPX, POI SPBU/Masjid, Cuaca Tujuan, Kompas Lock, Off-Route Alert &amp; Auto Screen-Off — 100% Gratis (Rp 0) untuk Semua Amazfit Zepp OS 3.0+ &amp; Huawei Watch</strong></p>

  <p>
    <a href="https://github.com/just-era/amazfit-balance2-nav/raw/builds/dist/amazfit-balance2-nav.apk">
      <img src="https://img.shields.io/badge/Download-APK%20v5.0-00E676?style=for-the-badge&logo=android&logoColor=0B0F14" alt="Download APK v5.0" />
    </a>
    <img src="https://img.shields.io/badge/Biaya-100%25%20Gratis%20(No%20API%20Key)-00E5FF?style=for-the-badge" alt="100% Free" />
    <img src="https://img.shields.io/badge/Amazfit-28%20Model%20Zepp%20OS%203.0%2B-1A73E8?style=for-the-badge" alt="Zepp OS 3.0+" />
    <img src="https://img.shields.io/badge/Huawei%20Watch-Fit%205%20%7C%20GT%203--6%20%7C%20Watch%203--6-CF0A2C?style=for-the-badge" alt="Huawei Watch" />
    <a href="LICENSE">
      <img src="https://img.shields.io/badge/License-MIT-FFC107?style=for-the-badge" alt="MIT License" />
    </a>
  </p>

  <img src="docs/images/v5-touring-cycling-showcase.jpg" alt="Amazfit & Huawei Watch Nav v5.0" width="100%" />
</div>

---

## Ringkasan

**Amazfit & Huawei Watch Nav (v5.0)** adalah ekosistem navigasi *open-source* 100% gratis tanpa langganan dan tanpa API key berbayar (alternatif gratis G Navigation, Garmin Edge/Fenix ClimbPro & Kurviger). Satu aplikasi Android Companion menggerakkan:
- **Semua 28 jam Amazfit Zepp OS 3.0+** (Balance, Balance 2/3, T-Rex 3/Pro/Ultra, Cheetah, Active, GTR 4, GTS 4, Falcon, Bip 5/6/Max).
- **Semua jam Huawei Watch** (**Watch Fit 5 / Fit 4 / Fit 3**, **Watch GT 3–6**, **Ultimate**, **D2**, serta **Watch 3–6 HarmonyOS NEXT**) via **Huawei Wear Engine SDK**.
- **Mode Notifikasi Universal** untuk jam lama / lintas merek (**Amazfit GTR 1/2, GTS 2e**, Xiaomi, Garmin, dll.).

<p align="center">
  <img src="docs/images/v4-hiking-trail.jpg" alt="Hiking & Trail HUD" width="32%" />
  <img src="docs/images/v4-battery-heading-back.jpg" alt="Auto Screen-Off & Heading Back" width="32%" />
  <img src="docs/images/v5-offroute-compass-lock.jpg" alt="v5.0 Off-Route Alert & Compass Lock" width="32%" />
</p>

---

## Fitur Utama (v5.0 — All-in-One Touring, Cycling & Trail Pro)

| Kategori | Fitur |
| :--- | :--- |
| **🚴 Mode Bersepeda / Gowes (Baru v5.0)** | Engine routing **Valhalla `bicycle`** khusus jalur tenang/sepeda + HUD jam dengan **Kecepatan (`km/j`) + Detak Jantung Live (`♥ bpm`) + Grafik Tanjakan *ClimbPro*** berwarna. |
| **🏍️ Touring Motor Multi-Stop + Ekspor `.gpx` (Baru v5.0)** | Tambah banyak titik singgah (**`➕ Singgah`**) langsung di peta HP (bebas tol otomatis), **simpan & ekspor rute ke `.gpx`** (`💾 Ekspor GPX`) untuk dibagikan ke grup touring, serta pilih mode saat import `.gpx` (**Motor / Sepeda / Hiking**). |
| **⛽ Cari POI Sekitar Rute (Baru v5.0)** | Pencarian 1-tap via **Overpass OSM (gratis)** untuk **⛽ SPBU**, **🕌 Masjid**, **☕ Rest Area/Kafe**, **🔧 Bengkel**, dan **🏥 Klinik/RS** terdekat — bisa langsung dijadikan tujuan atau titik singgah. |
| **🌦️ Cuaca & Peluang Hujan Tujuan (Baru v5.0)** | Pratinjau rute otomatis menampilkan **suhu, kondisi cuaca, peluang hujan (%), dan angin** di titik tujuan/puncak via **Open-Meteo (gratis)**. |
| **📊 Rekam Jejak & Ekspor GPX Strava (Baru v5.0)** | Tombol **`⏺️ Rekam`** merekam jarak, durasi, kecepatan maks, dan total tanjakan (`↑ m`) lalu diekspor ke **`.gpx` siap upload ke Strava**. |
| **⚠️ Peringatan Keluar Jalur GPX Offline (Baru v5.0)** | Saat melenceng `> 55 m` dari jalur `.gpx` offline, jam otomatis **bangun dari Auto Screen-Off + getar 2× + banner merah `"Keluar Jalur"`** + peringatan suara HP. |
| **🧭 Kompas Magnetometer & 1-Tap North-Up Lock** | Sensor magnetometer HP menjaga arah peta akurat meski berhenti di persimpangan; ketuk ikon kompas di jam/HP untuk toggle **`Heading-Up` ↔ `🔒 North-Up Lock`**. |
| **⛰️ Hiking, Trail, Elevasi & Auto Heading Back** | Grafik elevasi berwarna kemiringan (**Hijau–Kuning–Oranye–Merah**), *next waypoint* (`Summit • ↑ 287 m`), dan deteksi balik arah otomatis (**`Heading back`** → `Start`). |
| **🔋 Auto Screen Off + Wake-on-Turn** | Hemat baterai AMOLED maksimal: layar jam redup/mati saat lurus dan **otomatis menyala + bergetar** saat mendekati belokan (`≤ 120 m`), waypoint, keluar jalur, atau overspeed. |

---

## Arsitektur Sistem

```mermaid
flowchart LR
    OSM["OpenStreetMap / Valhalla / Photon (Gratis, Tanpa API Key)"] --> Android["Android Companion App v3.0 (Kotlin + osmdroid)"]
    Android <--> Cache[("Shared Offline Tile Cache (filesDir/offline_tiles)")]
    Android --> Server["Local HTTP Server (127.0.0.1:8765)<br/>/nav • /map.png • /tile/{z}/{x}/{y}.png"]
    Server <--> Side["Zepp App Side Service (@zeppos/zml 0.0.43)"]
    Side <-->|BLE + File Transfer| Amazfit["28 Model Amazfit (Zepp OS 3.0+)"]
    Android <-->|Huawei Wear Engine P2P + PNG File| Huawei["Huawei Watch Fit 5/4/3 • GT 3-6 • Watch 3-6"]
    Android -.->|Opsional: Notifikasi Belokan| Legacy["GTR 1 / GTS 2e / Jam Universal"]
```

---

## Struktur Proyek

```text
amazfit-balance2-nav/
├── android-companion/         # Aplikasi Android v3.0 (Kotlin, osmdroid, Valhalla/OSRM, TTS, HTTP server + Huawei Wear Engine)
│   └── app/src/main/java/id/amazfit/navcompanion/
│       ├── MainActivity.kt          # UI utama, pencarian, rute, favorit, offline, speed limit, Huawei & GTR 1 config
│       ├── HuaweiWearBridge.kt      # Bridge P2P & file transfer peta PNG ke semua jam Huawei via HMS Wear Engine
│       ├── OsmRouter.kt             # Autocomplete Photon/Nominatim & routing Valhalla/OSRM multi-kendaraan
│       ├── NavMapRenderer.kt        # Renderer peta 360x360 jam + cache tile offline bersama + dark filter
│       ├── NavLocalServer.kt        # Server HTTP lokal 127.0.0.1:8765 (/nav, /map.png, /tile)
│       ├── SavedPlacesManager.kt    # Penyimpanan lokal Rumah, Kantor, Favorit, Pengaturan & Konfigurasi Huawei
│       └── NavForegroundService.kt  # Foreground Service agar GPS & server tetap aktif saat layar HP mati
├── watch-zepp/                # Mini Program Zepp OS 3.0+ (auto-scaling untuk 28 model Amazfit)
│   ├── app.json                     # Konfigurasi 28 target Amazfit (bulat & kotak)
│   ├── page/index.js                # Layar navigasi full-screen, HUD adaptif, rambu kecepatan, zoom, getar
│   └── app-side/index.js            # Side Service: polling /nav & transfer gambar peta PNG via BLE
├── watch-huawei-lite/         # DevEco Studio Lite Wearable JS (Watch Fit 5/4/3 408×480 & GT 3-6/Ultimate/D2 466×466)
├── watch-huawei-arkts/        # DevEco Studio HarmonyOS 5+ ArkTS Stage Model (Watch 3/4/5/6 + Digital Crown zoom)
├── docs/
│   └── HUAWEI_SETUP.md              # Panduan lengkap AppGallery Connect, Wear Engine & DevEco Studio (Bahasa Indonesia)
└── .github/workflows/
    ├── build-apk.yml                # GitHub Actions CI: build APK otomatis ke branch builds
    └── build-watch.yml              # GitHub Actions CI: build 28 .zpk + QR otomatis ke branch watch-builds
```

---

## Cara Install & Menggunakan

### 1. Install Aplikasi Android di HP
Cara paling cepat (tanpa Android Studio):
1. Unduh file APK terbaru:
   👉 **[Download amazfit-balance2-nav.apk (v3.0)](https://github.com/just-era/amazfit-balance2-nav/raw/builds/dist/amazfit-balance2-nav.apk)**
2. Install APK di HP Android Anda (izinkan *Install from unknown sources* jika diminta).
3. Buka **Amazfit Nav** dan berikan izin **Lokasi (GPS)** serta **Notifikasi**.
4. *(Disarankan)* Matikan **Battery Optimization** untuk **Zepp** (atau **Huawei Health**) dan **Amazfit Nav** agar navigasi tidak berhenti saat layar HP dikunci.

*(Atau jika ingin build sendiri dari source: buka folder `android-companion/` di Android Studio lalu klik **Run ▶**.)*

---

### 2. Install Aplikasi Jam (Semua 28 Model Amazfit Zepp OS 3.0+)

#### Cara Cepat (Scan QR Langsung Tanpa Komputer — Android Zepp App)
Aktifkan **Developer Mode** di **Zepp App** (**Profil → Pengaturan → Tentang → ketuk logo Zepp 7×**), lalu masuk ke **Profil → Perangkat Anda → Developer Mode → Scan**, dan pilih seri jam Anda di bawah ini:

<details open>
<summary><strong>⌚ Seri Amazfit Balance (5 Model)</strong></summary>

| Balance (480px) | Balance 2 (480px) | Balance 2 XT (480px) | Balance 3 / 3 Ti (480px) | Balance Ultra (480px) |
| :---: | :---: | :---: | :---: | :---: |
| <img src="https://raw.githubusercontent.com/just-era/amazfit-balance2-nav/watch-builds/dist/qr-balance.png" width="145" /> | <img src="https://raw.githubusercontent.com/just-era/amazfit-balance2-nav/watch-builds/dist/qr-balance-2.png" width="145" /> | <img src="https://raw.githubusercontent.com/just-era/amazfit-balance2-nav/watch-builds/dist/qr-balance-2-xt.png" width="145" /> | <img src="https://raw.githubusercontent.com/just-era/amazfit-balance2-nav/watch-builds/dist/qr-balance-3.png" width="145" /> | <img src="https://raw.githubusercontent.com/just-era/amazfit-balance2-nav/watch-builds/dist/qr-balance-ultra.png" width="145" /> |
| [.zpk](https://raw.githubusercontent.com/just-era/amazfit-balance2-nav/watch-builds/dist/amazfit-nav-balance.zpk) | [.zpk](https://raw.githubusercontent.com/just-era/amazfit-balance2-nav/watch-builds/dist/amazfit-nav-balance-2.zpk) | [.zpk](https://raw.githubusercontent.com/just-era/amazfit-balance2-nav/watch-builds/dist/amazfit-nav-balance-2-xt.zpk) | [.zpk](https://raw.githubusercontent.com/just-era/amazfit-balance2-nav/watch-builds/dist/amazfit-nav-balance-3.zpk) | [.zpk](https://raw.githubusercontent.com/just-era/amazfit-balance2-nav/watch-builds/dist/amazfit-nav-balance-ultra.zpk) |

</details>

<details open>
<summary><strong>🏔️ Seri Amazfit T-Rex (6 Model)</strong></summary>

| T-Rex 3 (480px) | T-Rex 3 Pro 48mm (480px) | T-Rex 3 Pro 44mm (466px) | T-Rex Ultra (454px) | T-Rex Ultra 2 (480px) | T-Rex Dual Solar (466px) |
| :---: | :---: | :---: | :---: | :---: | :---: |
| <img src="https://raw.githubusercontent.com/just-era/amazfit-balance2-nav/watch-builds/dist/qr-t-rex-3.png" width="135" /> | <img src="https://raw.githubusercontent.com/just-era/amazfit-balance2-nav/watch-builds/dist/qr-t-rex-3-pro.png" width="135" /> | <img src="https://raw.githubusercontent.com/just-era/amazfit-balance2-nav/watch-builds/dist/qr-t-rex-3-pro-44mm.png" width="135" /> | <img src="https://raw.githubusercontent.com/just-era/amazfit-balance2-nav/watch-builds/dist/qr-t-rex-ultra.png" width="135" /> | <img src="https://raw.githubusercontent.com/just-era/amazfit-balance2-nav/watch-builds/dist/qr-t-rex-ultra-2.png" width="135" /> | <img src="https://raw.githubusercontent.com/just-era/amazfit-balance2-nav/watch-builds/dist/qr-t-rex-dual-solar.png" width="135" /> |
| [.zpk](https://raw.githubusercontent.com/just-era/amazfit-balance2-nav/watch-builds/dist/amazfit-nav-t-rex-3.zpk) | [.zpk](https://raw.githubusercontent.com/just-era/amazfit-balance2-nav/watch-builds/dist/amazfit-nav-t-rex-3-pro.zpk) | [.zpk](https://raw.githubusercontent.com/just-era/amazfit-balance2-nav/watch-builds/dist/amazfit-nav-t-rex-3-pro-44mm.zpk) | [.zpk](https://raw.githubusercontent.com/just-era/amazfit-balance2-nav/watch-builds/dist/amazfit-nav-t-rex-ultra.zpk) | [.zpk](https://raw.githubusercontent.com/just-era/amazfit-balance2-nav/watch-builds/dist/amazfit-nav-t-rex-ultra-2.zpk) | [.zpk](https://raw.githubusercontent.com/just-era/amazfit-balance2-nav/watch-builds/dist/amazfit-nav-t-rex-dual-solar.zpk) |

</details>

<details open>
<summary><strong>🏃 Seri Amazfit Cheetah (5 Model)</strong></summary>

| Cheetah Round (454px) | Cheetah Pro (480px) | Cheetah Square (390×450) | Cheetah 2 Pro (466px) | Cheetah 2 Ultra (480px) |
| :---: | :---: | :---: | :---: | :---: |
| <img src="https://raw.githubusercontent.com/just-era/amazfit-balance2-nav/watch-builds/dist/qr-cheetah-round.png" width="145" /> | <img src="https://raw.githubusercontent.com/just-era/amazfit-balance2-nav/watch-builds/dist/qr-cheetah-pro.png" width="145" /> | <img src="https://raw.githubusercontent.com/just-era/amazfit-balance2-nav/watch-builds/dist/qr-cheetah-square.png" width="145" /> | <img src="https://raw.githubusercontent.com/just-era/amazfit-balance2-nav/watch-builds/dist/qr-cheetah-2-pro.png" width="145" /> | <img src="https://raw.githubusercontent.com/just-era/amazfit-balance2-nav/watch-builds/dist/qr-cheetah-2-ultra.png" width="145" /> |
| [.zpk](https://raw.githubusercontent.com/just-era/amazfit-balance2-nav/watch-builds/dist/amazfit-nav-cheetah-round.zpk) | [.zpk](https://raw.githubusercontent.com/just-era/amazfit-balance2-nav/watch-builds/dist/amazfit-nav-cheetah-pro.zpk) | [.zpk](https://raw.githubusercontent.com/just-era/amazfit-balance2-nav/watch-builds/dist/amazfit-nav-cheetah-square.zpk) | [.zpk](https://raw.githubusercontent.com/just-era/amazfit-balance2-nav/watch-builds/dist/amazfit-nav-cheetah-2-pro.zpk) | [.zpk](https://raw.githubusercontent.com/just-era/amazfit-balance2-nav/watch-builds/dist/amazfit-nav-cheetah-2-ultra.zpk) |

</details>

<details>
<summary><strong>⚡ Seri Amazfit Active (6 Model — klik untuk buka QR)</strong></summary>

| Active (390×450) | Active Edge (360px) | Active 2 Round (466px) | Active 2 Square (390×450) | Active Max (480px) | Active 3 Premium (466px) |
| :---: | :---: | :---: | :---: | :---: | :---: |
| <img src="https://raw.githubusercontent.com/just-era/amazfit-balance2-nav/watch-builds/dist/qr-active.png" width="135" /> | <img src="https://raw.githubusercontent.com/just-era/amazfit-balance2-nav/watch-builds/dist/qr-active-edge.png" width="135" /> | <img src="https://raw.githubusercontent.com/just-era/amazfit-balance2-nav/watch-builds/dist/qr-active-2-round.png" width="135" /> | <img src="https://raw.githubusercontent.com/just-era/amazfit-balance2-nav/watch-builds/dist/qr-active-2-square.png" width="135" /> | <img src="https://raw.githubusercontent.com/just-era/amazfit-balance2-nav/watch-builds/dist/qr-active-max.png" width="135" /> | <img src="https://raw.githubusercontent.com/just-era/amazfit-balance2-nav/watch-builds/dist/qr-active-3-premium.png" width="135" /> |
| [.zpk](https://raw.githubusercontent.com/just-era/amazfit-balance2-nav/watch-builds/dist/amazfit-nav-active.zpk) | [.zpk](https://raw.githubusercontent.com/just-era/amazfit-balance2-nav/watch-builds/dist/amazfit-nav-active-edge.zpk) | [.zpk](https://raw.githubusercontent.com/just-era/amazfit-balance2-nav/watch-builds/dist/amazfit-nav-active-2-round.zpk) | [.zpk](https://raw.githubusercontent.com/just-era/amazfit-balance2-nav/watch-builds/dist/amazfit-nav-active-2-square.zpk) | [.zpk](https://raw.githubusercontent.com/just-era/amazfit-balance2-nav/watch-builds/dist/amazfit-nav-active-max.zpk) | [.zpk](https://raw.githubusercontent.com/just-era/amazfit-balance2-nav/watch-builds/dist/amazfit-nav-active-3-premium.zpk) |

</details>

<details>
<summary><strong>🧭 Seri GTR 4, GTS 4, Falcon &amp; Bip (6 Model — klik untuk buka QR)</strong></summary>

| GTR 4 (466px) | GTS 4 (390×450) | Falcon (416px) | Bip 5 Unity (320×380) | Bip 6 (390×450) | Bip Max (432×514) |
| :---: | :---: | :---: | :---: | :---: | :---: |
| <img src="https://raw.githubusercontent.com/just-era/amazfit-balance2-nav/watch-builds/dist/qr-gtr-4.png" width="135" /> | <img src="https://raw.githubusercontent.com/just-era/amazfit-balance2-nav/watch-builds/dist/qr-gts-4.png" width="135" /> | <img src="https://raw.githubusercontent.com/just-era/amazfit-balance2-nav/watch-builds/dist/qr-falcon.png" width="135" /> | <img src="https://raw.githubusercontent.com/just-era/amazfit-balance2-nav/watch-builds/dist/qr-bip-5-unity.png" width="135" /> | <img src="https://raw.githubusercontent.com/just-era/amazfit-balance2-nav/watch-builds/dist/qr-bip-6.png" width="135" /> | <img src="https://raw.githubusercontent.com/just-era/amazfit-balance2-nav/watch-builds/dist/qr-bip-max.png" width="135" /> |
| [.zpk](https://raw.githubusercontent.com/just-era/amazfit-balance2-nav/watch-builds/dist/amazfit-nav-gtr-4.zpk) | [.zpk](https://raw.githubusercontent.com/just-era/amazfit-balance2-nav/watch-builds/dist/amazfit-nav-gts-4.zpk) | [.zpk](https://raw.githubusercontent.com/just-era/amazfit-balance2-nav/watch-builds/dist/amazfit-nav-falcon.zpk) | [.zpk](https://raw.githubusercontent.com/just-era/amazfit-balance2-nav/watch-builds/dist/amazfit-nav-bip-5-unity.zpk) | [.zpk](https://raw.githubusercontent.com/just-era/amazfit-balance2-nav/watch-builds/dist/amazfit-nav-bip-6.zpk) | [.zpk](https://raw.githubusercontent.com/just-era/amazfit-balance2-nav/watch-builds/dist/amazfit-nav-bip-max.zpk) |

</details>

#### Cara Alternatif via Komputer (Zeus CLI — Wajib untuk iOS / Jika QR Langsung Ditolak)
Pastikan **Node.js (v18+)** terpasang di komputer Anda:

```bash
# 1. Install Zepp Zeus CLI (cukup sekali)
npm install -g @zeppos/zeus-cli

# 2. Clone repo & masuk ke folder watch-zepp
git clone https://github.com/just-era/amazfit-balance2-nav.git
cd amazfit-balance2-nav/watch-zepp

# 3. Install dependency & jalankan preview QR (pilih target jam Anda)
npm install
zeus preview
```

Di HP Anda:
1. Buka aplikasi **Zepp** → **Profil** → **Pengaturan** → **Tentang** → ketuk logo **Zepp** 7× untuk mengaktifkan **Developer Mode**.
2. Masuk ke **Profil** → **Perangkat Anda** → **Developer Mode** → **Scan**.
3. Scan QR Code yang muncul di terminal `zeus preview` hingga aplikasi **Amazfit Nav** terpasang di jam.

> **Catatan Penting Developer:** Jangan meng-upgrade `@zeppos/zml` ke versi `0.0.50` — tetap gunakan `"@zeppos/zml": "0.0.43"` di [`watch-zepp/package.json`](watch-zepp/package.json) karena versi lebih baru memiliki bug upstream pada compiler `qjsc` Zepp OS.

---

### 3. Install Aplikasi Jam (Semua Seri Huawei Watch — v3.0)

Satu ekosistem Android Companion v3.0 juga mendukung **semua Huawei Watch** dengan 2 pilihan mode:

| Seri Huawei Watch | Proyek Watch di Repo | Mode Full-Screen Peta | Mode Notifikasi Instan |
| :--- | :--- | :---: | :---: |
| **Watch Fit 5 / Fit 5 Pro / Fit 4 / Fit 3** (`408×480` Kotak) | [`watch-huawei-lite/`](watch-huawei-lite/) | ✅ Wear Engine P2P + PNG | ✅ Langsung Jalan |
| **Watch GT 3 / GT 4 / GT 5 / GT 6 / Ultimate / D2** (`466×466` Bulat) | [`watch-huawei-lite/`](watch-huawei-lite/) | ✅ Wear Engine P2P + PNG | ✅ Langsung Jalan |
| **Watch 3 / Watch 4 / Watch 5 / Watch 6 (HarmonyOS 5+ NEXT)** | [`watch-huawei-arkts/`](watch-huawei-arkts/) *(+ Digital Crown zoom)* | ✅ `@kit.WearEngine` | ✅ Langsung Jalan |

👉 **Baca panduan lengkap langkah demi langkah (AppGallery Connect, Wear Engine, DevEco Studio & AppGallery Watch):**
**[docs/HUAWEI_SETUP.md](docs/HUAWEI_SETUP.md)**

---

### 4. Mulai Navigasi (Amazfit & Huawei Watch)
1. Buka **Amazfit Nav** di HP Android, cari tujuan (atau pilih **🏠 Rumah / 🏢 Kantor / ⭐ Favorit** / tekan lama peta).
2. Pilih jenis kendaraan (**🚗 Mobil**, **🏍️ Motor**, **🚶 Jalan**, atau **🚌 Bus**).
3. *(Opsional)* Tekan **`📥 Offline`** jika ingin menyimpan peta sepanjang rute untuk area tanpa sinyal.
4. Tekan **`▶ Mulai`**, lalu buka **Amazfit Nav** di jam **Amazfit** atau **Huawei Watch** Anda. Peta, panah belokan, rambu batas kecepatan, ETA, jarak, dan kecepatan akan langsung tampil *real-time*!

---

### 5. (Opsional) Mode Notifikasi Universal (GTR 1 / GTS 2e / Jam Lama / Lintas Merek)
Untuk jam yang tidak mendukung sideload aplikasi peta (seperti **Amazfit GTR 1 / GTR 2 / GTS 2e**, Xiaomi, Garmin) atau jika ingin langsung mencoba di **Huawei Watch** tanpa DevEco Studio:
1. Di aplikasi Android **Amazfit Nav**, tekan ikon **`⚙️`**.
2. Aktifkan **Notifikasi Belokan (Amazfit GTR 1 / Jam Lama)**.
3. Di aplikasi pendamping jam (**Zepp App** / **Huawei Health** / **Mi Fitness**): aktifkan izin penerusan notifikasi untuk aplikasi **Amazfit Nav**.

---

## Kredit & Layanan Open-Source

Seluruh data peta, pencarian, dan rute menggunakan layanan terbuka tanpa biaya:
- **[OpenStreetMap](https://www.openstreetmap.org/)** — Data & tile peta dunia
- **[Valhalla](https://valhalla.github.io/valhalla/)** & **[OSRM](http://project-osrm.org/)** — Mesin kalkulasi rute multi-kendaraan
- **[Photon](https://photon.komoot.io/)** & **[Nominatim](https://nominatim.org/)** — Pencarian alamat & autocomplete
- **[osmdroid](https://github.com/osmdroid/osmdroid)** — Komponen peta native Android
- **[Zepp OS & ZML](https://docs.zepp.com/)** — SDK & komunikasi BLE Side Service (Amazfit)
- **[Huawei Wear Engine & HarmonyOS SDK](https://developer.huawei.com/consumer/en/hms/huawei-wearengine/)** — P2P & Transfer File ke semua seri Huawei Watch

---

## Lisensi

Dirilis di bawah lisensi [MIT](LICENSE). Bebas digunakan, dimodifikasi, dan dibagikan kembali.
