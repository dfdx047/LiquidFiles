<h1 align="center">LiquidFiles</h1>

<p align="center">
  Gestor de archivos de código abierto para Android construido con Jetpack Compose.<br>
  Desarrollado por <b>dfdx047</b>.
</p>

<p align="center">
  <a href="./README.md">English</a> · <a href="./README.pt-BR.md">Português (Brasil)</a> · <b>Español</b>
</p>

<p align="center">
  <a href="https://github.com/dfdx047/LiquidFiles/releases"><img src="https://img.shields.io/github/v/release/dfdx047/LiquidFiles?include_prereleases&style=for-the-badge&color=00F0FF" alt="Última versión" /></a>
  <img src="https://img.shields.io/github/downloads/dfdx047/LiquidFiles/total?style=for-the-badge&color=9D4EDD" alt="Total de descargas" />
  <img src="https://img.shields.io/github/license/dfdx047/LiquidFiles?style=for-the-badge&color=F59E0B" alt="Licencia" />
  <img src="https://img.shields.io/badge/Android-10%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Android 10+" />
  <img src="https://img.shields.io/badge/Kotlin-2.2-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white" alt="Kotlin 2.2" />
</p>

---

## Descripción general

**LiquidFiles** es un gestor de archivos de código abierto para Android escrito en Kotlin con Jetpack Compose y Material 3. Combina una interfaz de tipo glassmorphism con backends privilegiados (Root, Shizuku/Sui, ADB Directo TCP/TLS integrado y SAF), motor de archivos multiformato con extracción In-Place estilo HatchZip, cola unificada de tareas en segundo plano, inspector e instalador de paquetes APK/XAPK/APKS/APKM, visores integrados de imágenes y texto/código y detección automática de idioma en Español, Inglés y Portugués (BR).

Todas las operaciones se ejecutan localmente en el dispositivo — sin anuncios, sin rastreadores y sin cuentas.

## Capturas de pantalla

<p align="center">
  <img width="215" src="docs/screenshots/01-liquid-glass.png" alt="Tema Liquid Glass" />
  <img width="215" src="docs/screenshots/02-settings.png" alt="Pantalla de Configuración" />
  <img width="215" src="docs/screenshots/03-synthwave.png" alt="Tema Synthwave" />
  <img width="215" src="docs/screenshots/04-editor.png" alt="Editor integrado" />
</p>

## Características

### Interfaz & Temas
- **Tres temas visuales**: **Liquid Glass** (orbes ambientales animados, superficies escarchadas, intensidad de desenfoque y transparencia configurables), **Sólido** (colores dinámicos Material You en Android 12+ o paleta de 7 colores) y **Synthwave** (superficie oscura con acentos magenta/cian).
- **Negro Puro (OLED)** conservando los brillos de vidrio en todos los temas.
- **Detección automática de idioma**: traducción completa en **Español**, **English** y **Português (Brasil)** con soporte por aplicación en Android 13+ (`locales_config.xml`) y actualización inmediata en la interfaz.
- **Diseño adaptativo**: barra superior colapsable al desplazar, desvanecido escarchado en bordes de lista, adaptación horizontal/tablet y 3 estilos de menú flotante (Cápsula Flotante, Barra Acoplada Inferior y Botón Circular Expandible).

### Multipestaña & Gestión de Archivos
- **Navegador multipestaña deslizable** (`HorizontalPager`) con posición de desplazamiento independiente por pestaña; inicia con Almacenamiento Interno y Descargas listos.
- **Panel Doble**: lado a lado en horizontal/tablet o apilado en vertical, con indicador de panel activo.
- **Portapapeles Global & Transferencia Directa**: copia o mueve elementos entre pestañas y entre distintos backends (incluido Local y SAF), o envía directo a la otra pestaña con un toque.
- **Selección continua por arrastre**: mantén pulsado y desliza por las filas con auto-desplazamiento en bordes, además de seleccionar todo, invertir selección y seleccionar rango.
- **Metadatos en lista**: opciones para mostrar cantidad de elementos en carpetas, fecha de carpetas y fecha de creación de archivos.

### Almacenamiento & Backends de Acceso
- **Almacenamiento local**: acceso directo al sistema de archivos (`MANAGE_EXTERNAL_STORAGE` en Android 11+) y detección de tarjeta SD y USB OTG.
- **SAF & Carpetas de Apps**: monta árboles de Storage Access Framework y conecta carpetas persistentes de otras apps (como Termux o emuladores) con navegación en pestaña y copia/movimiento entre backends.
- **Red Local (SMB / FTP / FTPS & Servidor FTP Wi-Fi)**: conéctate a carpetas compartidas Windows/macOS/Linux (SMB2/SMB3) y servidores FTP/FTPS con copia/movimiento entre backends, descubre equipos con el escáner LAN `/24` o comparte el teléfono por Wi-Fi con el servidor FTP integrado.
- **ADB Universal (Shizuku / Sui & ADB Directo Integrado)**: acceso a `/Android/data` y `/Android/obb` mediante UserService AIDL de Shizuku/Sui O mediante el cliente ADB TCP/TLS integrado (descubrimiento mDNS y emparejamiento Depuración inalámbrica TLS 1.3 + SPAKE2, además de `adb tcpip 5555`, LADB, Brevent o Termux ADB sin depender de apps externas).
- **Root**: shell root persistente (`su --mount-master` con respaldo), editor de permisos `chmod`/`chown`, resolución de enlaces simbólicos y remontaje R/W de particiones.

