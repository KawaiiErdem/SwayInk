# SwayInk

SwayInk (v1.1.5) is an open-source, native Android animated drawing and motion studio engineered with automatic adaptive layouts for Android phones (portrait & landscape), stylus workflows, and large-screen tablets.

It brings together instant procedural stroke animation ("boiling line" / wiggle art), stackable pivot-anchored layer transforms, trace-ready photo layers, frame-by-frame animation with onion skinning, continuous crash-safe autosave, 5-language in-app localization, in-app GitHub release updates, and watermark-free multi-format export.

## Key Capabilities

### 1. S Pen, Stylus & Touch-Friendly Tablet Input
- **Smart Input Detection (`AUTO_SMART` default):** Non-stylus tablets (e.g., Honor Pad, standard Android tablets) draw smoothly with touch right out of the box, while palm rejection automatically activates as soon as a stylus/S Pen event is detected. Users can also switch manually between *Auto Smart*, *Finger + Stylus*, and *Stylus Only* directly from the canvas rail or settings.
- **Conflict-Free Cross-Brand Radial Triggers:** Works seamlessly on Samsung (Air Command), Xiaomi, Honor, Lenovo, and Android 14+ tablets without mandatory system setting changes—offering Smart Button Tap + Screen (tap for Radial Menu, drag for hold action), palm-protected 1-Finger Long-Press Radial Menu, and full Android 14+ hardware keycode support (`KEYCODE_STYLUS_BUTTON_PRIMARY` / `SECONDARY` / `TAIL`).
- **Full Stylus Hardware Pipeline:** Pressure curve (`gamma`), tilt & orientation response, air-hover brush preview with tilt indicator, and `androidx.input:input-motionprediction` low-latency tip prediction.
- **Customizable S Pen Button Actions:** Assign independent actions for hover button press, touch-hold button press, and optional hover double-click (Radial Quick Menu, Temporary Eraser, Brush/Eraser Toggle, Eyedropper, Undo/Redo, Color Panel, Layer Motion, Play/Pause, Canvas Pan).
- **Animated Radial Quick Menu:** 8-slot circular menu blooming at the cursor with both *Tap-to-Select* and *Hold-and-Release* modes, including quick *Add Photo* access and customizable slot assignments.
- **Multi-Touch Gestures & Ergonomics:** 2-finger pan/zoom/magnetic-snap rotation, 2-finger tap Undo, 3-finger tap Redo, left-handed mirror mode, and auto-fading blurred top controls while drawing.

### 2. Photo Reference & Tracing Layers
- **Import from Device Gallery:** Attach photos directly onto any layer via Android Photo Picker (`PickVisualMedia`), stored locally in project `assets/` with software decoding and capped 2048px memory-safe dimensions.
- **Interactive Layer Photo Controls:** Toggle canvas drag positioning, adjust scale, rotation, opacity, snap/fit to canvas, or remove the image cleanly—while drawing strokes above or on separate layers and exporting seamlessly into PNG/JPG/GIF/MP4.

### 3. Layer Motion & Pivot Animation Engine
- **Interactive Pivot Anchors:** Place a layer's pivot point visually on the canvas (e.g., fixing an elbow or joint) or snap to layer bounds (including photo layers) or canvas center.
- **7 Stackable Procedural Effects:** Combine **Swing**, **Bounce** (with squash & stretch), **Zoom Pulse**, **Float**, **Shake**, **Spin**, and **Orbit** with configurable intensity, integer loop cycles, phase offset, easing (`Sine`, `Spring`, `Linear`, `Snap`), and direction.
- **Per-Layer Boiling Lines:** Independent boil amplitude, FPS, and loop frame counts that seamlessly wrap at loop boundaries.
- **Multi-Frame & Onion Skin:** Collapsible bottom frame strip for classic frame-by-frame work alongside procedural layer motion.

### 4. 20 Procedural & Expressive Brushes
- **Classic:** Graphite Pencil, Ink G-Pen, Wax Crayon, Charcoal, Chisel Marker, Watercolor Wash.
- **Animated:** Wiggle Ink, Wave Liquid, Pulse Breath, Frame Echo, Electric Neon, Sparkle Dust, Chromatic Flow, Bubble Pop, Marching Stitch, Flame Ember, Orbit Ribbon.
- **Effects & Erasers:** Pixel Retro, Hard Eraser, Soft Eraser.

### 5. 5-Language Instant Localization & Borderless Material You UI
- Switch interface language live without restarting the app: **Türkçe (`tr`)**, **English (`en`)**, **日本語 (`ja`)**, **简体中文 (`zh`)**, and **Русский (`ru`)**.
- Borderless Material 3 tonal palette presets (Sakura, Mint, Green, Ocean, Lavender, Peach, Charcoal, Dynamic System) with custom canvas background color picker.

### 6. Continuous Autosave, Watermark-Free Export & In-App Updates
- **Crash-Safe Persistence:** Atomic write-and-sync (`project.json`, `assets/`, and `thumbnail.png`).
- **Watermark-Free Export:** Hardware-accelerated H.264 MP4 (`MediaCodec` + `MediaMuxer`), pure-Kotlin GIF89a with alpha transparency, stroke-replay Timelapse MP4, and PNG/JPG stills.
- **In-App GitHub Updater:** Check GitHub Releases (`KawaiiErdem/SwayInk` by default, or any `owner/repo`), review changelogs, download signed `.apk` assets directly inside the gallery/settings, and launch Android's package installer via `FileProvider`.

## Architecture

- `com.swayink.studio.core.engine`: Pure Kotlin data models (`LayerImage`, `SPenSettings`, `AppLanguage`, `InputDrawMode`), brush catalog, deterministic boil & layer pivot math (`MotionMath`), stroke stabilizer, and S Pen settings with zero `android.*` dependencies.
- `com.swayink.studio.i18n`: Complete 5-language `StudioStrings` composition-local dictionary (`TR`, `EN`, `JA`, `ZH`, `RU`).
- `com.swayink.studio.renderer`: Unified 120Hz Android Canvas scene, LRU-cached image layer drawer (`ProjectImageCache`), and 20-brush renderer shared across live editing, previews, thumbnails, and exports.
- `com.swayink.studio.canvas`: Hardware-accelerated `DrawingCanvasView` handling S Pen hover, prediction, smart palm rejection, viewport matrices, image drag mode, pivot dragging, and eyedropper sampling.
- `com.swayink.studio.update`: `SemVerComparator` and `AppUpdater` for checking and installing GitHub Release APKs.
- `com.swayink.studio.export`: `GifEncoder`, `Mp4VideoEncoder`, and `MediaExportManager` with `MediaStore` + `FileProvider` sharing.
- `com.swayink.studio.data`: Atomic file persistence for projects, photo assets, and preferences.

## Building & Signing

Requires Android SDK (API 35) and JDK 17+.

```bash
./gradlew testDebugUnitTest assembleRelease --no-daemon
```

Signed release APK output (when `signing/keystore.properties` or `SWAYINK_KEYSTORE_*` environment variables are configured):
`app/build/outputs/apk/release/SwayInk-v1.1.5-release.apk`

For automated GitHub Releases on `v*` tag pushes (`.github/workflows/release.yml`), optionally configure repository secrets:
- `SWAYINK_KEYSTORE_BASE64`
- `SWAYINK_STORE_PASSWORD`
- `SWAYINK_KEY_ALIAS`
- `SWAYINK_KEY_PASSWORD`
