# FILOME — Brand & Logo Guidelines

> Panduan ringkas pemakaian identitas visual **FILOME** (*Film Local Time*) untuk Android App, Web Client, Windows Desktop (`filome.exe`), dan GitHub.

---

## 1. Logo & Konsep Inti

- **Ide (1 kalimat):** Monolit layar sinema solid yang dibelah celah *negative space* 60° yang seragam (**Resume Seam**) — melambangkan tontonan lokal yang dijeda di HP lalu dilanjutkan tepat di detik terakhir pada laptop/TV.
- **Konstruksi:** Sudut luar widescreen `r=24` di atas kanvas `256×256`, sudut belahan tepat `60.00°`, keseimbangan massa optis 48,4% / 51,6%, hanya **16 anchor points** tanpa elemen tambahan di dalam celah. Wordmark **`FILOME`** dikonstruksi dari *vector path* geometris custom (tanpa `<text>`, diagonal `M` tepat `60.00°`, *overshoot* optis `O` ±3u).
- **Varian Lockup:**
  - **Horizontal (Utama):** Header Web UI, GitHub README, dokumentasi (`masters/filome-horizontal*.svg`).
  - **Stacked (Vertikal):** Splash screen, kartu promo, stiker (`masters/filome-stacked*.svg`).
  - **Symbol Only:** Android Adaptive Icon, favicon browser, Windows `.ico`, avatar (`masters/filome-symbol*.svg`).
  - **Wordmark Only:** Ruang sempit di mana simbol sudah muncul berdekatan (`masters/filome-wordmark.svg`).

---

## 2. Clear Space (Ruang Kosong Minimum)

Jaga area bebas tanpa teks, garis, atau elemen UI minimal **`1 × S`** di keempat sisi logo, di mana **`S` = lebar tegak lurus celah 60° Resume Seam** (~26 unit pada kanvas simbol `256×256`, atau setara **¼ tinggi huruf `FILOME`**). Nilai ini selalu berskala proporsional mengikuti ukuran logo.

---

## 3. Ukuran Minimum

| Varian | Layar (Screen) | Cetak (Print) | File yang Dipakai |
|---|---|---|---|
| **Horizontal Lockup** | 96 px lebar | 24 mm lebar | `filome-horizontal.svg` / `-reversed.svg` / `-tonal-*.svg` |
| **Stacked Lockup** | 64 px lebar | 18 mm lebar | `filome-stacked.svg` / `-reversed.svg` / `-tonal-*.svg` |
| **Symbol (Standar)** | 24 px | 6 mm | `filome-symbol.svg` / `-reversed.svg` / `-tonal-*.svg` |
| **Favicon / Micro** | **16 px** | — | Gunakan `filome-symbol-small.svg` / `web/favicon.svg` (1 warna, celah diperlebar ke 38u) |

---

## 4. Sistem Warna & Tonal Depth (100% Neutral Monochrome)

FILOME tetap 100% monokrom netral agar menyatu tenang dengan UI bergaya Cal.com/Linear dan membiarkan poster/thumbnail film tetap menjadi bintang utama. Tersedia 2 mode: **Pure Monochrome** (1 warna datar) dan **Tonal Zinc** (bagian kiri yang *sudah ditonton* sedikit diredupkan ke Zinc, bagian kanan yang *dilanjutkan* tetap kontras penuh — celah 60° tetap 100% bersih).

| Nama | Peran | HEX | RGB | CMYK (approx.) | Pantone (approx.) | Kontras |
|---|---|---|---|---|---|---|
| **Obsidian** | Primer (Tinta / Tile App Icon / Dark UI) | `#101010` | `16, 16, 16` | `0, 0, 0, 96` | Black 6 C | **19.0 : 1** di atas `#FFFFFF` |
| **Pure White** | Primer (Reversed di atas Obsidian) | `#FFFFFF` | `255, 255, 255` | `0, 0, 0, 0` | — | **19.0 : 1** di atas `#101010` |
| **Zinc 400** *(Tonal Dark)* | Bidang kiri (*watched*) di latar gelap | `#A1A1AA` | `161, 161, 170` | `20, 14, 10, 26` | Cool Gray 6 C | **7.47 : 1** di atas `#101010` (AAA) |
| **Zinc 500** *(Tonal Light)* | Bidang kiri (*watched*) di latar terang | `#71717A` | `113, 113, 122` | `24, 18, 12, 48` | Cool Gray 9 C | **4.82 : 1** di atas `#FFFFFF` (AA+) |

