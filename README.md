<h1 align="center">LiquidFiles</h1>

<p align="center">
  An open-source Android file manager built with Jetpack Compose.<br>
  Built by <b>dfdx047</b>.
</p>

<p align="center">
  <b>English</b> · <a href="./README.pt-BR.md">Português (Brasil)</a> · <a href="./README.es.md">Español</a>
</p>

<p align="center">
  <a href="https://github.com/dfdx047/LiquidFiles/releases"><img src="https://img.shields.io/github/v/release/dfdx047/LiquidFiles?include_prereleases&style=for-the-badge&color=00F0FF" alt="Latest release" /></a>
  <img src="https://img.shields.io/github/downloads/dfdx047/LiquidFiles/total?style=for-the-badge&color=9D4EDD" alt="Total downloads" />
  <img src="https://img.shields.io/github/license/dfdx047/LiquidFiles?style=for-the-badge&color=F59E0B" alt="License" />
  <img src="https://img.shields.io/badge/Android-10%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Android 10+" />
  <img src="https://img.shields.io/badge/Kotlin-2.2-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white" alt="Kotlin 2.2" />
</p>

---

## Overview

**LiquidFiles** is an open-source file manager for Android written in Kotlin with Jetpack Compose and Material 3. It combines a translucent glassmorphism interface with privileged storage backends (Root, Shizuku/ADB, built-in Direct ADB TCP/TLS, and SAF), a multi-format archive engine with HatchZip-style in-place ZIP extraction, a unified foreground task queue, an APK/XAPK/APKS/APKM inspector and installer, built-in image and text/code viewers, and automatic English, Portuguese (BR), and Spanish localization.

All operations run locally on the device — no ads, no telemetry, no accounts.

## Screenshots

<p align="center">
  <img width="215" src="docs/screenshots/01-liquid-glass.png" alt="Liquid Glass theme" />
  <img width="215" src="docs/screenshots/02-settings.png" alt="Settings screen" />
  <img width="215" src="docs/screenshots/03-synthwave.png" alt="Synthwave theme" />
  <img width="215" src="docs/screenshots/04-editor.png" alt="Built-in text editor" />
</p>

## Features

### Interface & Themes
- **Three visual themes**: **Liquid Glass** (animated ambient orbs, frosted surfaces, configurable blur intensity and glass transparency), **Solid** (Material You dynamic colors on Android 12+ or 7-color accent palette), and **Synthwave** (dark surface with magenta/cyan accents).
- **Pure Black (OLED)** mode keeping glass highlights intact across themes.
- **Automatic multi-language detection**: complete **English**, **Português (Brasil)**, and **Español** translations with Android 13+ per-app language config (`locales_config.xml`) and live locale switching.
- **Adaptive layout**: collapsible top bar on scroll, frosted scroll-edge fade, landscape/tablet adaptation, and 3 floating action styles (Floating Pill, Docked Bottom Bar, Expandable FAB).

### Multi-Tab & File Management
- **Swipeable multi-tab browser** (`HorizontalPager`) preserving scroll position and state independently per tab; opens with Internal Storage and Downloads tabs ready.
- **Dual Panel**: side-by-side in landscape/tablet or stacked in portrait, with active-panel focus indicator.
- **Global Clipboard & One-Tap Transfer**: copy or move files across tabs and across different backends (including Local to/from SAF), or transfer directly to the other tab.
- **Continuous drag-to-select**: long-press and drag across rows with edge auto-scroll, plus select all, invert selection, and range selection.
- **List metadata**: optional folder item count, folder date, and file creation date.