### Cola de Tareas, Integridad & Papelera Inteligente
- **Cola en segundo plano** (`FileOperationService`): servicio `dataSync` con notificación persistente, velocidad en tiempo real (B/s, KB/s, MB/s), pausa/reanudación, cancelación limpia (elimina archivos parciales) y gestor de tareas integrado.
- **Resolución interactiva de conflictos**: comparación Origen vs. Destino (nombre, tamaño y fecha) con Reemplazar, Omitir, Mantener ambos y Fusionar (carpetas), más "Aplicar a todos los conflictos de esta tarea".
- **Detalles & Integridad**: cálculo recursivo de tamaño/archivos/subcarpetas y cálculo de hash SHA-256 en streaming (bloques de 64 KB con progreso y copia al portapapeles).
- **Papelera Inteligente** (`.LiquidTrash`): borrado reversible con índice JSON, restauración a la ruta original sin colisiones, borrado permanente y limpieza automática por retención configurable (1–365 días, 30 por defecto).

### Motor de Archivos Comprimidos
- **Navegación virtual en comprimidos**: abre archivos comprimidos como carpetas dentro de la pestaña activa.
- **Múltiples formatos**: ZIP (incluido ZIP dividido `.z01` y cifrado **AES-256**), 7z, TAR, TAR.GZ, TAR.BZ2, TAR.XZ y TAR.LZ4.
- **Opciones de compresión**: niveles desde Store hasta Ultra, archivo separado por elemento y borrado opcional del origen al finalizar.
- **Extracción In-Place (estilo HatchZip)** para ZIP/ZIP64: extracción en orden inverso de offsets con `fsync` y truncamiento progresivo para dispositivos con poco espacio.
- **Planificador de espacio & reanudación**: validación de espacio libre con margen configurable (`keepFreeMb`), aviso del límite de 4 GB en FAT32, verificación previa de CRC y journal para reanudar extracciones interrumpidas.

### Inspector de Paquetes, Instalador & Empaquetador XAPK
- **Inspector de Paquetes**: toca `.apk`, `.xapk`, `.apks` o `.apkm` para inspeccionar icono, nombre de paquete, versión, `minSdk`/`targetSdk`, splits clasificados en `BASE`, `ABI`, `DPI`, `LANG` y `OTHER`, alertas de conflicto de ABI y archivos `.obb`.
- **Instalador unificado**: instalación multi-split mediante `PackageInstaller.Session` con receptor de estado en tiempo real, copia de `.obb` de mejor esfuerzo y soporte de instalación silenciosa vía Root/Shizuku.
- **Empaquetador XAPK**: genera paquetes `.xapk` v2 (`manifest.json` + `icon.png` + APKs/OBBs en STORE) a partir de archivos `.apk` y `.obb` desde el menú contextual o la barra de selección múltiple.

### Visores Integrados de Multimedia y Texto/Código
- **Miniaturas con Coil 3**: carga asíncrona de miniaturas recortadas en la lista para imágenes locales con respaldo automático de icono.
- **Visor de imágenes a pantalla completa**: fondo negro puro, deslizamiento entre imágenes de la carpeta (`HorizontalPager`), pinch-to-zoom (1x–5x), pan, doble toque (1x / 2.5x), toque simple para ocultar/mostrar barras `liquidGlass` y compartir entre backends.
- **Editor de Texto y Código**: editor monoespaciado para `.txt`, `.md`, `.xml`, `.json`, `.yaml`, `.yml`, `.toml`, `.csv`, `.ini`, `.cfg`, `.conf`, `.prop`, `.sh`, `.log`, `.kt`, `.java`, `.py`, `.html`, `.css`, `.js` sobre Local, SAF, Root y Shizuku; protección > 2 MB en modo Solo Lectura (primeros 512 KB), ajuste de línea, búsqueda con conteo de coincidencias, numeración de líneas, tamaño de fuente, vista previa Markdown, confirmación de cambios sin guardar y barra de estado UTF-8.