### Aturan Latar & Kompensasi Iradiasi
- **Latar Terang (`#FFFFFF` / abu-abu terang):** Gunakan `filome-*-light.svg` (Tonal Zinc `#71717A` + `#101010`) atau `filome-symbol.svg` / `filome-horizontal.svg` (Pure Obsidian `#101010`).
- **Latar Gelap (`#101010` / `#111111` / always-dark player):** Selalu gunakan varian `-reversed.svg` atau `-tonal-dark.svg` — geometrinya sudah ditipiskan 2u di sisi luar dan celahnya dilebarkan +3u untuk mengompensasi efek optis *irradiation* (putih di atas hitam tampak lebih tebal).
- **Ukuran mikro (16px favicon), cetak 1 tinta, & Android 13+ Monochrome Themed Icon:** Selalu pakai **Pure Monochrome 1 warna** (`filome-symbol-small.svg` / `ic_launcher_monochrome.svg`).
- **Di atas foto/poster film:** Gunakan versi putih di area gelap yang tenang, atau tampilkan di dalam tile Obsidian (`filome-app-icon-obsidian*.svg`).

---

## 5. Tipografi Pendamping

- **Wordmark `FILOME`:** Path vektor permanen — **jangan pernah mengetik ulang** sebagai teks biasa di header/banner logo.
- **UI Headings:** **Cal Sans** (lisensi terbuka **SIL Open Font License 1.1**, aman untuk open-source & komersial).
- **UI Body & Metadata:** `Inter`, `Geist`, atau system UI sans (`system-ui, -apple-system, "Segoe UI", sans-serif`).

---

## 6. Panduan File per Platform (Siap Integrasi)

| Platform | Folder / File di `filome-kit/` | Catatan Integrasi |
|---|---|---|
| **Android App** | `android/ic_launcher_foreground.svg` *(Pure Mono)* · `ic_launcher_foreground_tonal.svg` *(Tonal Zinc)* · `ic_launcher_background.svg` (`#101010`) · `ic_launcher_monochrome.svg` · `ic_launcher_playstore_512.png` · `ic_launcher_playstore_tonal_512.png` | Import ke Android Studio *Vector Asset* (`108×108dp`, aman di dalam lingkaran 66dp). Pilih foreground Pure Mono atau Tonal Zinc sesuai selera; tetap pakai `ic_launcher_monochrome.svg` untuk Android 13+ Themed Icon. |
| **Web Client / PWA** | `web/favicon.svg`, `favicon.ico`, `favicon-16/32/48.png`, `apple-touch-icon.png`, `icon-192.png`, `icon-512.png`, `maskable-512.png`, `site.webmanifest`, `head-snippet.html` | Salin ke folder `public/` Web Client dan tempel tag dari `head-snippet.html` ke `<head>`. |
| **Windows (`filome.exe`)** | `windows/filome.ico` *(Pure Mono)* · `windows/filome-tonal.ico` *(Tonal Zinc)* | Keduanya sudah multi-resolusi lengkap `16, 24, 32, 48, 64, 128, 256 px` di atas tile obsidian. |
| **Web/App Header & Docs** | `masters/filome-horizontal*.svg` & `filome-stacked*.svg` | Tersedia Pure Mono & Tonal Zinc untuk Light dan Dark mode (bisa dipasang di GitHub README dengan `<picture>` `prefers-color-scheme`). |
| **Digital High-Res** | `digital/*-1200.png`, `digital/*-1024.png`, `digital/*-800.png` | PNG resolusi tinggi siap pakai untuk GitHub avatar, release notes, dan showcase. |

---

## 7. Yang Perlu Dihindari (*Don'ts*)

- Jangan menaruh garis, ikon, atau elemen tambahan di dalam celah *negative space* 60°.
- Jangan meregangkan (*stretch*), memiringkan, atau memutar logo (sudut 60° sudah dikunci presisi).
- Jangan menambahkan gradien, neon glow, drop shadow, atau warna hiburan ramai (merah, oranye, ungu, kuning) di luar palet netral resmi.
- Jangan mengubah proporsi/jarak antara simbol dan wordmark `FILOME`, atau mengetik ulang wordmark dengan font standar.
- Jangan menukar warna Zinc: `#A1A1AA` khusus latar gelap (kontras di putih rendah), `#71717A` khusus latar terang.

---

## 8. Catatan Serah Terima (*Handover & Open Items*)

- **Hasil Audit:** Seluruh master SVG (`masters/*.svg`, baik Pure Mono maupun Tonal Zinc) lolos `svg_audit.py` dengan skor **99–100/100** (nol `<text>`, nol filter/raster, sudut tepat `60.00°`, hanya 16 anchor points pada simbol).
- **Verifikasi Visual:** Seluruh varian (16px pixel test, dark obsidian tile, Tonal Zinc dark & light, blur, mirror/rotate 180°, shelf test `media-entertainment`, dan 8 slide presentation board) telah dirender via headless Chrome dan diperiksa visual.
- **Tindakan Sebelum Rilis Publik:** Lakukan *reverse image search* dan cek basis data merek dagang (PDKI / USPTO / EUIPO) untuk kepastian hukum sebelum rilis komersial/Play Store; untuk cetak fisik, lakukan *proof* Black 6 C & Cool Gray 6 C / 9 C.