### Storage & Access Backends
- **Local storage**: direct filesystem access (`MANAGE_EXTERNAL_STORAGE` on Android 11+) plus SD Card and USB OTG detection.
- **SAF & App Folders**: mount any Storage Access Framework tree and persist app folders (such as Termux or emulator directories) for direct tab navigation and cross-backend copy/move.
- **Local Network (SMB / FTP / FTPS & Wi-Fi FTP Server)**: connect to Windows/macOS/Linux shares (SMB2/SMB3) and FTP/FTPS servers with cross-backend copy/move, discover devices via the async `/24` LAN scanner, or share your phone over Wi-Fi using the built-in FTP foreground server.
- **Universal ADB (Shizuku / Sui & Built-in Direct ADB)**: access `/Android/data` and `/Android/obb` via Shizuku/Sui AIDL UserService OR the built-in ADB TCP/TLS client (mDNS Wireless Debugging pairing with TLS 1.3 + SPAKE2, plus `adb tcpip 5555`, LADB, Brevent, or Termux ADB without external apps).
- **Root**: persistent root shell (`su --mount-master` with fallback), `chmod`/`chown` permissions editor, symlink resolution, and R/W partition remount.

### Background Task Queue, Integrity & Smart Trash
- **Foreground task queue** (`FileOperationService`): `dataSync` service with persistent notification, speed readout (B/s, KB/s, MB/s), pause/resume, clean cancellation (deletes incomplete partials), and an in-app floating pill / full-screen task manager.
- **Interactive conflict resolution**: source vs. destination comparison (name, size, modified date) with Replace, Skip, Keep Both, and Merge (directories), plus "Apply to all conflicts in this task".
- **Details & Integrity**: recursive folder size/file/subfolder calculation and streaming SHA-256 checksum computation (64 KB blocks with progress and clipboard copy).
- **Smart Trash** (`.LiquidTrash`): JSON-indexed soft delete with original-path restoration, collision-safe naming, permanent delete option, and automatic expiration cleanup (1–365 days, default 30).

### Archive Engine
- **In-tab virtual archive browsing**: open archives like folders, navigate internal directories, and manage encrypted entries.
- **Multi-format support**: ZIP (including split-ZIP `.z01` and optional **AES-256** encryption), 7z, TAR, TAR.GZ, TAR.BZ2, TAR.XZ, and TAR.LZ4.
- **Compression options**: levels from Store to Ultra, separate archive per selected item, and optional source deletion on success.
- **In-place extraction (HatchZip style)** for ZIP/ZIP64: reverse-offset extraction with real-time `fsync` and file truncation for low-storage devices.
- **Space planner & recovery**: free-space validation with configurable safety margin (`keepFreeMb`), FAT32 4 GB limit warning, CRC pre-verification, and resumable extraction journal.

### Package Inspector, Installer & XAPK Packer
- **Package Inspector**: tap `.apk`, `.xapk`, `.apks`, or `.apkm` files to inspect app icon, package name, version, `minSdk`/`targetSdk`, split APKs classified by `BASE`, `ABI`, `DPI`, `LANG`, and `OTHER`, ABI compatibility warnings, and bundled `.obb` expansions.
- **Unified Installer**: `PackageInstaller.Session` multi-split installation with real-time status receiver, best-effort `.obb` placement, and silent Root/Shizuku install support.
- **XAPK Packer**: package selected `.apk` and `.obb` files into an XAPK v2 container (`manifest.json` + `icon.png` + `STORE`-aligned APKs/OBBs) from the context menu or multi-selection bar.

### Built-in Media & Text/Code Viewers
- **Coil 3 image thumbnails**: asynchronous cropped thumbnails in file lists for local images with graceful icon fallback.
- **Full-screen image viewer**: pure-black overlay with `HorizontalPager` swiping across all images in the folder, pinch-to-zoom (1x–5x), pan, double-tap zoom (1x / 2.5x), single-tap auto-hiding `liquidGlass` bars, and cross-backend sharing.
- **Text & Code editor**: monospace editor for `.txt`, `.md`, `.xml`, `.json`, `.yaml`, `.yml`, `.toml`, `.csv`, `.ini`, `.cfg`, `.conf`, `.prop`, `.sh`, `.log`, `.kt`, `.java`, `.py`, `.html`, `.css`, `.js` over Local, SAF, Root, and Shizuku; includes >2 MB read-only protection (512 KB preview), word wrap, live search with match navigation, line numbers, font size controls, Markdown preview, unsaved-changes confirmation, and UTF-8 status bar.

