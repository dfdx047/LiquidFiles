# Changelog

Notas de versão do **LiquidFiles** / Release notes for **LiquidFiles** / Notas de la versión de **LiquidFiles**.

---

## v0.1-beta — 2026-12-06

### 🇧🇷 Português (Brasil)

Primeira beta pública do LiquidFiles — o gerenciador de arquivos em "vidro líquido" para Android.

- **Temas visuais**: Liquid Glass (glassmorphism com orbes animados e blur), Sólido Material You (cores dinâmicas) e Synthwave (neon magenta/ciano), com paleta de 7 cores de destaque.
- **Backends de acesso**: armazenamento local, Root, Shizuku/ADB e SAF, com selo de privilégio ativo e abas independentes.
- **Compactação/extração multi-formato**: ZIP (AES-256 opcional), 7z, TAR, TAR.GZ, TAR.BZ2, TAR.XZ — listar, extrair, testar CRC e compactar (níveis de compressão + senha).
- **Extração In-Place estilo HatchZip** (ZIP/ZIP64): fsync + truncate em tempo real, checagem de espaço e confirmação.
- **Instalador de pacotes**: APK, APKS, XAPK, APKKM (splits + OBB) com instalação silenciosa via Root/Shizuku e fallback nativo.
- **Gerenciador de apps**: filtros/busca, seleção múltipla, backup .apk/.apks, desinstalar, limpar cache e info.
- **Painel Duplo** e múltiplas abas; fila de tarefas em segundo plano com notificação e painel de progresso (MB/s, cancelar).
- **Editor embutido** (TXT/XML/Markdown/JSON/código): preview Markdown, busca, nº de linhas, quebra e aviso >5 MB; criação de arquivos novos com pré-visualização.
- **UI/UX**: barra superior expansível, troca de abas animada, esmaecimento fosco de rolagem, modo horizontal adaptativo e sliders de blur/transparência do vidro.
- **Build Release otimizado**: R8 minify + shrink de recursos (APK ~4,4 MB), assinado com keystore local fora do git.

### 🇺🇸 English

First public beta of LiquidFiles — the "liquid glass" file manager for Android.

- **Visual themes**: Liquid Glass (glassmorphism with animated orbs and blur), Solid Material You (dynamic colors) and Synthwave (neon magenta/cyan), with a 7-color accent palette.
- **Access backends**: local storage, Root, Shizuku/ADB and SAF, with an active-privilege badge and independent tabs.
- **Multi-format compression/extraction**: ZIP (optional AES-256), 7z, TAR, TAR.GZ, TAR.BZ2, TAR.XZ — list, extract, CRC test and compress (levels + password).
- **HatchZip-style In-Place extraction** (ZIP/ZIP64): real-time fsync + truncate, free-space check and confirmation.
- **Package installer**: APK, APKS, XAPK, APKM (splits + OBB) with silent install via Root/Shizuku and native fallback.
- **App manager**: filters/search, multi-select, .apk/.apks backup, uninstall, clear cache and app info.
- **Dual Panel** and multiple tabs; background task queue with notification and progress pill (MB/s, cancel).
- **Built-in editor** (TXT/XML/Markdown/JSON/code): Markdown preview, search, line numbers, word wrap and >5 MB warning; new-file creation with preview.
- **UI/UX**: expanding top bar, animated tab switching, frosted scroll-edge fade, adaptive landscape mode and glass blur/transparency sliders.
- **Optimized Release build**: R8 minify + resource shrinking (~4.4 MB APK), signed with a local keystore kept out of git.

### 🇪🇸 Español

Primera beta pública de LiquidFiles — el gestor de archivos de "vidrio líquido" para Android.

- **Temas visuales**: Liquid Glass (glassmorphism con orbes animados y blur), Sólido Material You (colores dinámicos) y Synthwave (neón magenta/cian), con paleta de 7 colores de acento.
- **Backends de acceso**: almacenamiento local, Root, Shizuku/ADB y SAF, con sello de privilegio activo y pestañas independientes.
- **Compresión/extracción multi-formato**: ZIP (AES-256 opcional), 7z, TAR, TAR.GZ, TAR.BZ2, TAR.XZ — listar, extraer, probar CRC y comprimir (niveles + contraseña).
- **Extracción In-Place estilo HatchZip** (ZIP/ZIP64): fsync + truncate en tiempo real, comprobación de espacio y confirmación.
- **Instalador de paquetes**: APK, APKS, XAPK, APKM (splits + OBB) con instalación silenciosa vía Root/Shizuku y respaldo nativo.
- **Gestor de apps**: filtros/búsqueda, selección múltiple, respaldo .apk/.apks, desinstalar, limpiar caché e info.
- **Panel Doble** y múltiples pestañas; cola de tareas en segundo plano con notificación y píldora de progreso (MB/s, cancelar).
- **Editor integrado** (TXT/XML/Markdown/JSON/código): vista previa Markdown, búsqueda, nº de líneas, ajuste y aviso >5 MB; creación de archivos nuevos con previsualización.
- **UI/UX**: barra superior expandible, cambio de pestañas animado, desvanecido escarchado de desplazamiento, modo horizontal adaptativo y sliders de blur/transparencia del vidrio.
- **Build Release optimizado**: R8 minify + reducción de recursos (APK ~4,4 MB), firmado con una keystore local fuera de git.