### Central de Biblioteca & Gestor de Apps
- Biblioteca unificada en Liquid Glass con pestañas para **Apps**, **Imágenes**, **Videos** y **Documentos** vía `MediaStore`, vista Lista/Cuadrícula, Modo Compacto, Nivel de Detalles (`Mínimo` / `Estándar` / `Completo`), búsqueda/orden, respaldo por lotes `.apk`/`.apks` en `LiquidFiles/Backups/`, desinstalación, limpieza de caché (Root/Shizuku), compartir, Papelera, propiedades SHA-256 y acceso a la carpeta del archivo.

## Modos de Acceso

| Capacidad | Local | SAF | Shizuku / ADB Directo | Root |
|---|---|---|---|---|
| Almacenamiento interno y operaciones | Sí | Sí (árboles montados) | Sí | Sí |
| `/Android/data` y `/Android/obb` | Restringido (Android 11+) | Por carpeta (si se permite) | Sí | Sí |
| Raíz del sistema `/` y particiones protegidas | No | No | Solo lectura donde se permita | Sí (con remontaje R/W) |
| Edición de metadatos `chmod` / `chown` | No | No | Sí (alcance ADB) | Sí |
| Limpiar caché e instalación silenciosa | No | No | Sí | Sí |

## Descarga

Descarga el APK firmado más reciente (**v0.6.2-beta**) desde la [página de Releases](https://github.com/dfdx047/LiquidFiles/releases).
Requiere **Android 10+** (API 29).

## Compilar desde el código fuente

Requisitos: **JDK 17** y Android SDK (`compileSdk 35`). Gradle 8.14.x no admite Java 27, por lo que debes apuntar `JAVA_HOME` a JDK 17:

```bash
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk
./gradlew --no-daemon assembleRelease
```

El APK release se genera en `app/build/outputs/apk/release/` (minificado con R8 y reducción de recursos).

### Builds release firmados (opcional)

Crea un archivo `keystore.properties` en la raíz del repositorio (ignorado por Git — nunca subas claves ni contraseñas):

```properties
storeFile=/ruta/a/liquidfiles-release.jks
storePassword=tu-clave-de-almacen
keyAlias=liquidfiles
keyPassword=tu-clave-de-llave
```

Genera una keystore si es necesario:

```bash
keytool -genkeypair -v -keystore liquidfiles-release.jks -keyalg RSA -keysize 2048 -validity 10000 -alias liquidfiles
```

## Referencias & Créditos

### Referencias de Arquitectura y UX
- **HatchZip** — inspiración para la extracción In-Place de ZIP en orden inverso de offsets (`fsync` + truncamiento progresivo).
- **Solid Explorer** & **ZArchiver** — inspiración de flujo para panel doble, selección continua por arrastre y gestión de archivos comprimidos/paquetes.

### Bibliotecas Open-Source
- **Shizuku** (`dev.rikka.shizuku:api`, `dev.rikka.shizuku:provider`) por RikkaApps — servicio IPC privilegiado vía ADB/root.
- **Zip4j** (`net.lingala.zip4j:zip4j`) por Srikanth Reddy Lingala — soporte ZIP/ZIP64 y cifrado AES-256.
- **Apache Commons Compress** (`org.apache.commons:commons-compress`) — códecs y contenedores 7z, TAR, GZ, BZ2, XZ y LZ4 frame.
- **XZ for Java** (`org.tukaani:xz`) por Tukaani Project — compresión y descompresión LZMA2/XZ.
- **SMBJ** (`com.hierynomus:smbj`) — cliente SMB2/SMB3 para recursos compartidos en red local.
- **Apache Commons Net** (`commons-net:commons-net`) — soporte para protocolos clientes FTP y FTPS.
- **Coil 3** (`io.coil-kt.coil3:coil-compose`) — carga asíncrona de imágenes y miniaturas.
- **Jetpack Compose**, **Material 3**, **AndroidX DocumentFile**, **AndroidX DataStore** y **Kotlin / kotlinx.serialization**.

## Enlaces

- GitHub: https://github.com/dfdx047
- YouTube: https://www.youtube.com/@DFDX47
- Discord: https://discord.gg/nXSANX9V6k
- Ko-fi: https://ko-fi.com/dfdx047

## Cómo dar crédito

Si haces fork, redistribuyes o reutilizas código de LiquidFiles, conserva los archivos [LICENSE](LICENSE) y [NOTICE](NOTICE) intactos y acredita a:

- **DFD (dfdx047)** — [https://github.com/dfdx047/LiquidFiles](https://github.com/dfdx047/LiquidFiles)

Conserva también los avisos originales de copyright y licencia de los componentes de terceros listados en [NOTICE](NOTICE).

## Licencia

Distribuido bajo la [Licencia MIT](LICENSE). Consulta [NOTICE](NOTICE) para atribuciones de terceros y [CHANGELOG.md](CHANGELOG.md) para ver las notas de versión.