### Library Hub & Installed Apps Manager
- Unified library hub with Liquid Glass tabs for **Apps**, **Images**, **Videos**, and **Documents** via `MediaStore`, List/Grid view, Compact Mode, Detail Level (`Minimal` / `Standard` / `Full`), search/sorting, batch `.apk`/`.apks` backup, silent uninstall, cache clear, Share, Trash delete, SHA-256 Properties, and "Open file folder".

## Access Modes

| Capability | Local | SAF | Shizuku / Direct ADB | Root |
|---|---|---|---|---|
| Internal storage browsing & file ops | Yes | Yes (mounted trees) | Yes | Yes |
| `/Android/data` and `/Android/obb` | Restricted (Android 11+) | Per-folder (where allowed) | Yes | Yes |
| System root `/` & protected partitions | No | No | Read-only where permitted | Yes (with R/W remount) |
| `chmod` / `chown` metadata editing | No | No | Yes (within ADB scope) | Yes |
| App cache clearing & silent APK install | No | No | Yes | Yes |

## Download

Download the latest **v0.6.2-beta** signed APK from the [Releases page](https://github.com/dfdx047/LiquidFiles/releases).
Requires **Android 10+** (API 29).

## Building from Source

Requirements: **JDK 17** and Android SDK (`compileSdk 35`). Gradle 8.14.x does not run on Java 27, so point `JAVA_HOME` to JDK 17:

```bash
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk
./gradlew --no-daemon assembleRelease
```

The release APK is generated at `app/build/outputs/apk/release/` (minified with R8 and resource shrinking).

### Signed Release Builds (optional)

Create a `keystore.properties` file in the repository root (gitignored — never commit keys or passwords):

```properties
storeFile=/path/to/liquidfiles-release.jks
storePassword=your-store-password
keyAlias=liquidfiles
keyPassword=your-key-password
```

Generate a keystore if needed:

```bash
keytool -genkeypair -v -keystore liquidfiles-release.jks -keyalg RSA -keysize 2048 -validity 10000 -alias liquidfiles
```

## References & Credits

### Architectural & UX References
- **HatchZip** — inspiration for reverse-offset in-place ZIP extraction (`fsync` + progressive file truncation).
- **Solid Explorer** & **ZArchiver** — workflow inspiration for dual-panel browsing, continuous drag-to-select, and archive/package operations.

### Open-Source Libraries
- **Shizuku** (`dev.rikka.shizuku:api`, `dev.rikka.shizuku:provider`) by RikkaApps — privileged ADB/root IPC service.
- **Zip4j** (`net.lingala.zip4j:zip4j`) by Srikanth Reddy Lingala — ZIP/ZIP64 and AES-256 archive handling.
- **Apache Commons Compress** (`org.apache.commons:commons-compress`) — 7z, TAR, GZ, BZ2, XZ, and LZ4 frame codecs.
- **XZ for Java** (`org.tukaani:xz`) by Tukaani Project — LZMA2/XZ compression and decompression.
- **SMBJ** (`com.hierynomus:smbj`) — SMB2/SMB3 protocol client.
- **Apache Commons Net** (`commons-net:commons-net`) — FTP and FTPS client protocol support.
- **Coil 3** (`io.coil-kt.coil3:coil-compose`) — asynchronous image loading and thumbnails.
- **Jetpack Compose**, **Material 3**, **AndroidX DocumentFile**, **AndroidX DataStore**, and **Kotlin / kotlinx.serialization**.

## Links

- GitHub: https://github.com/dfdx047
- YouTube: https://www.youtube.com/@DFDX47
- Discord: https://discord.gg/nXSANX9V6k
- Ko-fi: https://ko-fi.com/dfdx047

## How to Credit

If you fork, redistribute, or reuse code from LiquidFiles, please keep the [LICENSE](LICENSE) and [NOTICE](NOTICE) files intact and credit:

- **DFD (dfdx047)** — [https://github.com/dfdx047/LiquidFiles](https://github.com/dfdx047/LiquidFiles)

Please also preserve the original copyright and license notices of any third-party components listed in [NOTICE](NOTICE).

## License

Released under the [MIT License](LICENSE). See [NOTICE](NOTICE) for third-party attributions and [CHANGELOG.md](CHANGELOG.md) for release notes.
