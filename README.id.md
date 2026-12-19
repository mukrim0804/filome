<div align="center">
  <br />
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/brand/masters/filome-horizontal-tonal-dark.svg" />
    <source media="(prefers-color-scheme: light)" srcset="docs/brand/masters/filome-horizontal-tonal-light.svg" />
    <img alt="FILOME — Film Local Time" src="docs/brand/masters/filome-horizontal-tonal-light.svg" height="72" />
  </picture>

  <p><strong>Nonton di perjalanan. Scan QR. Lanjut di layar besar.</strong></p>
  <p>Ubah HP Android Anda menjadi bioskop lokal LAN tanpa konfigurasi untuk pustaka video pribadi Anda—tanpa kabel, tanpa copas file, tanpa cloud, tanpa akun.</p>

  <p>
    <a href="README.md">English</a> &nbsp;·&nbsp;
    <a href="README.id.md"><strong>Bahasa Indonesia</strong></a>
  </p>

  <p>
    <a href="https://github.com/mukrim0804/filome/releases/tag/v0.1.1-beta">
      <img src="https://img.shields.io/badge/Unduh%20APK%20Beta%20Resmi-v0.1.1--beta%20(11.42%20MB)-101010?style=for-the-badge&logo=android&logoColor=white" alt="Unduh APK Beta Resmi" />
    </a>
  </p>

  <p>
    <img src="https://img.shields.io/badge/Status-Beta%20(Tahap%20Pengembangan)-F59E0B?style=flat-square" alt="Beta — Tahap Pengembangan" />
    <img src="https://img.shields.io/badge/Android-API%2026%2B-101010?style=flat-square&logo=android&logoColor=white" alt="Android API 26+" />
    <img src="https://img.shields.io/badge/Kotlin-Ktor%20CIO%20%2B%20Compose-101010?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin Ktor CIO + Compose" />
    <img src="https://img.shields.io/badge/Web%20Client-React%20%2B%20Vite%20%2B%20TS-101010?style=flat-square&logo=react&logoColor=white" alt="React + Vite + TS" />
    <img src="https://img.shields.io/badge/Unit%20Test-59%2F59%20Lulus-10B981?style=flat-square" alt="59/59 Unit Test Lulus" />
    <img src="https://img.shields.io/badge/Lisensi-Non--Commercial%20(All%20Rights%20Reserved)-71717A?style=flat-square" alt="Lisensi Non-Commercial" />
  </p>
</div>

> [!IMPORTANT]
> **Status Beta (`v0.1.1-beta` — Masih Tahap Pengembangan):** FILOME saat ini berada pada tahap **Beta publik** dan masih terus dikembangkan secara aktif. Fitur inti pemutaran lokal, streaming HTTP Range, Subtitle Studio, dan sinkronisasi progres lintas perangkat sudah berjalan, namun penyempurnaan UX, penanganan edge-case perangkat, serta fitur `v0.2.0` masih dalam proses pengembangan.

> [!WARNING]
> **Pernyataan Resmi Anti-Pembajakan (*Official Anti-Piracy Statement*):** Pencipta (**Mukrim**) dan proyek **FILOME** secara tegas **TIDAK PERNAH mendukung, menganjurkan, memfasilitasi, maupun membenarkan pembajakan film atau pelanggaran hak cipta dalam bentuk apa pun**. FILOME hanyalah aplikasi pemutar media lokal dan utilitas streaming LAN pribadi yang dirancang khusus untuk **file video yang dimiliki secara sah, bebas DRM, domain publik, Creative Commons, materi belajar/kursus offline, atau rekaman pribadi Anda sendiri**. FILOME **tidak menyediakan konten, tidak memiliki scraper, tidak memiliki pengunduh/torrent, dan tidak menyediakan tautan streaming pihak ketiga**. Setiap pengguna bertanggung jawab penuh secara hukum atas legalitas seluruh file media yang disimpan dan diputar menggunakan aplikasi ini.

---

## Awal Mula & Cerita di Balik FILOME

Siapa pun yang menyimpan koleksi video pribadi di HP Android—seperti film bebas DRM yang dibeli secara legal, rekaman kursus/kuliah offline, dokumentasi perjalanan, atau video keluarga—pasti pernah merasakan kerepotan yang sama:

Saat di perjalanan atau waktu istirahat, Anda mulai menonton secara offline di HP. Begitu sampai di rumah, Anda ingin bersantai melanjutkannya di **laptop atau layar besar**—bukan terus menatap layar 6 inci. Namun solusi yang biasanya ada terasa terlalu ribet untuk kebutuhan sesederhana itu:
- Colok kabel USB lalu menunggu lama menyalin file video bergiga-giga bolak-balik,
- Mengunggah file pribadi ke layanan cloud berbayar, atau
- Menyalakan PC/server 24 jam hanya untuk memutar file yang **sudah ada di saku Anda sendiri**.

Dari situlah **FILOME** (*Film Local Time*) lahir.

HP Android adalah perangkat yang selalu bersama Anda dan selalu menyala. Alih-alih menyalin file bergiga-giga ke perangkat lain, FILOME mengubah HP Android Anda menjadi **pemutar media offline sekaligus server streaming HTTP lokal (LAN) yang ringan**. Begitu sampai di rumah, cukup buka browser di laptop, scan QR dari HP, lalu tekan play—**langsung berlanjut di episode dan detik terakhir Anda berhenti**, dengan histori tontonan yang tersinkron dua arah.

Filosofi ini juga tercermin di logo resmi **FILOME (*Resume Seam*)**: sebuah monolit layar sinema yang dibelah celah presisi `60°`—sisi kiri berwarna Zinc melambangkan bagian yang *sudah Anda tonton* di perjalanan, dan sisi kanan yang terang melambangkan momen *melanjutkan tontonan* tepat dari titik yang sama.

---

## Coba FILOME Sekarang (APK Release Beta Resmi)

Tidak perlu build kode atau menginstal tools developer. Unduh **Signed Release APK** resmi (bukan APK debug) langsung dari GitHub Releases:

