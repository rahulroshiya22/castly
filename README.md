<p align="center">
  <img src="MirrorByRahulWeb/site/public/assets/logo.png" alt="Castly BY RAHUL ROSHIYA" width="140" />
</p>

<h1 align="center">Castly — BY RAHUL ROSHIYA</h1>

<p align="center">
  <strong>Zero-Lag Wireless Screen Mirror, Lock-Safe Video Caster, Phone-as-TV-Drive & TV Optimizer</strong><br/>
  Built for Android Phone + Android TV &bull; Creator: <a href="https://www.instagram.com/r0shiya.rahul/">@r0shiya.rahul</a>
</p>

---

## Key Features

### Phone App (`AuraMirror/phone` — `Castly-Phone.apk`)
- **4-Tab Simple User Menu**: Cleanly organized into **Mirror**, **Cast**, **Drive**, and **Remote**.
- **Zero-Lag UDP Screen Mirror**: Hardware H.264 + AAC streaming with Wi-Fi & 1-Phone Personal Hotspot support.
- **Game / Cinema Ultra-Low Latency Preset**: 60 fps low-latency mode with tight IDR sync that disables background TV animations.
- **Lock-Safe Video Cast + Universal Player Extractor**:
  - Cast local gallery videos via port `8925` HTTP Byte-Range server (lock your phone screen safely).
  - Extracts playable `.m3u8`, `.mpd`, and `.mp4` streams from links (including JWPlayer, LuluVideo, HTML5 players, YouTube/Shorts, and Reels) and forwards `Referer` / `Origin` / `Cookie` / `User-Agent` headers.
- **Private Night Mode + Audio Boost (`100%–200%`)**: Mute TV completely while streaming synced audio privately to Phone speakers or Bluetooth earbuds with `LoudnessEnhancer` boost.
- **Phone-as-TV-Drive (Zero TV Storage)**: Stream videos, view photos, or install APKs hosted directly from your Phone without filling limited TV storage.
- **Quick Send Hub & 1-Tap TV Speedup**: Send APKs/Photos/Files directly to TV, launch TV apps, or trigger `1-Tap Speedup` remotely.
- **Remote + Voice-to-TV Mic**: D-Pad, Air Mouse trackpad, and 🎙 Voice-to-TV speech typing.

### TV App (`AuraMirror/tv` — `Castly-TV.apk`)
- **Hardware Media3 ExoPlayer + UDP Receiver**: Low-RAM tuned (`minSdk 21`, 720p stream cap on `<= 700 MB` RAM boxes).
- **Connected Device Banner & Floating RAM/Storage Mini HUD**.
- **TV Storage Cleaner, Downloads/USB Vault, Apps Manager & Clipboard History** (`TvVaultActivity`).
- **Phone-as-TV-Drive Explorer** (`TvPhoneDriveActivity`).
- **1-Tap RAM Boost & Cache Guard** (`TvMemoryGuard`).
- Preserves stock TV Miracast (`com.hisilicon.miracast`) untouched.

### Web Portal (`MirrorByRahulWeb/`)
- React + TypeScript + Tailwind + Framer Motion + GSAP landing page with direct APK download endpoints (`downloads/Castly-Phone.apk` & `downloads/Castly-TV.apk`).

---

## Project Structure

```text
.
├── AuraMirror/
│   ├── protocol/          # Shared binary UDP & control constants (ports 8920-8926)
│   ├── phone/             # Castly Android Phone app (Jetpack Compose Material 3)
│   └── tv/                # Castly Android TV app (Media3 ExoPlayer + UDP receiver)
├── MirrorByRahulWeb/
│   ├── site/              # Vite + React + TypeScript web source
│   └── dist/              # Built production static site ready for hosting
├── Castly-Phone.apk       # Signed release Phone APK
└── Castly-TV.apk          # Signed release TV APK
```

---

## Hosting the Website

### GitHub Pages (Included Workflow)
This repository includes `.github/workflows/deploy-pages.yml`:
1. Push to `main`.
2. In **GitHub → Settings → Pages**, set **Source** to **GitHub Actions**.
3. Your site deploys automatically from `MirrorByRahulWeb/site`.

### Local Preview
```bash
cd MirrorByRahulWeb/site
npm install
npm run build
```

---

## Building the Android APKs

```bash
cd AuraMirror
./gradlew :phone:assembleRelease :tv:assembleRelease
```
