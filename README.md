<div align="center">
  <br />
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/brand/masters/filome-horizontal-tonal-dark.svg" />
    <source media="(prefers-color-scheme: light)" srcset="docs/brand/masters/filome-horizontal-tonal-light.svg" />
    <img alt="FILOME — Film Local Time" src="docs/brand/masters/filome-horizontal-tonal-light.svg" height="72" />
  </picture>

  <p><strong>Watch on the commute. Scan QR. Continue on the couch.</strong></p>
  <p>Turn your Android phone into an instant, zero-config LAN media theater for your personal video library—no cables, no file copying, no cloud, no accounts.</p>

  <p>
    <a href="README.md"><strong>English</strong></a> &nbsp;·&nbsp;
    <a href="README.id.md">Bahasa Indonesia</a>
  </p>

  <p>
    <a href="https://github.com/mukrim0804/filome/releases/tag/v0.1.1-beta">
      <img src="https://img.shields.io/badge/Download%20Beta%20APK-v0.1.1--beta%20(11.42%20MB)-101010?style=for-the-badge&logo=android&logoColor=white" alt="Download Official Beta APK" />
    </a>
  </p>

  <p>
    <img src="https://img.shields.io/badge/Stage-Beta%20(Active%20Development)-F59E0B?style=flat-square" alt="Beta — Active Development" />
    <img src="https://img.shields.io/badge/Android-API%2026%2B-101010?style=flat-square&logo=android&logoColor=white" alt="Android API 26+" />
    <img src="https://img.shields.io/badge/Kotlin-Ktor%20CIO%20%2B%20Compose-101010?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin Ktor CIO + Compose" />
    <img src="https://img.shields.io/badge/Web%20Client-React%20%2B%20Vite%20%2B%20TS-101010?style=flat-square&logo=react&logoColor=white" alt="React + Vite + TS" />
    <img src="https://img.shields.io/badge/Tests-59%2F59%20Passing-10B981?style=flat-square" alt="59/59 Tests Passing" />
    <img src="https://img.shields.io/badge/License-Non--Commercial%20(All%20Rights%20Reserved)-71717A?style=flat-square" alt="Non-Commercial License" />
  </p>
</div>

> [!IMPORTANT]
> **Beta Status (`v0.1.1-beta` — Active Development):** FILOME is currently in public beta and under active development. Core local playback, HTTP Range streaming, subtitle studio, and cross-device watch-progress sync are functional, but expect ongoing refinements, device-specific edge cases, and upcoming features planned for `v0.2.0`.

> [!WARNING]
> **Official Anti-Piracy Statement:** The author (**Mukrim**) and **FILOME** strictly **do NOT support, encourage, endorse, or facilitate copyright infringement or digital piracy** in any form. FILOME is strictly a local personal media player and LAN streaming utility designed exclusively for **legally obtained, DRM-free, public-domain, Creative Commons, educational/course recordings, or personally created video files**. FILOME contains **no built-in media, no scrapers, no downloaders, no torrent clients, and no third-party streaming links**. Users are solely responsible for ensuring all files played with FILOME comply with applicable copyright laws.

---

## The Story Behind FILOME

Anyone who keeps personal video collections—such as legally purchased DRM-free films, offline study courses, lectures, travel footage, or family videos—on their Android phone knows the same everyday friction:

You start watching on the train or during a break on your phone. When you get home, you want to relax and continue on your **laptop or big screen**—not squint at a 6-inch display. Yet the usual workarounds feel absurdly heavy for something so simple:
- Plug in a USB cable and wait to copy gigabytes of video files back and forth,
- Upload private files to paid cloud storage, or
- Maintain a 24/7 desktop media server just to play files that are **already sitting in your pocket**.

**FILOME** (*Film Local Time*) was created to solve that exact problem.

Your Android phone is already always with you and always on. Instead of duplicating gigabytes across devices, FILOME turns your phone into **both an offline media player and a lightweight local LAN HTTP streaming server**. When you get home, open a browser on your laptop, scan a QR code from your phone, and press play—**picking up at the exact episode and second you left off**, with unified watch history across devices.

