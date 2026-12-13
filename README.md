# MobileCraft

Native Android ports of the pure-Rust [storytold/ArtCraft](https://github.com/storytold) creative & productivity apps, built with **Jetpack Compose + Material 3** over unmodified upstream Rust engines via JNI.

Current release: **`0.2.0-alpha.1`** (MobileCraft PDF — `com.kochah.mobilecraft.pdfcraft`)

## Architecture

- **`upstream/`**: Pinned upstream revisions in [upstream/sources.json](upstream/sources.json) fetched locally via `scripts/sync-upstream.ps1` (currently `pdfcraft`).
- **`rust/`**: Thin per-app JNI bridges (`rust/pdfcraft-jni/`) linking directly against upstream Rust engines without modifying upstream crates.
- **`android/core/mobilecraft-kit/`**: Shared Android Jetpack Compose theme, Storage Access Framework (SAF) file picker/saver, `FileProvider` sharing, recent-documents store, and JNI library loader.
- **`android/apps/<app>/`**: Per-app touch-first Jetpack Compose UI (`android/apps/pdfcraft/`).

## MobileCraft PDF Capabilities

- **Fill & Sign**: Reusable handwritten touch signature pad, typed script signatures, image signatures, check/cross/dot/line marks, typewriter text, business/dynamic stamps, and flattening.
- **Digital Signatures**: Create self-signed PKCS#12 (`.p12`) Digital IDs or import existing `.p12`/`.pfx` files, cryptographically sign documents (`ETSI.CAdES.detached`) with visible graphics, and inspect/verify existing signatures.
- **Interactive Forms**: Fill text fields, checkboxes, radios, combo/list boxes, reset forms, and flatten fields.
- **Review & Redact**: Highlighter, pen, sticky notes, text boxes, shapes (rectangle, oval, line, arrow), strikeout/underline, threaded comments & replies, hide comments toggle, and permanent redaction.
- **Page Organizer**: Rotate, insert blank pages or another PDF, duplicate, reverse order, reorder, extract pages, split PDFs (ZIP), create from images/blank, and combine PDFs.
- **Tools, Security & Export**: AES-256 password protection & permissions management, watermarks, headers & footers, file size optimization, clickable links & layer toggles, bookmark management, export (`.docx`, `.pptx`, `.html`, `.rtf`, `.md`, `.txt`, `.png`, `.jpg`), and Android Print.

## Prerequisites

- Rust `1.95+` with Android targets:
  ```powershell
  rustup target add aarch64-linux-android x86_64-linux-android
  ```
- Android SDK (`compileSdk 36`, `minSdk 26`) & NDK `27.3.13750724`
- JDK 21

## Build MobileCraft PDF

1. Clone the repository and fetch pinned upstream engines:
   ```powershell
   git clone https://github.com/kochah/MobileCraft.git
   cd MobileCraft
   .\scripts\sync-upstream.ps1 -Apps pdfcraft
   ```
2. Build Rust `.so` libraries and Android APK:
   ```powershell
   .\scripts\build-pdfcraft-apk.ps1 -BuildType release
   ```
   Output APK is copied to `dist\mobilecraft-pdf-0.2.0-alpha.1-release.apk`.

3. Build a signed Google Play App Bundle (`.aab`):
   - Copy [android/keystore.properties.example](android/keystore.properties.example) to `android/keystore.properties` (never committed) with your upload keystore details.
   - Run:
     ```powershell
     .\scripts\build-pdfcraft-aab.ps1
     ```
     Output AAB is copied to `dist\mobilecraft-pdf-0.2.0-alpha.1-release.aab`.

## Run Rust Bridge Unit Tests

```powershell
cargo test --manifest-path rust\pdfcraft-jni\Cargo.toml
```

## License

Dual-licensed under `MIT OR Apache-2.0`. See [LICENSE-MIT](LICENSE-MIT), [LICENSE-APACHE](LICENSE-APACHE), and [NOTICE](NOTICE).
