<p align="center">
  <img src="MirrorByRahulWeb/site/public/assets/logo.png" alt="Castly BY RAHUL ROSHIYA" width="160" />
</p>

<h1 align="center">Castly — BY RAHUL ROSHIYA</h1>

<p align="center">
  <strong>Ultra-Low Latency Wireless Screen Mirroring &bull; Lock-Safe Hardware Video Casting &bull; Phone-as-TV-Drive &bull; Private Night Mode</strong><br/>
  Engineered for Android Mobile &amp; Android TV &bull; Built by <strong>Rahul Roshiya</strong> (<a href="https://www.instagram.com/r0shiya.rahul/">@r0shiya.rahul</a>)
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Android_Phone-Kotlin_%2B_Jetpack_Compose-FF4D2E?style=for-the-badge" alt="Phone Stack" />
  <img src="https://img.shields.io/badge/Android_TV-MinSDK_21_%E2%80%A2_Low_RAM_Optimized-E5B95C?style=for-the-badge" alt="TV Support" />
  <img src="https://img.shields.io/badge/Transport-Binary_UDP_H.264_%2B_AAC-2ECC8F?style=for-the-badge" alt="UDP Low Latency" />
  <img src="https://img.shields.io/badge/Web_Portal-React_%2B_Vite_%2B_Three.js-060506?style=for-the-badge" alt="Web Stack" />
</p>

---

## Executive Overview

**Castly** is a custom wireless display, hardware media-casting, and TV companion ecosystem engineered to eliminate the buffering, frame-queue drift, and sluggish performance common in generic TCP/Miracast casting apps—particularly on resource-constrained Android TV hardware (as low as 512 MB RAM).

Designed around a clean **4-tab Phone interface** (`Mirror`, `Cast`, `Drive`, `Remote`) and a streamlined **Obsidian & Gold TV receiver**, Castly delivers studio-grade living-room performance while leaving your television's stock Miracast package untouched.

### Why Castly Stands Apart
- **Zero-Buffer Binary UDP Engine:** Streams hardware-encoded H.264 video and AAC audio over low-overhead UDP packets with PTS timestamp synchronization and automatic stale-frame dropping so latency never accumulates.
- **Game / Cinema Ultra-Low Latency Preset:** Switches capturing to 60 fps low-jitter mode and disables TV standby animations on command for responsive fast-motion playback.
- **Lock-Safe Hardware Video Casting:** Hands gallery files (via port `8925` HTTP `206` Byte-Range streaming) or web streams directly to the TV's native Media3 ExoPlayer—allowing you to lock your phone screen or switch apps with zero playback interruption.
- **Universal Stream & Player Extraction:** Automatically extracts direct `.m3u8` (HLS), `.mpd` (DASH), and `.mp4` streams—including embedded players (`JWPlayer`, `LuluVideo`, `Video.js`, `Plyr`, `<iframe>` embeds) and normalized social links—forwarding required `Referer`, `Origin`, `Cookie`, and `User-Agent` headers straight to TV ExoPlayer.
- **Private Night Mode with 200% Audio Boost:** Mutes the television completely while routing synchronized movie audio directly to phone speakers or Bluetooth earbuds, enhanced via Android `LoudnessEnhancer` (`100%–200%` gain).
- **Phone-as-TV-Drive (Zero TV Storage):** Hosts phone videos, photos, and APK installers over your local network so the TV streams or installs them on demand without consuming scarce internal TV storage.
- **1-Tap TV Memory Speedup & Vault:** Reclaims background caches, cleans leftover APKs, browses attached USB drives, and preserves the last 10 pushed clipboard items in a D-Pad-friendly TV Vault.
- **Direct 1-Phone Hotspot Support:** Operates over either shared Home Wi-Fi or a direct Phone Personal Hotspot with no router or internet connection required.

---

## Visual Showcase

### 🌐 Official Web Portal & Companion Studio
<p align="center">
  <img src="docs/screenshots/web-castly.png" alt="Castly Official Web Portal" width="100%" />
</p>

### 📺 Live Android TV Interface

| TV Standby, QR Pairing & Live RAM/Storage HUD | Storage Cleaner, RAM Boost, USB & Clipboard Vault |
| :---: | :---: |
| <img src="docs/screenshots/tv-home.png" alt="Castly TV Home Standby" width="100%" /> | <img src="docs/screenshots/tv-vault.png" alt="Castly TV Cleaner and Vault" width="100%" /> |
| **Phone-as-TV-Drive Explorer (Zero TV Storage)** | **Hardware Media3 ExoPlayer Video Cast HUD** |
| <img src="docs/screenshots/tv-drive.png" alt="Castly Phone Drive Explorer on TV" width="100%" /> | <img src="docs/screenshots/tv-cast-player.png" alt="Castly TV Video Player HUD" width="100%" /> |

<p align="center">
  <img src="docs/screenshots/tv-about.png" alt="Castly Creator About and Instagram QR Modal" width="60%" />
</p>

---

## Feature Specifications

### 📱 Phone Companion Application (`Castly-Phone.apk`)
Built with **Kotlin** and **Jetpack Compose (Material 3)** featuring a streamlined 4-tab navigation architecture:

| Tab | Capabilities |
| :--- | :--- |
| **1. Mirror** | Dual-mode TV discovery (Wi-Fi + 1-Phone Hotspot), QR pairing, Screen Mirroring (`MediaProjection`), **Game / Cinema Ultra-Low Latency Preset**, Privacy Curtain toggle, and **4-Way Audio Routing** (`TV Only`, `Phone Only`, `Both Devices`, `Mute All`). |
| **2. Cast** | Gallery video picker, universal URL & player stream extractor (`.mp4`, `.m3u8`, `.mpd`, JWPlayer, LuluVideo, YouTube/Shorts, Reels), interactive timeline scrubber, Playback Queue, Sleep Timer, and **Private Night Mode + Night Audio Boost Slider (`100%–200%`)**. |
| **3. Drive** | **Phone-as-TV-Drive** HTTP file streamer (`port 8925`), **Quick Send** (`APK` auto-installer handoff, downsampled fullscreen `Photo` viewer, `File` transfer), live **TV RAM & Storage telemetry**, **1-Tap TV Speedup**, and **Remote TV App Launcher**. |
| **4. Remote** | Native **D-Pad Remote**, **Air Mouse Trackpad** (with haptic feedback & two-finger Back gesture), **Voice-to-TV Microphone** speech typing, clipboard text push, TV Volume control, Audio Sync fine-tuning slider, and Creator About panel (`@r0shiya.rahul`). |

### 📺 Smart TV Receiver (`Castly-TV.apk`)
Built cleanly alongside existing firmware (`com.rahulop.auramirrortv`, preserving `com.hisilicon.miracast`):
- **Connected Device Telemetry:** Displays the paired Phone's model name, IP, and connection mode upon handshake.
- **Floating Mini HUD:** Toggleable corner telemetry pill (`HUD: On/Off`) showing real-time Free RAM and Free Storage.
- **Low-RAM ExoPlayer Protection:** Automatically constrains adaptive HLS/DASH track selection to `1280×720` on TVs with `<= 700 MB` RAM for stutter-free playback.
- **TV Storage Cleaner & Vault (`TvVaultActivity`):**
  - *Cleaner & RAM*: Scans leftover `.apk` installers in `Downloads` plus temp caches and provides 1-click RAM boosting.
  - *Downloads & USB*: Browses internal `Downloads` and external USB storage to install APKs, open media, or delete files.
  - *Apps Manager*: Lists user-installed packages sorted by footprint with Open, Clear Cache/Info, and Uninstall actions.
  - *Clipboard Vault*: Stores the latest 10 texts or URLs pushed from the Phone for fast reuse on TV.

---

## Architecture & Repository Structure

```text
Castly/
├── AuraMirror/
│   ├── protocol/                    # Binary UDP packet definitions & shared ports (8920–8926)
│   ├── phone/                       # Castly Phone app (Jetpack Compose Material 3)
│   │   ├── MirrorSenderService.kt        # H.264 + AAC MediaProjection UDP low-latency sender
│   │   ├── CastSessionService.kt         # Lock-safe casting + LoudnessEnhancer Night Boost
│   │   ├── LocalMediaHttpServer.kt       # Port 8925 HTTP/1.1 Byte-Range & Phone Drive server
│   │   └── VideoStreamSniffer.kt         # Stream & embedded player extractor
│   └── tv/                          # Castly TV receiver (minSdk 21, Media3 ExoPlayer)
│       ├── TvMainActivity.kt             # Receiver UI, Low-Latency toggle & Speedup handler
│       ├── VideoCastController.kt        # Header-aware ExoPlayer with low-RAM 720p cap
│       ├── TvVaultActivity.kt            # Cleaner, USB Explorer, Apps & Clipboard Vault
│       ├── TvPhoneDriveActivity.kt       # Zero-storage Phone Drive browser on TV
│       └── TvMemoryGuard.kt              # System cache & background process RAM optimizer
├── MirrorByRahulWeb/
│   ├── site/                        # React + TypeScript + Tailwind + Three.js + GSAP web source
│   └── dist/                        # Production static site bundle & APK downloads
├── docs/screenshots/                # Verified TV & Web screenshots
├── .github/workflows/deploy-pages.yml # Automated GitHub Pages deployment workflow
├── Castly-Phone.apk                 # Signed release Phone APK
└── Castly-TV.apk                    # Signed release TV APK
```

---

## Hosting the Web Portal (GitHub Pages)

Automated deployment is pre-configured via `.github/workflows/deploy-pages.yml`:
1. Push this repository to the **`main`** branch on GitHub.
2. Navigate to **Repository Settings → Pages**.
3. Set **Build and deployment → Source** to **GitHub Actions**.
4. GitHub automatically builds `MirrorByRahulWeb/site` and publishes `MirrorByRahulWeb/dist` (including direct APK download endpoints).

### Local Web Development
```bash
cd MirrorByRahulWeb/site
npm install
npm run dev      # Start local Vite development server
npm run build    # Generate production bundle in ../dist
```

---

## Building Android APKs from Source

```bash
cd AuraMirror
./gradlew :phone:assembleRelease :tv:assembleRelease
```

Release APK outputs:
- `AuraMirror/phone/build/outputs/apk/release/phone-release.apk` (`Castly-Phone.apk`)
- `AuraMirror/tv/build/outputs/apk/release/tv-release.apk` (`Castly-TV.apk`)

---

## Creator

<p align="center">
  Designed &amp; Engineered by <strong>Rahul Roshiya</strong><br/>
  Instagram: <a href="https://www.instagram.com/r0shiya.rahul/"><strong>@r0shiya.rahul</strong></a>
</p>
