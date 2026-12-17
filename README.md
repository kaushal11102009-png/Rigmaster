# RIG MASTER

**On-device 3D Auto-Rigging Android App**

Import 3D models → Deep geometry analysis → Generate & fit skeleton mathematically → Export rigged GLB / GLTF.

Pure mathematical approach • No cloud dependency • Smooth performance

---

## Current Progress (Stage 1 + UI complete)

### Done
- Full project structure (Gradle, Compose, Navigation)
- Splash Screen
- Home Screen (Import card, formats, recent models, bottom nav)
- Model Type Selection Screen (Human / Animal / Quadruped / Bird / Fish / Insect / Robot / Other + custom)
- 3D Viewer Screen (controls, camera presets, wireframe/mesh/skeleton toggles, model info)
- Deep Analysis & Processing Screen (progress, report cards, skeleton detection)
- Export Successful Screen (format selection, file info, download)
- Core data models (`ImportedModel`, `Bone`, `Skeleton`, `AnalysisReport`)
- **Mathematical Skeleton Generator** (Human, Quadruped, Bird, Fish, Insect) — no AI

### Next
- Real file picker + model loading
- Actual 3D renderer (Filament / glTF)
- Bone fitting to real mesh bounding box / proportions
- Skin weight generation
- GLB export
- Launcher icons

---

## How to open

1. Clone the repo
2. Open in **Android Studio** (latest)
3. Sync Gradle
4. Run on device / emulator (minSdk 26)

Note: Launcher icons are still missing — Android Studio will show a default icon warning until we add them.

---

## Tech Stack

- Kotlin + Jetpack Compose
- Material 3
- Navigation Compose
- Mathematical auto-rigging engine (no ML)

---

## License

MIT
