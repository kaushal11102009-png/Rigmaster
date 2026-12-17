# RIG MASTER

**On-device 3D Auto-Rigging Android App**

Import 3D models → Deep geometry analysis → Generate & fit skeleton mathematically → Export rigged GLB / GLTF.

Pure mathematical approach • No cloud dependency • Smooth performance

---

## Current status (test build)

Works: GLB import, textured 3D viewer (rotate / zoom / pan, six views), model report, skeleton fitting, joint adjustment, skin weights, rigged GLB export. The original file is not changed.

Tested only with a simple box-shaped humanoid on an Android emulator; the exported GLB passes the Khronos glTF validator. Fitting is heuristic: check joints before exporting.

Not done yet: GLTF / FBX / OBJ / STL / DAE import, GLTF / FBX export, Draco or quantized GLB, re-rigging already rigged models, wireframe and skeleton toggles.

## Download

Get the APK from the **Releases** section. Uninstall the previous test build before installing a new one.

---

## Tech Stack

- Kotlin + Jetpack Compose
- Material 3
- Navigation Compose
- Mathematical auto-rigging engine (no ML)

---

## License

MIT
