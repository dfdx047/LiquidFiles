<p align="center">
  <a href="README.pt-BR.md"><img src="https://img.shields.io/badge/Portugu%C3%AAs_%F0%9F%87%A7%F0%9F%87%B7-009C3B?style=for-the-badge" alt="Português (Brasil)" /></a>
  <a href="README.es.md"><img src="https://img.shields.io/badge/Espa%C3%B1ol_%F0%9F%87%AA%F0%9F%87%B8-FFC400?style=for-the-badge" alt="Español" /></a>
</p>

<h1 align="center">💧 LiquidFiles</h1>

<p align="center"><em>The file manager that flows like glass.</em></p>

<p align="center">
  <img src="https://img.shields.io/github/v/release/dfdx047/LiquidFiles?include_prereleases&style=for-the-badge&color=00F0FF" alt="Latest release" />
  <img src="https://img.shields.io/github/downloads/dfdx047/LiquidFiles/total?style=for-the-badge&color=9D4EDD" alt="Total downloads" />
  <img src="https://img.shields.io/github/license/dfdx047/LiquidFiles?style=for-the-badge&color=F59E0B" alt="License" />
  <img src="https://img.shields.io/badge/Android-10%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Android 10+" />
  <img src="https://img.shields.io/badge/Kotlin-2.2-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white" alt="Kotlin 2.2" />
</p>

<p align="center">
  <a href="https://discord.gg/nXSANX9V6k"><img src="https://img.shields.io/badge/Discord-7289DA?style=for-the-badge&logo=discord&logoColor=white" alt="Discord" /></a>
  <a href="https://www.youtube.com/@DFDX47"><img src="https://img.shields.io/badge/YouTube-FF0000?style=for-the-badge&logo=youtube&logoColor=white" alt="YouTube" /></a>
  <a href="https://ko-fi.com/dfdx047"><img src="https://img.shields.io/badge/Ko--fi-FF5E5B?style=for-the-badge&logo=ko-fi&logoColor=white" alt="Ko-fi" /></a>
  <a href="https://github.com/dfdx047"><img src="https://img.shields.io/badge/GitHub-181717?style=for-the-badge&logo=github&logoColor=white" alt="GitHub" /></a>
</p>

**LiquidFiles** is an open-source file manager for Android built with Jetpack Compose and a
true glassmorphism design: animated ambient orbs, frosted blur, dynamic depth — and three
complete visual themes. It goes far beyond browsing: root, Shizuku/ADB and SAF backends,
HatchZip-style in-place extraction, multi-format archives with AES-256, a bundled APK/XAPK
installer, an app manager and a built-in Markdown/code editor. **100% local — your files
never leave your device.**

## 📸 Gallery

<p align="center">
  <img width="220" src="docs/screenshots/01-liquid-glass.png" alt="Liquid Glass theme" />
  <img width="220" src="docs/screenshots/02-settings.png" alt="Settings" />
  <img width="220" src="docs/screenshots/03-synthwave.png" alt="Synthwave theme" />
  <img width="220" src="docs/screenshots/04-editor.png" alt="Built-in editor" />
</p>

## ✨ Features

- 🎨 **Three visual themes**: **Liquid Glass** (glassmorphism with animated orbs and blur),
  **Solid Material You** (dynamic colors on Android 12+) and **Synthwave** (neon magenta/cyan).
- 🔐 **Multiple access backends**: local storage, **Root**, **Shizuku/ADB** and **SAF**
  (Storage Access Framework) — switch per tab.
- ⚡ **In-place extraction (HatchZip style)** for ZIP: ZIP64 support, real-time
  fsync + truncate, free-space check and confirmation.
- 📦 **Multi-format archives**: ZIP (optional **AES-256**), 7z, TAR, TAR.GZ, TAR.BZ2,
  TAR.XZ — list, extract, test CRC and compress in a single file or multi-selection.
- 📱 **Package installer**: `.apk`, `.apks`, `.xapk`, `.apkm` — split APKs in a single
  session + embedded OBB, silent install via Root/Shizuku with native fallback.
- 🧩 **App manager**: installed apps with filter/search, multi-select, `.apk`/`.apks`
  backup, uninstall, clear cache (Root/Shizuku) and app info.
- 🪟 **Dual panel** (side-by-side on landscape/tablet, stacked on portrait) and multiple tabs.
- 📝 **Built-in editor** for TXT / XML / Markdown / JSON / code: Markdown preview,
  search with navigation, line numbers, word wrap and a >5 MB warning.
- 🌊 Fluid animations: expanding/collapsing top bar, animated tab switching, frosted
  scroll-edge fade and configurable blur intensity / glass transparency.
- 🔒 **Privacy first**: no ads, no trackers, no accounts — everything runs on-device.

## 📥 Download

Grab the latest **v0.1-beta** release (APK attached) on the
[Releases page](https://github.com/dfdx047/LiquidFiles/releases).
Requires **Android 10+** (API 29).

## 🛠️ Building from source

Requirements: **JDK 17** and the Android SDK (compileSdk 35). Gradle 8.14.x does not
support Java 27, so always point `JAVA_HOME` to JDK 17:

```bash
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk
./gradlew --no-daemon assembleRelease
```

The release APK is generated at `app/build/outputs/apk/release/` (minified with R8 +
resource shrinking). Memory locks and JDK 17 live in `gradle.properties` — keep them.

### Signed release builds (optional)

Create a `keystore.properties` in the project root (never commit it — it is gitignored):

```properties
storeFile=/path/to/liquidfiles-release.jks
storePassword=your-store-password
keyAlias=liquidfiles
keyPassword=your-key-password
```

Generate a keystore with `keytool -genkeypair -v -keystore liquidfiles-release.jks -keyalg RSA -keysize 2048 -validity 10000 -alias liquidfiles`.

## 🌐 Community

- 💬 [Discord](https://discord.gg/nXSANX9V6k) — feedback and support
- ▶️ [YouTube @DFDX47](https://www.youtube.com/@DFDX47) — videos and demos
- ☕ [Ko-fi](https://ko-fi.com/dfdx047) — support the project
- 🐙 [GitHub @dfdx047](https://github.com/dfdx047) — more projects

## 📄 License

Released under the [MIT License](LICENSE). See [CHANGELOG.md](CHANGELOG.md) for version notes.