- **Link Unduhan Resmi:** **[GitHub Releases — `FILOME-v0.1.1-beta-android.apk`](https://github.com/mukrim0804/filome/releases/tag/v0.1.1-beta)** (`11.42 MB`, Signed Release APK, minimal Android 8.0 / API 26+)
- **SHA-256 Checksum:** `20E0001C987DDAFD8C6F51175FC7D3374CE4322E2A722E2CEFFA9B0AAAC6CE23`
- **Signing Certificate SHA-256:** `1206c528df5de3afed6b05309fe340becabe85a42ae66e1210719ffa97c7c7bd`

### Panduan Coba Cepat (4 Langkah)
1. **Install di HP Android:** Unduh `FILOME-v0.1.1-beta-android.apk` dari halaman GitHub Releases resmi di atas, ketuk file APK, lalu izinkan **"Install unknown apps / Pasang aplikasi tidak dikenal"** pada browser atau file manager Anda jika diminta. *(Jangan pernah mengunduh APK FILOME dari situs pihak ketiga tidak resmi.)*
2. **Pilih Folder Video Lokal:** Buka FILOME dan tekan **`+`** untuk memberi izin baca ke folder video Anda melalui Android Storage Access Framework (SAF). FILOME **tidak pernah mengubah, memindahkan, atau menghapus file asli** di penyimpanan HP Anda.
3. **Tonton Offline & Nyalakan Server Lokal:** Putar video langsung di pemutar bawaan FILOME di HP. Saat ingin melanjutkan di laptop atau TV pada jaringan Wi-Fi yang sama, buka tab **Server** lalu tekan **Start Server**.
4. **Scan QR & Lanjut Nonton:** Buka alamat Wi-Fi lokal yang tampil di aplikasi (mis. `http://192.168.x.x:8080`) menggunakan Chrome, Edge, atau Brave di laptop. Tekan **Scan QR dari Laptop** di HP (atau masukkan PIN 6 digit), lalu klik **Lanjut Tonton** untuk melanjutkan tepat di detik terakhir.

---

## Prinsip Utama

> **Satu Sumber Media, Banyak Perangkat, Satu Histori Tontonan.**

- **Zero-Copy Direct Play:** Streaming langsung dari Android SAF (`content://` via `ParcelFileDescriptor`) dengan dukungan penuh HTTP Range RFC 9110 (`200`, `206 Partial Content`, `416`, `HEAD`)—tidak pernah menduplikasi file ke cache atau memuat file bergiga-giga ke RAM.
- **Zero-Install Web Client:** Web player (React + TypeScript) dibundel *same-origin* langsung di dalam APK Android. Browser apa pun di laptop, tablet, atau Smart TV pada Wi-Fi yang sama bisa langsung memutar tanpa menginstal aplikasi tambahan.
- **100% Lokal & Privat:** Tanpa server cloud, tanpa registrasi akun, tanpa pelacakan/telemetri. File Anda tetap sepenuhnya di jaringan Wi-Fi pribadi Anda.
- **Antarmuka Tenang & Fokus pada Tontonan:** Desain monokrom terinspirasi **Cal.com** (Mode Terang & Gelap) yang dipadukan dengan panggung **Player Gelap Permanen (`#000000`)** agar video tetap menjadi pusat perhatian.

---

## Fitur Utama

### Aplikasi Android (Pemutar Offline + Server Host Lokal)
- **Media3 ExoPlayer Lokal (5-Layer Dark Stage):** Gestur usap kecerahan di sisi kiri, gestur volume kontinu halus di sisi kanan, scrub timeline horizontal, double-tap kiri/kanan (25/50/25), kunci layar (*Screen Lock*), rasio layar (`Fit`, `Fill`, `Zoom`, `Stretch`), kecepatan putar (`0.5x`–`2.0x`), auto-orientasi otomatis sesuai dimensi video, dan seeking presisi.
- **Subtitle Studio Lengkap:** Mendukung subtitle tertanam maupun file eksternal `.srt`, `.vtt`, `.ass`, `.ssa` lengkap dengan pengaturan delay/sync, speed subtitle, ukuran font, warna teks & latar, transparansi, posisi vertikal, serta outline teks.
- **Organisasi Folder Virtual (Non-Destruktif):** Buat folder kosong bertingkat (mis. `Kursus / Modul 1`), scan folder SAF langsung masuk ke folder tujuan, pindahkan video/folder lewat browser direktori interaktif **"Pindahkan ke Sini"**, ubah nama/cabut akses FILOME tanpa menyentuh file asli di HP, serta filter status tonton (`Semua`, `Baru`, `Ditonton`, `Selesai`).
- **Kontrol Server & Pairing Instan:** Server `ForegroundService` Ktor CIO dengan deteksi IP LAN & mDNS (`_filome._tcp.`), PIN 6 digit sekali pakai, dan pemindai **Reverse QR bawaan** (HP memindai QR dari layar laptop).
- **Pengaturan Media Player & Bahasa:** Layar pengaturan lengkap (kecepatan default, interval lompat `5/10/15/30d`, rasio default, putar otomatis episode berikutnya, lanjutkan posisi terakhir, auto-orientasi, default subtitle) serta ganti bahasa instan **Indonesia & English**.

### Web Client Terbundel (Browser Laptop / Desktop / TV)
- **Fokus Lanjut Nonton (Read-Only Library):** Tampilan bersih khusus menonton di layar besar dengan thumbnail 16:9, progres bar, histori tontonan, tombol **Lanjut Tonton (Resume Last)**, serta mode Terang & Gelap.
- **Autentikasi Reverse QR & PIN 6 Digit:** Menampilkan QR langsung untuk dipindai HP (atau input PIN 6 digit), diamankan lewat cookie sesi `HttpOnly` *same-origin* sehingga elemen `<video>` otomatis membawa sesi tanpa token di URL.
- **Live Audio Bridge untuk Track Non-Native (`AC-3` / `EAC-3`):** Saat browser tidak mendukung codec audio secara native, HP host secara otomatis men-decode audio lewat `MediaCodec` menjadi aliran PCM/WAV stereo presisi yang tersinkron ke timeline `<video>`.
- **Konversi Subtitle & Fallback VLC:** Konversi `.srt`/`.ass`/subtitle tertanam → WebVTT secara on-the-fly, impor subtitle lokal, shortcut keyboard (`Space`, `J`/`L`, `←`/`→`, `↑`/`↓`, `M`, `F`, `C`, `[`/`]`), dan tombol **Open in VLC (`.m3u`)** dengan tiket stream terbatas.
- **Sinkronisasi Progres Lintas Perangkat:** Heartbeat tiap 5 detik + simpan saat pause/seek ke SQLite WAL di Android dengan mekanisme **Last-Write-Wins (`updated_at`)** dan penandaan selesai otomatis pada `>= 90%`.

---

## Spesifikasi Format File & Kompatibilitas Browser

### Container, Codec & Subtitle yang Didukung

| Kategori | Format yang Didukung | Catatan |
|---|---|---|
| **Container Video** | `.mp4`, `.m4v`, `.mkv`, `.webm`, `.mov`, `.avi`, `.ts`, `.m2ts` | Diindeks lewat Android SAF (hingga kedalaman 6 level folder, maks. 5.000 file per root). |
| **File Audio** | `.mp3`, `.m4a`, `.flac`, `.ogg`, `.wav` | Dapat diputar offline di Android maupun streaming via browser. |
| **Codec Video** | `H.264 / AVC`, `VP8`, `VP9`, `AV1`, `H.265 / HEVC` | Direct Play lewat ExoPlayer (Android) dan hardware decode di browser yang mendukung. |
| **Codec Audio** | `AAC`, `Opus`, `Vorbis`, `MP3`, `FLAC`, `AC-3`, `EAC-3` | `AC-3`/`EAC-3` di Web otomatis ditangani **Live Audio Bridge** (`MediaCodec` → WAV stereo). `DTS` / `TrueHD` diarahkan rapi ke **Open in VLC (`.m3u`)**. |
| **Subtitle** | `.srt`, `.vtt`, `.ass`, `.ssa` (eksternal & teks tertanam MKV) | Dikonversi on-the-fly ke WebVTT (UTF-8 + sanitasi tag XSS). *(Subtitle berbasis gambar PGS/VobSub belum didukung di Web.)* |

### Browser & Perangkat yang Didukung

| Platform / Browser | Dukungan | Keterangan |
|---|---|---|
| **Aplikasi Host Android** | **Dukungan Penuh** (Android 8.0 / API 26+) | Pemutar offline Media3 ExoPlayer + server LAN Ktor CIO. |
| **Chrome / Edge / Brave** *(Desktop & Android)* | **Direkomendasikan (Penuh)** | Pengalaman terbaik: MP4, WebM, **MKV**, H.264, VP9, AV1, HEVC (dengan HW decode OS/GPU), Live Audio Bridge, Subtitle Overlay, PiP, shortcut keyboard. |
| **Safari** *(macOS / iPadOS / iOS)* | **Parsial (MP4 / MOV)** | Direct Play mulus untuk MP4/M4V/MOV (H.264/HEVC + AAC). Untuk file MKV gunakan **Open in VLC (`.m3u`)**. |
| **Mozilla Firefox** | **Parsial (MP4 / WebM)** | Mendukung MP4/WebM (H.264/VP9/AV1 + AAC/Opus). Firefox tidak mendukung MKV & HEVC secara native—FILOME otomatis menampilkan peringatan & tombol 1-klik **Open in VLC (`.m3u`)**. |
| **VLC / Player Eksternal** | **Fallback Universal** | Unduh playlist `.m3u` 1-klik dengan tiket stream terbatas untuk codec/container non-standar apa pun. |

---

## Arsitektur Sistem

```mermaid
flowchart LR
    subgraph Phone["HP Android (Sumber Data Tunggal)"]
        SAF["Penyimpanan SAF<br/>(Video Pribadi)"]
        DB["SQLite WAL<br/>(Pustaka, Progres, Perangkat)"]
        EXO["Media3 ExoPlayer<br/>(Putar Offline di HP)"]
        KTOR["Server HTTP Ktor CIO<br/>Range 206 · WebVTT · Audio Bridge · SPA"]
        SAF --> EXO
        SAF --> KTOR
        DB <--> EXO
        DB <--> KTOR
    end

    subgraph LAN["Wi-Fi Lokal / LAN (Tanpa Cloud)"]
        HTTP["HTTP Same-Origin<br/>Cookie Sesi HttpOnly"]
    end

    subgraph Client["Browser Laptop / Tablet / TV"]
        WEB["Web Player React + Vite Terbundel<br/>Direct Play · Subtitle · Sync"]
        VLC["Player Eksternal Opsional<br/>VLC (.m3u Scoped Ticket)"]
    end

    KTOR <--> HTTP
    HTTP <--> WEB
    HTTP -.-> VLC
```

---

## Panduan Build & Testing dari Source Code (Developer)

### Prasyarat
- **JDK 17** (mis. Android Studio embedded JBR 17)
- **Android SDK** (`compileSdk 34`, `minSdk 26`)
- **Node.js 20+** dan `npm` (untuk build Web Client terbundel)

### 1. Build Web Client Terbundel
Vite otomatis membangun hasil produksi ke `core-server/src/main/resources/web/` agar disajikan *same-origin* oleh Ktor:

```bash
cd web-client
npm install
npm run build
cd ..
```

### 2. Jalankan Unit Test Server & Android
```bash
# Unit test server Ktor pure-JVM (37 tes: HTTP Range 200/206/416, Auth, Sync, Subtitle, Katalog, Web SPA & Ikon)
./gradlew :core-server:test

# Unit test Android (12 tes: SQLite WAL, natural sort, audio timeline alignment, folder indexer)
./gradlew :app:testDebugUnitTest
```

### 3. Build APK Android
```bash
# Build debug untuk pengembangan lokal
./gradlew :app:assembleDebug

# Build release bertanda tangan (memerlukan keystore.properties + .jks lokal yang ter-gitignore)
./gradlew :app:assembleRelease
```
> **Catatan Windows:** Jika Java default di sistem bukan JDK 17, tambahkan parameter `-Dorg.gradle.java.home="C:\Program Files\Android\Android Studio\jbr"` pada `.\gradlew.bat`.

---

## Struktur Proyek

```text
filome/
├── core-server/       # Server HTTP Ktor CIO pure Kotlin/JVM, Range engine, auth, sync, subtitle, 37 unit test
├── app/               # Aplikasi Android Native (Jetpack Compose, Media3 ExoPlayer, ForegroundService, SAF, SQLite WAL)
├── web-client/        # Web Client SPA React 19 + Vite + TypeScript & ikon PWA (dibundel ke :core-server)
├── docs/brand/        # Panduan resmi brand FILOME "Resume Seam", master vektor SVG & aset Windows .ico
├── LICENSE            # Lisensi FILOME Source-Available Non-Commercial (All Rights Reserved)
├── README.md          # Dokumentasi Bahasa Inggris
└── README.id.md       # Dokumentasi Bahasa Indonesia
```

---

## Peta Jalan (*Roadmap*)

- [x] **v0.1.1-beta (Saat Ini):** Tooltip preview durasi real-time di atas pointer seekbar + *seek-on-release* (Android & Web), perbaikan distorsi rasio kamera QR scanner (`FILL_CENTER`), tombol *Last Play* kontekstual (global di Root, terfilter khusus folder aktif, tersembunyi bila kosong), auto-load subtitle `.srt` on-demand di mobile (toleran huruf besar/kecil, spasi/karakter spesial, & multi-charset UTF-8/UTF-16/Windows-1252), serta kontrol Volume (`exoPlayer.volume`) & Brightness jendela murni internal aplikasi.
- [x] **v0.1.0-beta:** Mesin streaming HTTP Range Ktor CIO (`200`/`206`/`416`/`HEAD`), SAF zero-copy, SQLite WAL, autentikasi Reverse QR + PIN 6 digit (`HttpOnly`), sinkronisasi progres lintas perangkat (`>= 90%`), `.srt`/`.ass`/MKV → WebVTT, Live Audio Bridge AC-3/EAC-3, UI monokrom Cal.com, folder virtual bertingkat + browser direktori "Pindahkan ke Sini", Subtitle Studio, Pengaturan (ID/EN), build release bertanda tangan, serta identitas brand resmi *Resume Seam*.
- [ ] **v0.2.0 (Direncanakan):**
  - Layer audio/MKV WASM di sisi browser (beban CPU HP nol untuk codec non-native).
  - Pendamping desktop Windows opsional `filome.exe` (Tauri + `mpv` IPC dengan sinkronisasi progres otomatis).
  - Tambahan bahasa antarmuka selain Indonesia & Inggris.

---

## Pernyataan Resmi, Privasi & Jaminan Keamanan Data (*Disclaimer*)

### 1. Pernyataan Resmi Anti-Pembajakan & Penggunaan Legal
- **Tidak Mendukung Pembajakan:** FILOME dikembangkan murni sebagai aplikasi pemutar media lokal dan utilitas streaming LAN pribadi. Pencipta (**Mukrim**) **tidak pernah mendukung, mendorong, memfasilitasi, atau membenarkan pembajakan maupun pelanggaran hak cipta dalam bentuk apa pun**.
- **Hanya untuk Media Sah Milik Sendiri:** FILOME tidak menyertakan file video apa pun, tidak memiliki fitur pengunduh/torrent, tidak memiliki scraper konten, dan tidak menyediakan tautan ke situs eksternal. Aplikasi hanya membaca file lokal yang dipilih secara eksplisit oleh pengguna melalui Android Storage Access Framework (SAF).
- **Contoh Penggunaan yang Sah:** Video rekaman kamera/HP pribadi, dokumentasi keluarga, rekaman materi kuliah/kursus offline, film Creative Commons / domain publik, serta koleksi media bebas DRM yang diperoleh secara sah.
- **Tanggung Jawab Pengguna:** Setiap pengguna bertanggung jawab penuh secara pribadi dan hukum untuk memastikan bahwa seluruh file yang disimpan atau diputar dengan FILOME mematuhi hukum hak cipta yang berlaku.

### 2. Privasi, Bebas Spyware & Keamanan Data Pengguna
- **Nol Spyware, Nol Telemetri, Nol Server Eksternal:** FILOME **tidak mengandung SDK iklan, tidak ada analitik, tidak ada pelacak (tracker), tidak ada spyware/keylogger, dan melakukan NOL koneksi keluar ke internet**. Seluruh data streaming, autentikasi pairing, dan histori tontonan tersimpan 100% lokal di perangkat Anda dan jaringan Wi-Fi pribadi. Karena kode sumber terbuka untuk ditinjau (*source-available*), seluruh perilaku jaringan dan izin aplikasi dapat diaudit secara transparan.
- **Transparansi Izin Android Minimalis (`AndroidManifest.xml`):**
  - `INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE` — hanya digunakan untuk menjalankan server HTTP lokal LAN (`Ktor CIO`) dan membaca alamat IP Wi-Fi/mDNS lokal.
  - `FOREGROUND_SERVICE` & `POST_NOTIFICATIONS` — menjaga server tetap berjalan **hanya saat Anda menekan Start Server secara sadar**, lengkap dengan notifikasi status bar permanen dan tombol **Stop** instan (tidak pernah berjalan diam-diam di latar belakang).
  - `CAMERA` *(opsional)* — hanya aktif saat Anda menekan **Scan QR dari Laptop** untuk menyetujui login browser; tidak pernah merekam atau mengirim gambar.
  - **Akses Folder Terbatas SAF (Tanpa Akses Penuh Penyimpanan):** FILOME **tidak** meminta izin `MANAGE_EXTERNAL_STORAGE`. Aplikasi hanya bisa membaca folder/file yang Anda pilih lewat pemilih sistem Android, dilindungi anti path-traversal, dan otomatis mencabut izin baca OS (`releasePersistableUriPermission`) saat sumber dihapus dari FILOME—tanpa pernah mengubah atau menghapus file asli Anda.
- **Peringatan Keamanan Jaringan Wi-Fi Lokal:** Karena streaming IP lokal LAN berjalan di atas `HTTP`, **hanya jalankan server FILOME di jaringan Wi-Fi rumah pribadi atau hotspot pribadi Anda**—jangan jalankan di Wi-Fi publik yang tidak tepercaya (kafe, bandara, hotspot terbuka). Selalu matikan server setelah selesai menonton dan cabut perangkat lama yang tidak terpakai dari tab **Server**.
- **Unduh Hanya dari Sumber Resmi:** Hanya pasang APK yang diunduh langsung dari halaman GitHub Releases resmi di atas dan cocokkan **SHA-256 checksum**-nya. Jangan pernah memasang APK modifikasi/repack dari situs pihak ketiga mana pun.

---

## Lisensi & Perlindungan Hak Cipta

> **Hak Cipta © 2026 Mukrim ([@mukrim0804](https://github.com/mukrim0804)). Seluruh Hak Dilindungi (*All Rights Reserved*).**

Repositori ini diterbitkan di bawah **[FILOME Source-Available Non-Commercial License](LICENSE)**:
- **Diizinkan:** Mengunduh APK resmi dari halaman GitHub Releases repo ini untuk pemakaian pribadi, melihat kode sumber untuk evaluasi/portofolio, serta mem-build **khusus untuk penggunaan pribadi non-komersial** pada perangkat milik sendiri.
- **Dilarang Keras (tanpa izin tertulis resmi dari Mukrim):** Segala bentuk komersialisasi/monetisasi, mendistribusikan ulang atau mengunggah APK/build ke Play Store/App Store/situs pihak ketiga, mencatut/menyalin/mengganti merek (*rebranding*) atau mengklaim kode, antarmuka, maupun konsep produk sebagai karya sendiri, serta mempublikasikan karya turunan kepada pihak lain.
- Nama **FILOME** (*Film Local Time*), simbol & wordmark **Resume Seam**, serta seluruh aset di `docs/brand/` adalah hak eksklusif pencipta.
