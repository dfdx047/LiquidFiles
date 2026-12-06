<p align="center">
  <a href="README.md"><img src="https://img.shields.io/badge/English_%F0%9F%87%BA%F0%9F%87%B8-555555?style=for-the-badge" alt="English" /></a>
  <a href="README.pt-BR.md"><img src="https://img.shields.io/badge/Portugu%C3%AAs_%F0%9F%87%A7%F0%9F%87%B7-009C3B?style=for-the-badge" alt="Português (Brasil)" /></a>
</p>

<h1 align="center">💧 LiquidFiles</h1>

<p align="center"><em>El gestor de archivos que fluye como vidrio.</em></p>

<p align="center">
  <img src="https://img.shields.io/github/v/release/dfdx047/LiquidFiles?include_prereleases&style=for-the-badge&color=00F0FF" alt="Última versión" />
  <img src="https://img.shields.io/github/downloads/dfdx047/LiquidFiles/total?style=for-the-badge&color=9D4EDD" alt="Total de descargas" />
  <img src="https://img.shields.io/github/license/dfdx047/LiquidFiles?style=for-the-badge&color=F59E0B" alt="Licencia" />
  <img src="https://img.shields.io/badge/Android-10%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Android 10+" />
  <img src="https://img.shields.io/badge/Kotlin-2.2-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white" alt="Kotlin 2.2" />
</p>

<p align="center">
  <a href="https://discord.gg/nXSANX9V6k"><img src="https://img.shields.io/badge/Discord-7289DA?style=for-the-badge&logo=discord&logoColor=white" alt="Discord" /></a>
  <a href="https://www.youtube.com/@DFDX47"><img src="https://img.shields.io/badge/YouTube-FF0000?style=for-the-badge&logo=youtube&logoColor=white" alt="YouTube" /></a>
  <a href="https://ko-fi.com/dfdx047"><img src="https://img.shields.io/badge/Ko--fi-FF5E5B?style=for-the-badge&logo=ko-fi&logoColor=white" alt="Ko-fi" /></a>
  <a href="https://github.com/dfdx047"><img src="https://img.shields.io/badge/GitHub-181717?style=for-the-badge&logo=github&logoColor=white" alt="GitHub" /></a>
</p>

**LiquidFiles** es un gestor de archivos de código abierto para Android construido con
Jetpack Compose y un diseño glassmorphism de verdad: orbes ambientales animados, blur
escarchado, profundidad dinámica — y tres temas visuales completos. Va mucho más allá
de navegar: backends Root, Shizuku/ADB y SAF, extracción In-Place estilo HatchZip,
archivos multi-formato con AES-256, instalador APK/XAPK integrado, gestor de apps y un
editor de Markdown/código incorporado. **100% local — tus archivos nunca salen del
dispositivo.**

## 📸 Galería

<p align="center">
  <img width="220" src="docs/screenshots/01-liquid-glass.png" alt="Tema Liquid Glass" />
  <img width="220" src="docs/screenshots/02-settings.png" alt="Configuración" />
  <img width="220" src="docs/screenshots/03-synthwave.png" alt="Tema Synthwave" />
  <img width="220" src="docs/screenshots/04-editor.png" alt="Editor integrado" />
</p>

## ✨ Características

- 🎨 **Tres temas visuales**: **Liquid Glass** (glassmorphism con orbes animados y
  blur), **Sólido Material You** (colores dinámicos en Android 12+) y **Synthwave**
  (neón magenta/cian).
- 🔐 **Múltiples backends de acceso**: almacenamiento local, **Root**, **Shizuku/ADB**
  y **SAF** (Storage Access Framework) — cambia por pestaña.
- ⚡ **Extracción In-Place estilo HatchZip** para ZIP: soporte ZIP64, fsync +
  truncate en tiempo real, comprobación de espacio libre y confirmación.
- 📦 **Archivos multi-formato**: ZIP (con **AES-256** opcional), 7z, TAR, TAR.GZ,
  TAR.BZ2, TAR.XZ — listar, extraer, probar CRC y comprimir en un solo archivo o
  selección múltiple.
- 📱 **Instalador de paquetes**: `.apk`, `.apks`, `.xapk`, `.apkm` — splits en sesión
  única + OBB integrado, instalación silenciosa vía Root/Shizuku con respaldo nativo.
- 🧩 **Gestor de apps**: apps instaladas con filtro/búsqueda, selección múltiple,
  respaldo `.apk`/`.apks`, desinstalar, limpiar caché (Root/Shizuku) e info de la app.
- 🪟 **Panel Doble** (lado a lado en horizontal/tablet, apilado en vertical) y
  múltiples pestañas.
- 📝 **Editor integrado** para TXT / XML / Markdown / JSON / código: vista previa
  Markdown, búsqueda con navegación, nº de líneas, ajuste de línea y aviso para
  archivos >5 MB.
- 🌊 Animaciones fluidas: barra superior expandible, cambio de pestañas animado,
  desvanecido de desplazamiento escarchado e intensidad de blur / transparencia del
  vidrio configurables.
- 🔒 **Privacidad primero**: sin anuncios, sin rastreadores, sin cuentas — todo se
  ejecuta en el dispositivo.

## 📥 Descarga

Descarga la release **v0.1-beta** (APK adjunto) en la
[página de Releases](https://github.com/dfdx047/LiquidFiles/releases).
Requiere **Android 10+** (API 29).

## 🛠️ Compilar desde el código fuente

Requisitos: **JDK 17** y el Android SDK (compileSdk 35). Gradle 8.14.x no admite
Java 27, así que apunta siempre `JAVA_HOME` al JDK 17:

```bash
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk
./gradlew --no-daemon assembleRelease
```

El APK release se genera en `app/build/outputs/apk/release/` (minificado con R8 +
reducción de recursos). Los bloqueos de memoria y el JDK 17 están en
`gradle.properties` — consérvalos.

### Builds release firmados (opcional)

Crea un `keystore.properties` en la raíz del proyecto (nunca lo hagas commit —
está en `.gitignore`):

```properties
storeFile=/ruta/a/liquidfiles-release.jks
storePassword=tu-clave-de-almacén
keyAlias=liquidfiles
keyPassword=tu-clave-de-llave
```

Genera la keystore con `keytool -genkeypair -v -keystore liquidfiles-release.jks -keyalg RSA -keysize 2048 -validity 10000 -alias liquidfiles`.

## 🌐 Comunidad

- 💬 [Discord](https://discord.gg/nXSANX9V6k) — comentarios y soporte
- ▶️ [YouTube @DFDX47](https://www.youtube.com/@DFDX47) — videos y demos
- ☕ [Ko-fi](https://ko-fi.com/dfdx047) — apoya el proyecto
- 🐙 [GitHub @dfdx047](https://github.com/dfdx047) — más proyectos

## 📄 Licencia

Distribuido bajo la [Licencia MIT](LICENSE). Notas de versión en
[CHANGELOG.md](CHANGELOG.md).