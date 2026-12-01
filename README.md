# SwayInk

SwayInk (v1.2.0) is an open-source, cross-platform animated drawing, collaborative Co-Draw, and motion studio for **Android** (phones & tablets with S Pen / stylus support), **Linux**, and **Windows**.

It combines instant procedural stroke animation ("boiling line" / wiggle art), stackable pivot-anchored layer transforms, trace-ready photo layers, frame-by-frame animation with onion skinning, **global real-time Co-Draw for 2–8 participants** (default 4) across Android, Linux, and Windows, multi-brand stylus system guidance, 5-language localization, atomic autosave, and watermark-free export.

## Key Capabilities

### 1. Real-Time Collaborative Drawing (Co-Draw · 2–8 Participants Worldwide)
- **Join From Anywhere (End-to-End Encrypted Room Codes):** Open an **Internet (Room Code)** session (`E-XXXXXX`) with zero port forwarding or VPNs required. All packets are compressed and encrypted end-to-end with AES-256-GCM using a key derived from the room code and relayed over TLS MQTT brokers across **Android**, **Linux**, and **Windows**.
- **Local Wi-Fi (LAN) Mode:** Also supports direct zero-internet same-Wi-Fi collaboration via UDP auto-discovery (`27183`) and direct `IP:Port` TCP sync (`27182`).
- **Flexible Participant Cap (Default 4, Adjustable 2–8):** Choose 2 to 8 artists when opening a room, or update the participant limit live while hosting.
- **Per-Peer Sync & Undo:** Streams live stroke previews and named peer cursors with optional room PIN protection, chunked document sync on join, and per-artist stroke undo without reverting other participants' work.

### 2. Multi-Brand Stylus Guidance & Smart Tablet/Phone Input (Android)
- **Built-In Brand & OS Stylus Guide:** One-tap system settings launcher and step-by-step instructions covering **Samsung S Pen (Air Command / Air Actions)**, **Xiaomi Smart Pen**, **Honor / Huawei Pencil**, and **Lenovo / Android 14+ USI** stylus button & hover conflicts, plus a one-time dismissible tip banner when a Samsung device is detected.
- **Smart Input Detection (`AUTO_SMART` default):** Non-stylus tablets and phones draw smoothly with touch right out of the box, while palm rejection automatically activates when a stylus/S Pen event arrives.
- **Full Stylus Hardware Pipeline:** Pressure curve (`gamma`), tilt & orientation response, air-hover brush preview, `input-motionprediction` low-latency tip prediction, 8-slot Radial Quick Menu, multi-touch gestures, and left-handed mode.

### 3. Native Desktop Studio (Linux & Windows)
- **Compose Multiplatform Desktop + Skiko:** Dedicated `:desktop` application sharing the exact pure-Kotlin `:shared` engine, 20 procedural & expressive brushes, motion transforms, GIF encoder, Co-Draw engine, 8 Material You tonal themes, and 5 languages (`TR`, `EN`, `JA`, `ZH`, `RU`).
- **Desktop Ergonomics & Shortcuts:** Mouse + drawing tablet pressure support, scroll-wheel cursor zoom, middle/right/`Space`+drag canvas pan, photo reference import, native Open/Save dialogs for PNG, JPG, and Animated GIF export, and keyboard shortcuts (`Ctrl+Z` / `Ctrl+Y` / `B` / `E` / `I` / `[` `]` / `0` / `Space`).

### 4. Layer Motion, Frame Animation & 20 Brushes
- **20 Procedural & Expressive Brushes:**
  - **Classic:** Graphite Pencil, Ink G-Pen, Wax Crayon, Charcoal, Chisel Marker, Watercolor Wash.
  - **Animated:** Wiggle Ink, Wave Liquid, Pulse Breath, Frame Echo, Electric Neon, Sparkle Dust, Chromatic Flow, Bubble Pop, Marching Stitch, Flame Ember, Orbit Ribbon.
  - **Effects & Erasers:** Pixel Retro, Hard Eraser, Soft Eraser.
- **Pivot-Anchored Transforms & Boiling Lines:** Stack **Swing**, **Bounce**, **Zoom Pulse**, **Float**, **Shake**, **Spin**, and **Orbit** alongside per-layer boiling lines, multi-frame animation, and onion skinning.
- **Compliant Streaming GIF89a + MP4/PNG/JPG Export:** Adaptive per-frame palette quantization, spec-compliant LZW bit-width expansion and clear-code resets, streaming file output, and Android MediaStore integration.

## Architecture

Multi-module Gradle build (`:shared`, `:app`, `:desktop`):

- `shared` (`com.swayink.studio.core.*`, `i18n`, `export`): Pure Kotlin models, 20-brush catalog, `MotionMath`, `StrokeSmoother`, `ColorMath`, streaming `GifEncoder`, `ExportConfig`, 5-language `StudioStrings`, LAN Co-Draw (`CollabRoomHost`, `CollabRoomClient`, `LanRoomDiscovery`), and Global E2EE Internet Co-Draw (`CollabRelayCrypto`, `SimpleMqttClient`, `CollabRelayHost`, `CollabRelayClient`). Zero `android.*` dependencies.
- `app`: Android application (API 26–35) with hardware-accelerated Canvas renderer, S Pen hardware pipeline, multi-brand stylus guide (`StylusBrandGuideDialog`), Android Co-Draw UI (`CollabDialog`), MP4/GIF/PNG/JPG export (`MediaExportManager`), and in-app GitHub updater.
- `desktop`: Compose Multiplatform Desktop application with Skia/Skiko renderer (`DesktopBrushStrokeRenderer`, `DesktopSceneRenderer`), cross-platform storage (`%APPDATA%\SwayInk` / `~/.local/share/swayink`), Global & LAN Co-Draw host/client, and native desktop packagers.

## Building & Packaging

Requires JDK 17+ and Android SDK (API 35) for Android builds.

```bash
# Run shared unit tests, Android unit tests, and Desktop tests
./gradlew :shared:test :app:testDebugUnitTest :desktop:test --no-daemon

# Build Android release APK
./gradlew :app:assembleRelease --no-daemon

# Build Desktop distributable app & standalone uberjar for the current OS (Linux / Windows)
./gradlew :desktop:createDistributable :desktop:packageUberJarForCurrentOS --no-daemon
```

Signed Android release APK output (when `signing/keystore.properties` or `SWAYINK_KEYSTORE_*` environment variables are configured):
- `app/build/outputs/apk/release/SwayInk-v1.2.0-release.apk`

Desktop outputs (current OS):
- App bundle (`SwayInk` binary / `SwayInk.exe` + runtime): `desktop/build/compose/binaries/main/app/SwayInk/`
- Standalone runnable JAR: `desktop/build/compose/jars/`

Tag pushes matching `v*` automatically build and attach Android APK, Linux `.tar.gz` + `.jar`, and Windows `.zip` (`.exe` bundle) + `.jar` assets via `.github/workflows/release.yml`.