Even the **FILOME *Resume Seam* logo** reflects that story: a cinema monolith cleanly split at `60°`—the dimmed Zinc half represents what you already watched on the go, and the bright half represents continuing right where you left off.

---

## Try FILOME Now (Official Signed Beta APK)

No coding or build tools required. Download the official signed release APK directly from GitHub Releases:

- **Official Download:** **[GitHub Releases — `FILOME-v0.1.1-beta-android.apk`](https://github.com/mukrim0804/filome/releases/tag/v0.1.1-beta)** (`11.42 MB`, Signed Release APK, Android 8.0 / API 26+)
- **SHA-256 Checksum:** `20E0001C987DDAFD8C6F51175FC7D3374CE4322E2A722E2CEFFA9B0AAAC6CE23`
- **Signing Certificate SHA-256:** `1206c528df5de3afed6b05309fe340becabe85a42ae66e1210719ffa97c7c7bd`

### Quick Start (4 Steps)
1. **Install on Android:** Download `FILOME-v0.1.1-beta-android.apk` from the official GitHub Release link above, tap the file, and allow **"Install unknown apps"** for your browser/file manager if prompted. *(Never download FILOME APKs from unofficial third-party websites.)*
2. **Add Your Local Folders:** Open FILOME and tap **`+`** to grant read access to your local video folders via Android Storage Access Framework (SAF). FILOME **never modifies, moves, or deletes your real files**.
3. **Watch Offline & Start Local Server:** Watch directly in FILOME's built-in player on Android. When you want to continue on your laptop or TV over the same Wi-Fi, open the **Server** tab and tap **Start Server**.
4. **Scan QR & Continue:** Open the local Wi-Fi URL displayed in the app (e.g. `http://192.168.x.x:8080`) in Chrome, Edge, or Brave on your laptop. Tap **Scan QR from Laptop** on your phone (or enter the 6-digit PIN), then click **Resume Last** to continue from your exact timestamp.

---

## Core Principles

> **One Media Source, Multiple Devices, One Watch History.**

- **Zero-Copy Direct Play:** Streams straight from Android SAF (`content://` URIs via `ParcelFileDescriptor`) with full RFC 9110 HTTP Range (`200`, `206 Partial Content`, `416`, `HEAD`)—never duplicates files to cache or loads gigabytes into RAM.
- **Zero-Install Web Client:** The React + TypeScript web player is compiled and bundled *same-origin* inside the Android APK. Any laptop, tablet, or TV browser on the same Wi-Fi connects instantly with nothing to install.
- **100% Local & Private:** No cloud servers, no user accounts, no analytics, no telemetry. Your media never leaves your local Wi-Fi network.
- **Calm, Distraction-Free Interface:** Monochrome **Cal.com-inspired** design system (Light & Dark modes) paired with an **Always-Dark Cinema Player** (`#000000`) so your videos stay the hero.

---

## Feature Highlights

### Android App (Offline Player + Local Server Host)
- **Local Media3 ExoPlayer (5-Layer Dark Stage):** Left-side brightness gesture, right-side smooth continuous volume gesture, horizontal scrub, 25/50/25 double-tap skip, screen lock, aspect ratio (`Fit`, `Fill`, `Zoom`, `Stretch`), playback speed (`0.5x`–`2.0x`), auto-orientation based on video dimensions, and keyframe-accurate seeking.
- **Subtitle Studio:** Supports embedded subtitles and external `.srt`, `.vtt`, `.ass`, `.ssa` files with live timing delay sync, playback rate, font size, text/background color, opacity, vertical offset, and text outline.
- **Virtual Library Organization (Non-Destructive):** Create nested virtual folders (e.g., `Courses / Module 1`), scan SAF folders directly into a target folder, browse directories with an interactive **"Move Here"** directory picker, rename/remove virtual access without touching real storage files, and filter by watch status (`All`, `New`, `Watching`, `Watched`).
- **Built-In Server Control & Pairing:** One-tap `ForegroundService` Ktor CIO server with LAN IP & mDNS (`_filome._tcp.`), 6-digit one-time PIN, and built-in **Reverse QR Scanner** to approve browser logins straight from your phone.
- **Media Player Settings & Bilingual UI:** Full preferences sheet (default speed, skip interval `5/10/15/30s`, default aspect, auto-play next, resume toggle, auto-orientation, subtitle defaults) with instant **English & Indonesian** language switching.

### Bundled Web Client (Laptop / Desktop / TV Browser)
- **Playback-First Cinema View:** Clean, read-only library browser focused on instant continuation on bigger screens, complete with thumbnails, progress bars, watch history, Quick-Resume bar, and Light/Dark themes.
- **Reverse QR & 6-Digit PIN Auth:** Displays a live QR code for your phone to scan (or accepts a 6-digit PIN) and authenticates seamlessly via `HttpOnly` same-origin session cookies—so native `<video>` requests carry credentials automatically.
- **Live Audio Bridge for Non-Native Tracks (`AC-3` / `EAC-3`):** When a browser cannot decode an audio track natively, the Android host decodes it on the fly via `MediaCodec` into sample-accurate stereo PCM/WAV synced to the HTML5 `<video>` timeline.
- **Subtitle Conversion & VLC Fallback:** On-the-fly `.srt`/`.ass`/embedded subtitle → WebVTT conversion, local subtitle file import, keyboard shortcuts (`Space`, `J`/`L`, `←`/`→`, `↑`/`↓`, `M`, `F`, `C`, `[`/`]`), and one-click **Open in VLC (`.m3u`)** with scoped stream tickets.
- **Cross-Device Watch Sync:** Heartbeat every 5 seconds plus pause/seek sync backed by SQLite WAL on Android using **Last-Write-Wins (`updated_at`)** conflict resolution and automatic completion marking at `>= 90%`.

---

## Supported Formats & Browser Compatibility

### Media Containers, Codecs & Subtitles

| Category | Supported Formats | Notes |
|---|---|---|
| **Video Containers** | `.mp4`, `.m4v`, `.mkv`, `.webm`, `.mov`, `.avi`, `.ts`, `.m2ts` | Indexed via Android SAF (up to 6 folder levels deep, 5,000 files per root). |
| **Audio Files** | `.mp3`, `.m4a`, `.flac`, `.ogg`, `.wav` | Playable offline on Android and via browser streaming. |
| **Video Codecs** | `H.264 / AVC`, `VP8`, `VP9`, `AV1`, `H.265 / HEVC` | Direct Play via ExoPlayer (Android) and hardware decode in compatible browsers. |
| **Audio Codecs** | `AAC`, `Opus`, `Vorbis`, `MP3`, `FLAC`, `AC-3`, `EAC-3` | `AC-3`/`EAC-3` on Web use the **Live Audio Bridge** (`MediaCodec` → stereo WAV). `DTS` / `TrueHD` fall back cleanly to **Open in VLC (`.m3u`)**. |
| **Subtitles** | `.srt`, `.vtt`, `.ass`, `.ssa` (external & embedded MKV text) | Converted on-the-fly to WebVTT with UTF-8 support and XSS tag sanitization. *(Bitmap PGS/VobSub subtitles are not yet supported on Web.)* |

### Supported Browsers & Devices

| Platform / Browser | Compatibility | Details |
|---|---|---|
| **Android Host App** | **Full Support** (Android 8.0 / API 26+) | Native Media3 ExoPlayer offline playback + Ktor CIO LAN server. |
| **Chrome / Edge / Brave** *(Desktop & Android)* | **Recommended (Full Support)** | Best experience: MP4, WebM, **MKV**, H.264, VP9, AV1, HEVC (with GPU/OS HW decode), Live Audio Bridge, Subtitle Overlay, PiP, keyboard shortcuts. |
| **Safari** *(macOS / iPadOS / iOS)* | **Partial (MP4 / MOV)** | Smooth Direct Play for MP4/M4V/MOV (H.264/HEVC + AAC). MKV files should use **Open in VLC (`.m3u`)**. |
| **Mozilla Firefox** | **Partial (MP4 / WebM)** | Plays MP4/WebM (H.264/VP9/AV1 + AAC/Opus). Firefox does not natively support MKV or HEVC—FILOME automatically alerts you with a 1-click **Open in VLC (`.m3u`)** fallback. |
| **VLC / External Players** | **Universal Fallback** | One-click `.m3u` playlist download with scoped stream tickets for any exotic codec or container. |

---

## System Architecture

```mermaid
flowchart LR
    subgraph Phone["Android Phone (Single Source of Truth)"]
        SAF["SAF Storage<br/>(Personal Videos)"]
        DB["SQLite WAL<br/>(Library, Progress, Devices)"]
        EXO["Media3 ExoPlayer<br/>(Offline Playback)"]
        KTOR["Ktor CIO HTTP Server<br/>Range 206 · WebVTT · Audio Bridge · SPA"]
        SAF --> EXO
        SAF --> KTOR
        DB <--> EXO
        DB <--> KTOR
    end

    subgraph LAN["Local Wi-Fi / LAN (Zero Cloud)"]
        HTTP["Same-Origin HTTP<br/>HttpOnly Session Cookie"]
    end

    subgraph Client["Laptop / Tablet / TV Browser"]
        WEB["Bundled React + Vite Web Player<br/>Direct Play · Subtitle Overlay · Sync"]
        VLC["Optional External Player<br/>VLC (.m3u Scoped Ticket)"]
    end

    KTOR <--> HTTP
    HTTP <--> WEB
    HTTP -.-> VLC
```

---

## Building & Testing From Source (Developers)

### Prerequisites
- **JDK 17** (e.g., Android Studio embedded JBR 17)
- **Android SDK** (`compileSdk 34`, `minSdk 26`)
- **Node.js 20+** and `npm` (for building the bundled Web Client)

### 1. Build the Bundled Web Client
Vite outputs directly into `core-server/src/main/resources/web/` so Ktor serves it same-origin:

```bash
cd web-client
npm install
npm run build
cd ..
```

### 2. Run Pure-JVM Server & Android Unit Tests
```bash
# Core Ktor server tests (37 tests: HTTP Range 200/206/416, Auth, Sync, Subtitles, Catalog, Web SPA & Icons)
./gradlew :core-server:test

# Android unit tests (12 tests: SQLite WAL, natural sort, timeline alignment, folder indexer)
./gradlew :app:testDebugUnitTest
```

### 3. Build Android APK
```bash
# Local development debug build
./gradlew :app:assembleDebug

# Signed release build (requires local gitignored keystore.properties + .jks keystore)
./gradlew :app:assembleRelease
```
> **Windows tip:** If your system default Java is not JDK 17, pass `-Dorg.gradle.java.home="C:\Program Files\Android\Android Studio\jbr"` to `.\gradlew.bat`.

---

## Project Structure

```text
filome/
├── core-server/       # Pure Kotlin/JVM Ktor CIO server, HTTP Range engine, auth, sync, subtitles, 37 JVM tests
├── app/               # Native Android app (Jetpack Compose, Media3 ExoPlayer, ForegroundService, SAF, SQLite WAL)
├── web-client/        # React 19 + Vite + TypeScript SPA client & PWA icons (bundled into :core-server)
├── docs/brand/        # Official FILOME "Resume Seam" brand guidelines, vector master SVGs & Windows .ico assets
├── LICENSE            # FILOME Source-Available Non-Commercial License (All Rights Reserved)
├── README.md          # English documentation
└── README.id.md       # Indonesian documentation
```

---

## Roadmap

- [x] **v0.1.1-beta (Current):** Real-time seekbar pointer duration tooltip + smooth seek-on-release (Android & Web), proportional `FILL_CENTER` QR scanner camera aspect-ratio fix, contextual *Last Play* button (global at Root, scoped inside Folders, hidden when empty), on-demand SAF `.srt` auto-load on mobile with multi-charset detection (UTF-8/UTF-16/Windows-1252), and app-internal-only Volume (`exoPlayer.volume`) & Window Brightness controls.
- [x] **v0.1.0-beta:** Ktor CIO HTTP Range engine (`200`/`206`/`416`/`HEAD`), Android SAF zero-copy streaming, SQLite WAL persistence, Reverse QR + 6-digit PIN `HttpOnly` auth, cross-device watch progress sync (`>= 90%`), `.srt`/`.ass`/MKV → WebVTT, live AC-3/EAC-3 Audio Bridge, Cal.com monochrome UI rebuild, nested virtual folders + directory Move picker, Subtitle Studio, Settings (EN/ID), signed release build pipeline, and official *Resume Seam* brand identity.
- [ ] **v0.2.0 (Planned):**
  - Client-side WASM audio/MKV remux layer in browser (zero phone CPU load for non-native codecs).
  - Optional `filome.exe` Windows companion player (Tauri + `mpv` IPC with automatic watch-progress sync).
  - Additional interface languages beyond English & Indonesian.

---

## Official Disclaimer, Privacy & Security Guarantee

### 1. Anti-Piracy & Legal Use Statement
- **Zero Support for Piracy:** FILOME is developed strictly as an independent local media player and personal LAN streaming tool. The creator (**Mukrim**) does **not** condone, encourage, support, or facilitate copyright infringement or digital piracy in any way.
- **Bring Your Own Legal Media:** FILOME ships with zero media files, zero torrent/download engines, zero content scrapers, and zero links to external streaming sources. It only reads local files that you explicitly choose via Android's Storage Access Framework (SAF).
- **Intended Legal Use Cases:** Personal camera/phone recordings, family videos, offline study courses & lectures, Creative Commons / public-domain films, and legally purchased DRM-free personal media libraries.
- **User Responsibility:** Every user bears full and sole legal responsibility for ensuring that all media files accessed or streamed using FILOME comply with applicable copyright laws.

### 2. Privacy, Zero-Spyware & Data Security Guarantee
- **Zero Spyware, Zero Telemetry, Zero External Servers:** FILOME contains **no ad SDKs, no analytics, no tracking scripts, no keyloggers, and makes ZERO outbound connections to the internet**. All streaming, pairing, and watch-progress data stays 100% inside your device and local Wi-Fi network. Because this repository is source-available, all network behavior and permissions can be independently audited.
- **Minimal & Transparent Android Permissions (`AndroidManifest.xml`):**
  - `INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE` — strictly for hosting the local LAN HTTP server (`Ktor CIO`) and displaying your local Wi-Fi IP/mDNS address.
  - `FOREGROUND_SERVICE` & `POST_NOTIFICATIONS` — keeps the local server running **only when you explicitly press Start Server**, with a visible status bar notification and instant **Stop** button (never hides or runs stealthily).
  - `CAMERA` *(optional)* — activated strictly when you tap **Scan QR from Laptop** to approve a login; never records or transmits images.
  - **Scoped Storage Only (No Full-Disk Access):** FILOME does **not** request `MANAGE_EXTERNAL_STORAGE`. It can only read the exact folders/files you pick via the Android system picker, rejects path traversal, and revokes OS read permissions (`releasePersistableUriPermission`) when you remove a source—without ever modifying or deleting your real files.
- **Local Wi-Fi Security Notice:** Because local LAN IP streaming operates over plain `HTTP`, **only run the FILOME server on trusted private home Wi-Fi or your personal hotspot**—never on untrusted public Wi-Fi (cafés, airports, open networks). Always stop the server when finished and revoke unused paired devices from the **Server** tab.
- **Verify Official Builds Only:** Only install APKs downloaded from the official GitHub Releases page above and verify the published **SHA-256 checksum**. Never install modified or repacked APKs from unofficial third-party sites.

---

## License & Intellectual Property Notice

> **Copyright © 2026 Mukrim ([@mukrim0804](https://github.com/mukrim0804)). All Rights Reserved.**

This repository is published under the **[FILOME Source-Available Non-Commercial License](LICENSE)**:
- **Permitted:** Downloading the official APK from this GitHub Releases page for personal use, viewing the source code for learning/portfolio evaluation, and building strictly for **private, personal, non-commercial use**.
- **Strictly Prohibited (without prior written permission from Mukrim):** Any commercial use or monetization, redistributing/re-uploading binaries or APKs to app stores or third-party sites, rebranding/plagiarizing or claiming authorship of the codebase, UI, or product concept, and publishing derivative works.
- The name **FILOME** (*Film Local Time*), the **Resume Seam** logo mark, and all assets in `docs/brand/` remain the exclusive property of the author.
