# Changelog

Release notes for **LiquidFiles** / Notas de versão do **LiquidFiles** / Notas de la versión de **LiquidFiles**.

---

## v0.6.2-beta — 2026-12-25

### English
- **In-app Auto-Updater (fixed HTTP 404 + System Notification + Changelog pop-up)**:
  - Fixed *"Check for updates"* failing with HTTP 404 on repositories with pre-releases: `AppUpdater` now queries `/repos/dfdx047/LiquidFiles/releases?per_page=10` directly, skips drafts, picks the highest release via a pre-release-aware SemVer comparator (`0.6.2-beta > 0.6.1-beta`, `0.7.0 > 0.6.2-beta`), and extracts the `.apk` asset cleanly.
  - Enhanced the in-app Material 3 / Liquid Glass update pop-up showing `current → new` version, scrollable changelog in the active app language (with EN/PT/ES selector and full-body fallback), **Update now** (download with progress + `FileProvider` install), **Later**, and **Ignore this version**.
  - Added a dedicated system notification channel (`liquidfiles_updates`, Android 13+ `POST_NOTIFICATIONS` compliant) when a new release is detected; tapping the notification opens LiquidFiles directly into the update pop-up with changelog.
- **Persistent Tabs — Closed tabs never come back**:
  - Added `TabsSessionStore` + `TabSessionPlanner` persisting open tabs and the active tab index synchronously (`commit()`) on every tab open, close, switch, and navigation — closing a tab and immediately force-stopping/removing the app from Recents will never bring the closed tab back.
- **Settings — Startup behavior (new)**:
  - Added a clear **Startup behavior** option in *Settings → Tabs & Storage*:
    - **Restore last session (Where I left off)**: reopens the exact tabs/folders left open when exiting, strictly respecting closed tabs.
    - **Open on Home folder**: always starts clean in the configured default Home folder (Internal Storage or Downloads) without restoring old tabs.
- **i18n & Quality**: 100% XML string parity across EN, PT-BR, and ES (`values`, `values-pt`, `values-es`), plus new unit tests (`GitHubUpdaterTest` and `TabPersistenceTest`).

### Português (Brasil)
- **Auto-Updater no aplicativo (correção do erro 404 + Notificação + Pop-up com Changelog)**:
  - Corrigido o erro **HTTP 404** ao clicar em *"Verificar atualizações"* em repositórios com pre-releases: `AppUpdater` agora consulta `/repos/dfdx047/LiquidFiles/releases?per_page=10` diretamente, filtra rascunhos (`draft == false`), seleciona a versão mais recente via comparador SemVer com suporte a pre-release (`0.6.2-beta > 0.6.1-beta`, `0.7.0 > 0.6.2-beta`) e identifica o asset `.apk`.
  - Aprimorado o pop-up de atualização dentro do app exibindo `versão atual → nova versão`, changelog rolável no idioma ativo (com seletor PT/EN/ES e fallback seguro), **Atualizar agora** (download com progresso + instalação via `FileProvider`), **Depois** e **Ignorar esta versão**.
  - Adicionada notificação dedicada do sistema (`liquidfiles_updates`, respeitando `POST_NOTIFICATIONS` no Android 13+) ao detectar atualização; tocar na notificação abre o LiquidFiles direto no pop-up com o changelog.
- **Abas persistentes — Abas fechadas não voltam mais**:
  - Criados `TabsSessionStore` e `TabSessionPlanner` com persistência imediata síncrona (`commit()`) ao fechar, abrir, trocar de aba ou navegar — fechar uma aba e matar o app nos recentes logo em seguida nunca mais faz a aba fechada reaparecer.
- **Configurações — Comportamento ao iniciar o app (novo)**:
  - Nova opção em *Configurações → Abas & Armazenamento* permitindo escolher entre:
    - **Restaurar última sessão (Onde parei)**: reabre nas abas e pastas abertas ao sair, respeitando abas fechadas.
    - **Abrir na pasta Início**: inicia sempre limpo na pasta inicial padrão (Armazenamento Interno ou Downloads), sem restaurar abas antigas.
- **Traduções & Qualidade**: paridade completa em XML (EN, PT-BR, ES) e novos testes unitários (`GitHubUpdaterTest` e `TabPersistenceTest`).

### Español
- **Auto-Updater integrado (corrección del error 404 + Notificación + Pop-up con Changelog)**:
  - Corregido el error **HTTP 404** al pulsar *"Buscar actualizaciones"* cuando el repositorio tiene pre-releases: `AppUpdater` consulta directamente `/repos/dfdx047/LiquidFiles/releases?per_page=10`, descarta borradores, selecciona la versión más reciente mediante comparador SemVer con soporte pre-release (`0.6.2-beta > 0.6.1-beta`, `0.7.0 > 0.6.2-beta`) y detecta el archivo `.apk`.
  - Mejorado el diálogo integrado mostrando `versión actual → nueva versión`, changelog desplazable en el idioma activo (con selector PT/EN/ES y respaldo seguro), **Actualizar ahora** (descarga con progreso e instalación vía `FileProvider`), **Después** e **Ignorar esta versión**.
  - Añadida notificación dedicada del sistema (`liquidfiles_updates`, respetando `POST_NOTIFICATIONS` en Android 13+) al detectar una nueva versión; al tocarla se abre LiquidFiles directamente en el diálogo de actualización con el changelog.
- **Pestañas persistentes — Las pestañas cerradas no vuelven**:
  - Añadidos `TabsSessionStore` y `TabSessionPlanner` con persistencia síncrona inmediata (`commit()`) al cerrar, abrir, cambiar de pestaña o navegar: cerrar una pestaña y cerrar la app en recientes jamás la hace reaparecer.
- **Ajustes — Comportamiento al iniciar la app (nuevo)**:
  - Nueva opción en *Ajustes → Pestañas y Almacén* para elegir entre **Restaurar última sesión (Donde lo dejé)** y **Abrir en la carpeta Inicio**.
- **Traducciones y Calidad**: paridad 100% en XML (EN, PT-BR, ES) y nuevas pruebas unitarias (`GitHubUpdaterTest` y `TabPersistenceTest`).

---

## v0.6.1-beta — 2026-12-25

### English
- **Archive browsing (`.zip`, `.7z`, `.rar`, `.tar.*`)**:
  - Fixed tapping folders inside archives duplicating the root folder and then showing "Empty folder": `openEntry` now routes internal folders through the virtual archive navigator (`ArchiveBrowser`) with normalized paths, cached entry listings for instant subfolder navigation, single-entry preview extraction when opening files inside archives, and full archive segments in the top breadcrumb bar.
- **Background task notification (`FileOperationService`)**:
  - Fixed extraction notification getting stuck at 100% with the Cancel button visible after completion or cancellation: eliminated the race condition where terminal tasks (`COMPLETED`/`CANCELLED`/`FAILED`) or late progress callbacks reposted the notification, synchronized notification updates with `try / finally`, always calling `stopForeground(STOP_FOREGROUND_REMOVE)` + `NotificationManager.cancel(id)`, and cleaning up partial output when cancelled.
- **Video opening, "Always" default apps & performance**:
  - Added a dedicated Liquid Glass **"Open with"** dialog (`Just once` / `Always`), persisted per MIME category (`DefaultAppStore`), using `setDataAndType`, `ClipData`, `FLAG_GRANT_READ_URI_PERMISSION`, explicit `grantUriPermission` for the target package, and automatic MIME fallback (`video/mp4` → `video/*`).
  - Added a **Default apps** manager in Settings (System & Language) and inside the "Open with" dialog to inspect and clear saved defaults.
  - Eliminated video playback/scrolling lag and resource exhaustion: bounded video thumbnail decoders (`Semaphore(2)` + `limitedParallelism(2)`), wired real `CancellationSignal` to coroutine cancellation, switched to memory-bounded `LruCache`, enabled zero-copy SAF content URIs, deduplicated/LRU-capped `open_cache`, and moved startup cache cleanup off the Main Thread.
- **Breadcrumb — Copy path on long-press (new)**:
  - Long-pressing any folder segment in the top breadcrumb bar (including inside open archives and Dual Panel headers) opens a **Copy path** menu with haptic feedback and copies the full path up to that segment to the clipboard, while single-tap continues navigating normally.
- **Automation / Rules**:
  - Fixed **Include subfolders** skipping child folders when the destination was a parent/ancestor folder, equal to the source folder, or left over from a previous action; added canonical path comparison, symlink loop protection, and recursive SAF (`DocumentFile`) + Root traversal with identical Dry-Run and Execute plans.
  - Fixed **"When the app opens"** trigger being blocked for 15 minutes: removed the 15-minute DataStore lock and replaced it with lifecycle-aware (`ON_START`/`ON_STOP`) in-memory session protection so leaving and reopening the app always triggers automation while rotations/recompositions do not double-fire.
- **Android 10–17 & i18n**: verified `minSdk 29` through Android 16/17 (`displayCutoutPadding`, `imePadding`, edge-to-edge, Predictive Back, `dataSync` FGS) and added full XML translations (`values`, `values-pt`, `values-es`).

### Português (Brasil)
- **Navegação em arquivos compactados (`.zip`, `.7z`, `.rar`, `.tar.*`)**:
  - Corrigido o bug ao tocar em pastas dentro de compactados que duplicava a pasta raiz e depois exibia "Pasta vazia": `openEntry` agora navega corretamente pela árvore virtual (`ArchiveBrowser`) com normalização de caminhos, cache de listagem por aba para navegação instantânea em múltiplos níveis, extração sob demanda ao abrir arquivos internos e segmentos do compactado na barra de diretório.
- **Notificação de extração (`FileOperationService`)**:
  - Corrigida a notificação de extração que ficava presa em 100% com o botão Cancelar após concluir ou cancelar: eliminada a condição de corrida que republicava tarefas terminais ou callbacks atrasados, ciclo de vida protegido com `try / finally` + sincronização, encerramento garantido com `stopForeground(STOP_FOREGROUND_REMOVE)` + `NotificationManager.cancel(id)` e remoção de parciais ao cancelar.
- **Abertura de vídeos, app padrão ("Sempre") e desempenho**:
  - Novo diálogo Liquid Glass **"Abrir com"** (**Apenas uma vez** / **Sempre**) com persistência por categoria MIME (`DefaultAppStore`), `setDataAndType`, `ClipData`, `FLAG_GRANT_READ_URI_PERMISSION`, `grantUriPermission` explícito para o pacote escolhido e fallback automático de MIME (`video/mp4` → `video/*`).
  - Adicionada opção **Apps padrão** em Configurações (Sistema & Idioma) e no próprio diálogo "Abrir com" para remover ou **Limpar apps padrão**.
  - Corrigida a lentidão extrema ao listar/abrir vídeos: limite de concorrência em decoders de miniatura (`Semaphore(2)` + `limitedParallelism(2)`), `CancellationSignal` real conectado ao cancelamento de coroutines, `LruCache` limitado por memória, abertura SAF sem cópia temporária, cache deduplicado com teto LRU e limpeza de cache fora da Main Thread.
- **Barra de diretório — Copiar caminho ao segurar (novo)**:
  - Pressionar e segurar (long-press) qualquer segmento na barra de diretório superior (inclusive em compactados abertos e cabeçalhos do Painel Duplo) exibe a opção **Copiar caminho**, copiando o caminho completo até aquele segmento com feedback visual e tátil, mantendo o toque simples para navegar.
- **Automação / Regras**:
  - Corrigida a opção **Incluir subpastas**, que pulava subpastas quando o destino era pasta pai/ancestral, igual à origem ou residual de outra ação; adicionada comparação por caminho canônico, proteção contra loops de symlink e varredura recursiva em Local `File`, SAF (`DocumentFile`) e Root com o mesmo plano em Simular e Executar.
  - Corrigido o gatilho **Ao abrir o app**: removido o bloqueio de 15 minutos e substituído por observação de ciclo de vida (`ON_START`/`ON_STOP`) com guarda em memória, garantindo disparo imediato sempre que o usuário sai e reabre o app sem re-disparar em rotações/recomposições.
- **Android 10–17 & Traduções**: compatibilidade validada de Android 10 (API 29) até Android 16/17 (`displayCutoutPadding`, `imePadding`, edge-to-edge, Predictive Back, `dataSync` FGS) com chaves XML completas em EN, PT-BR e ES.

### Español
- **Navegación dentro de archivos comprimidos (`.zip`, `.7z`, `.rar`, `.tar.*`)**:
  - Corregido el error al tocar carpetas internas que duplicaba la carpeta raíz y luego mostraba "Carpeta vacía": `openEntry` ahora navega por el árbol virtual (`ArchiveBrowser`) con normalización de rutas, caché de listado para navegación instantánea en múltiples niveles, extracción bajo demanda al abrir archivos internos y segmentos del archivo comprimido en la barra de directorio.
- **Notificación de extracción (`FileOperationService`)**:
  - Corregida la notificación atascada al 100% con el botón Cancelar tras finalizar o cancelar: eliminada la condición de carrera con callbacks tardíos o tareas terminales, ciclo protegido con `try / finally`, cierre garantizado mediante `stopForeground(STOP_FOREGROUND_REMOVE)` + `NotificationManager.cancel(id)` y limpieza de archivos parciales al cancelar.
- **Apertura de videos, app predeterminada ("Siempre") y rendimiento**:
  - Nuevo diálogo Liquid Glass **"Abrir con"** (**Solo una vez** / **Siempre**) con persistencia por categoría MIME (`DefaultAppStore`), `setDataAndType`, `ClipData`, `FLAG_GRANT_READ_URI_PERMISSION`, `grantUriPermission` explícito para el paquete elegido y fallback automático de MIME (`video/mp4` → `video/*`).
  - Nueva sección **Apps predeterminadas** en Ajustes (Sistema e Idioma) y acceso directo en "Abrir con" para **Borrar apps predeterminadas**.
  - Eliminada la lentitud extrema al listar/abrir videos: límite de decodificadores concurrentes (`Semaphore(2)` + `limitedParallelism(2)`), `CancellationSignal` real conectado a la cancelación de coroutines, `LruCache` por memoria, URIs SAF sin copia temporal y limpieza de caché fuera del hilo principal.
- **Barra de directorio — Copiar ruta al mantener pulsado (nuevo)**:
  - Mantener pulsado cualquier segmento de la barra de directorio superior (incluidos archivos comprimidos y Panel Doble) abre **Copiar ruta**, copiando la ruta completa hasta ese segmento con respuesta táctil y visual, manteniendo el toque simple para navegar.
- **Automatización / Reglas**:
  - Corregida la opción **Incluir subcarpetas** (que omitía subcarpetas cuando el destino era carpeta padre, igual al origen o residual de otra acción); añadida comparación por ruta canónica, protección contra bucles de enlaces simbólicos y recorrido recursivo en Local `File`, SAF (`DocumentFile`) y Root con el mismo plan para Simular y Ejecutar.
  - Corregido el disparador **Al abrir la app**: eliminado el bloqueo de 15 minutos y sustituido por protección de sesión en memoria ligada al ciclo de vida (`ON_START`/`ON_STOP`) para que salir y volver a abrir la app siempre ejecute las reglas sin duplicarse al rotar la pantalla.
- **Android 10–17 y Traducciones**: compatibilidad verificada desde Android 10 (API 29) hasta Android 16/17 y paridad completa en XML (`values`, `values-pt`, `values-es`).

---

## v0.6.0-beta — 2026-12-10

### English
- **Automation / Rules (new, main menu ⋮)**:
  - Persistent rules (DataStore) you can create, edit, enable/disable and delete, with a short run history and "last run" on each card.
  - Filters: source folder (optionally with subfolders), extensions, name starts with / contains, minimum age (1 h, 1 d, 7 d, 30 d).
  - Actions: **Move**, **Copy**, **Rename** with tokens (`{name}`, `{date}`, `{time}`, `{ext}`, e.g. `{date}_{name}` or `pre_{name}_suf`) and **Send to Trash** (reversible).
  - Conflict policy: **Skip**, **Auto-rename** (`name (1).ext`) or **Overwrite**.
  - **Simulate** (dry-run) shows exactly what would happen, using the same plan as the real run; **Run now** per rule, **Run all**.
  - Triggers: manual, **on app open** (background, 15-minute debounce) and **periodic** every 6/12/24 h via WorkManager (first run after one full interval).
  - Moved/copied files are indexed by the MediaScanner, so they show up in the Gallery immediately.
  - 1-tap presets: **Telegram → Gallery**, **WhatsApp → Gallery** (copy + skip, safe to run repeatedly) and **Clean APKs from Downloads** (to Trash, older than 1 day).
- **Archives**:
  - Open and extract **RAR / RAR5** (including solid archives) and **.tar.zst** via libarchive.
  - Single-file **.gz / .bz2 / .xz** are now supported.
  - New **TAR.BZ2** and **TAR.XZ** compression; the XZ level is capped by available memory (fixes out-of-memory on "Maximum").
  - Wrong password on 7z/ZIP now asks again instead of reporting "corrupted archive"; the password field is masked and shows the file name.
  - Encrypted RAR shows a clear "not supported" message; failed extractions no longer leave empty folders behind.
  - Fixes: search no longer persists inside archives, the list no longer shows a single item after clearing search, and the "Enter password" button is clickable again.
- **Faster file operations**:
  - Move on the same volume is an instant atomic rename; copy+delete only across volumes (e.g. internal → SD card).
  - Copies use `FileChannel.transferTo` in 8 MB chunks (≈1.46 GB in ~2 s on Odin 2 Mini) and 1 MB buffers elsewhere.
  - SAF folders listed with a single query plus a URI cache (no more `findFile` loops).
  - APK/XAPK install streams with 1 MB buffers.
  - Progress shows %, X MB / Y MB, current file and MB/s, throttled to ~80 ms; Cancel is responsive and removes partial files and empty folders.
- **APK tools & Root**:
  - Fixed APK tools crash and v1 signature digests.
  - Signing with custom JKS/PKCS#12 keystores works.
  - XAPK/.apks pack & install with correct naming.
  - Fixed a race condition in Root folder listing.
- **UI fixes**:
  - SD card tab and storage card stay in sync; the storage card opens the storage sheet during move/copy so the SD card is reachable.
  - No more "ghost" selections after delete/move.
  - Menus and dialogs fit in landscape.
  - Safe create/rename with name validation.
  - "New Folder" button in the paste bar.
- **Quality**: new unit tests (automation engine, persistence, selection, file names, I/O, archives); lint errors fixed.

### Português (Brasil)
- **Automação / Regras (novo, menu ⋮)**:
  - Regras persistentes (DataStore) para criar, editar, ativar/desativar e excluir, com histórico curto e "última execução" em cada card.
  - Filtros: pasta de origem (com subpastas opcionais), extensões, nome começa com / contém, idade mínima (1 h, 1 d, 7 d, 30 d).
  - Ações: **Mover**, **Copiar**, **Renomear** com tokens (`{name}`, `{date}`, `{time}`, `{ext}`, ex.: `{date}_{name}` ou `pre_{name}_suf`) e **Enviar à Lixeira** (reversível).
  - Política de conflito: **Pular**, **Auto-renomear** (`nome (1).ext`) ou **Sobrescrever**.
  - **Simular** (dry-run) mostra exatamente o que aconteceria, com o mesmo plano da execução real; **Executar agora** por regra e **Executar todas**.
  - Gatilhos: manual, **ao abrir o app** (em segundo plano, intervalo mínimo de 15 min) e **periódico** a cada 6/12/24 h via WorkManager (primeira execução após um intervalo inteiro).
  - Arquivos movidos/copiados são indexados pelo MediaScanner e aparecem na Galeria na hora.
  - Presets de 1 toque: **Telegram → Galeria**, **WhatsApp → Galeria** (cópia + pular, pode rodar várias vezes sem duplicar) e **Limpar APKs de Downloads** (para a Lixeira, mais antigos que 1 dia).
- **Arquivos compactados**:
  - Abre e extrai **RAR / RAR5** (inclusive sólidos) e **.tar.zst** via libarchive.
  - Suporte a **.gz / .bz2 / .xz** de arquivo único.
  - Nova compressão **TAR.BZ2** e **TAR.XZ**; o nível do XZ é limitado pela memória disponível (corrige falta de memória no "Máxima").
  - Senha errada em 7z/ZIP agora pede de novo em vez de dizer "arquivo corrompido"; o campo de senha é mascarado e mostra o nome do arquivo.
  - RAR criptografado mostra aviso claro de "não suportado"; extrações que falham não deixam pastas vazias.
  - Correções: a busca não persiste mais dentro de arquivos compactados, a lista não mostra só um item após limpar a busca, e o botão "Informar senha" voltou a ser clicável.
- **Operações de arquivo mais rápidas**:
  - Mover no mesmo volume é um rename atômico instantâneo; copiar+apagar só entre volumes (ex.: interno → cartão SD).
  - Cópias usam `FileChannel.transferTo` em blocos de 8 MB (≈1,46 GB em ~2 s no Odin 2 Mini) e buffers de 1 MB nos demais casos.
  - Pastas SAF listadas com uma única consulta + cache de URIs (sem laços de `findFile`).
  - Instalação de APK/XAPK em streaming com buffer de 1 MB.
  - O progresso mostra %, X MB / Y MB, arquivo atual e MB/s, atualizado a cada ~80 ms; Cancelar responde na hora e remove arquivos parciais e pastas vazias.
- **Ferramentas APK & Root**:
  - Corrigido travamento das ferramentas APK e os digests da assinatura v1.
  - Assinatura com keystore JKS/PKCS#12 própria funcionando.
  - Empacotar e instalar XAPK/.apks com nomes corretos.
  - Corrigida condição de corrida na listagem Root.
- **Correções de interface**:
  - Aba e card do cartão SD sincronizados; o card de armazenamento abre a folha de armazenamentos durante mover/copiar, para alcançar o cartão SD.
  - Fim das seleções "fantasma" após excluir/mover.
  - Menus e diálogos cabem em paisagem.
  - Criar/renomear com validação de nome.
  - Botão "Nova Pasta" na barra de colar.
- **Qualidade**: novos testes de unidade (motor de automação, persistência, seleção, nomes de arquivo, E/S, arquivos compactados); erros de lint corrigidos.

### Español
- **Automatización / Reglas (nuevo, menú ⋮)**:
  - Reglas persistentes (DataStore) para crear, editar, activar/desactivar y eliminar, con historial corto y "última ejecución" en cada tarjeta.
  - Filtros: carpeta de origen (con subcarpetas opcionales), extensiones, nombre empieza con / contiene, antigüedad mínima (1 h, 1 d, 7 d, 30 d).
  - Acciones: **Mover**, **Copiar**, **Renombrar** con tokens (`{name}`, `{date}`, `{time}`, `{ext}`, p. ej. `{date}_{name}` o `pre_{name}_suf`) y **Enviar a la Papelera** (reversible).
  - Política de conflicto: **Omitir**, **Auto-renombrar** (`nombre (1).ext`) o **Sobrescribir**.
  - **Simular** (dry-run) muestra exactamente lo que ocurriría, con el mismo plan que la ejecución real; **Ejecutar ahora** por regla y **Ejecutar todas**.
  - Disparadores: manual, **al abrir la app** (en segundo plano, intervalo mínimo de 15 min) y **periódico** cada 6/12/24 h vía WorkManager (primera ejecución tras un intervalo completo).
  - Los archivos movidos/copiados se indexan con el MediaScanner y aparecen en la Galería al instante.
  - Reglas de 1 toque: **Telegram → Galería**, **WhatsApp → Galería** (copiar + omitir, se puede repetir sin duplicar) y **Limpiar APKs de Descargas** (a la Papelera, con más de 1 día).
- **Archivos comprimidos**:
  - Abre y extrae **RAR / RAR5** (incluidos sólidos) y **.tar.zst** vía libarchive.
  - Soporte para **.gz / .bz2 / .xz** de un solo archivo.
  - Nueva compresión **TAR.BZ2** y **TAR.XZ**; el nivel de XZ se limita según la memoria disponible (corrige falta de memoria en "Máxima").
  - Contraseña incorrecta en 7z/ZIP ahora vuelve a pedirla en lugar de indicar "archivo dañado"; el campo de contraseña está oculto y muestra el nombre del archivo.
  - RAR cifrado muestra un aviso claro de "no soportado"; las extracciones fallidas ya no dejan carpetas vacías.
  - Correcciones: la búsqueda ya no persiste dentro de archivos comprimidos, la lista ya no muestra un solo elemento tras limpiar la búsqueda y el botón "Introducir contraseña" vuelve a funcionar.
- **Operaciones de archivo más rápidas**:
  - Mover en el mismo volumen es un renombrado atómico instantáneo; copiar+borrar solo entre volúmenes (p. ej. interno → tarjeta SD).
  - Las copias usan `FileChannel.transferTo` en bloques de 8 MB (≈1,46 GB en ~2 s en el Odin 2 Mini) y búferes de 1 MB en los demás casos.
  - Carpetas SAF listadas con una sola consulta + caché de URIs (sin bucles de `findFile`).
  - Instalación de APK/XAPK en streaming con búfer de 1 MB.
  - El progreso muestra %, X MB / Y MB, archivo actual y MB/s, actualizado cada ~80 ms; Cancelar responde al instante y elimina archivos parciales y carpetas vacías.
- **Herramientas APK y Root**:
  - Corregido el cierre de las herramientas APK y los digests de la firma v1.
  - Firma con keystore JKS/PKCS#12 propia funcionando.
  - Empaquetar e instalar XAPK/.apks con nombres correctos.
  - Corregida una condición de carrera en el listado Root.
- **Correcciones de interfaz**:
  - Pestaña y tarjeta de la tarjeta SD sincronizadas; la tarjeta de almacenamiento abre el panel de almacenamientos al mover/copiar, para llegar a la tarjeta SD.
  - Se acabaron las selecciones "fantasma" tras borrar/mover.
  - Menús y diálogos caben en horizontal.
  - Crear/renombrar con validación de nombre.
  - Botón "Nueva carpeta" en la barra de pegar.
- **Calidad**: nuevas pruebas unitarias (motor de automatización, persistencia, selección, nombres de archivo, E/S, archivos comprimidos); errores de lint corregidos.

---

## v0.5.1-beta — 2026-12-08

### English
- **APK Tools Suite (`data/apk/`)**: added **Clone APK** (binary `AndroidManifest.xml` AXML patcher rewriting `package`, `label`, `authorities`, permissions, and relative component names), **Sign APK** (`apksig` v1/v2/v3 with auto-generated built-in PKCS#12 RSA-2048 keystore or custom `.p12`/`.jks`), and **Inject DocumentsProvider** (adds compiled `InjectedDocumentsProvider` DEX + manifest declaration exposing `/data/data/<pkg>` and `Android/data/<pkg>` via SAF), available in both `FileActionsSheet` (any backend) and `AppsScreen` (single selected app).
- **Unified "Add Storage" & Custom Shortcuts**: added `AddStorageDialog` in `StorageModeSheet` (DocumentsProvider/SAF, Cloud, Local Network, Folder Shortcut), `CustomizeShortcutsDialog` to toggle default shortcuts and add/remove pinned custom folders across top shortcuts & storage drawer, plus **Pin to shortcuts** in `FileActionsSheet`.
- **Google Drive & OAuth Improvements**: added native Google Play Services `AuthorizationClient` sign-in with silent token refresh, encrypted in-app OAuth Client ID setup, single-slash `com.dfdx047.liquidfiles:/oauth2callback` support for Google OAuth, visible error diagnostics, and 1-tap SAF connection for Google Drive.
- **UX & Visual Fixes**: fixed taskbar transparency (`0%`–`100%`) in Solid theme (`LiquidGlass.kt` & `SettingsScreen.kt`), Back button now navigates up folders while moving/copying instead of canceling the clipboard, fixed full width of the **App language** card in `SettingsScreen`, and balanced button layout & text contrast in `AddCloudDialog` / `GlassButton`.

### Português (Brasil)
- **Suíte de Ferramentas APK (`data/apk/`)**: adicionados **Clonar APK** (`AxmlEditor` reescrevendo `package`, `label`, `authorities`, permissões e componentes relativos), **Assinar APK** (`apksig` v1/v2/v3 com chave PKCS#12 RSA-2048 embutida ou `.p12`/`.jks` própria) e **Injetar DocumentsProvider** (injeta DEX `InjectedDocumentsProvider` + declaração no manifesto expondo `/data/data/<pkg>` e `Android/data/<pkg>` via SAF), disponíveis no menu de contexto `⋮` e em `AppsScreen`.
- **"Adicionar Armazenamento" Unificado & Atalhos Personalizáveis**: novo `AddStorageDialog` no `StorageModeSheet` (DocumentsProvider/SAF, Nuvem, Rede Local e Atalho de Pasta), `CustomizeShortcutsDialog` para ocultar/exibir atalhos padrão e adicionar/remover pastas fixadas, além da ação **Fixar nos atalhos** em `FileActionsSheet`.
- **Melhorias no Google Drive & OAuth**: login nativo via Google Play Services (`AuthorizationClient`) com renovação silenciosa de token, configuração criptografada in-app de Client IDs, callback `com.dfdx047.liquidfiles:/oauth2callback` para Google OAuth, exibição clara de erros e atalho de 1 toque via SAF para o Google Drive.
- **Correções de UX & Visual**: transparência da barra inferior (`0%`–`100%`) corrigida no tema Sólido (`LiquidGlass.kt` e `SettingsScreen.kt`), botão Voltar agora sobe pastas durante Mover/Copiar sem cancelar o clipboard, card **Idioma do aplicativo** com largura total em `SettingsScreen`, e contraste/alinhamento corrigidos nos botões de `AddCloudDialog` / `GlassButton`.

### Español
- **Suite de Herramientas APK (`data/apk/`)**: añadidos **Clonar APK** (parcheo binario de `AndroidManifest.xml` reescribiendo `package`, `label`, `authorities`, permisos y componentes relativos), **Firmar APK** (`apksig` v1/v2/v3 con keystore PKCS#12 RSA-2048 integrada o `.p12`/`.jks` propia) e **Inyectar DocumentsProvider** (añade DEX `InjectedDocumentsProvider` + declaración en el manifiesto exponiendo `/data/data/<pkg>` y `Android/data/<pkg>` vía SAF), accesibles desde `FileActionsSheet` y `AppsScreen`.
- **"Añadir Almacenamiento" Unificado y Atajos Personalizables**: nuevo `AddStorageDialog` en `StorageModeSheet` (DocumentsProvider/SAF, Nube, Red Local y Atajo de Carpeta), `CustomizeShortcutsDialog` para activar/ocultar atajos predeterminados y añadir/quitar carpetas fijadas, además de **Fijar en atajos** en `FileActionsSheet`.
- **Mejoras en Google Drive y OAuth**: inicio nativo con Google Play Services (`AuthorizationClient`) y renovación silenciosa de tokens, configuración cifrada in-app de Client IDs, soporte de callback `com.dfdx047.liquidfiles:/oauth2callback` para Google OAuth, diagnóstico visible de errores y conexión directa de Google Drive vía SAF en 1 toque.
- **Correcciones de UX e Interfaz**: corregida la transparencia de la barra inferior (`0%`–`100%`) en el tema Sólido (`LiquidGlass.kt` y `SettingsScreen.kt`), el botón Atrás ahora sube carpetas al mover/copiar sin cancelar el portapapeles, corregido el ancho completo de **Idioma de la app** en `SettingsScreen`, y corregido el diseño y contraste de botones en `AddCloudDialog` / `GlassButton`.

---

## v0.5.0-beta — 2026-12-08

### English
- **Modular Cloud Storage (`data/cloud/`)**: added `BackendMode.CLOUD` with `CloudProviderClient` and `CloudFileBackend`, supporting **Google Drive** (REST API v3 + resumable upload + native trash), **OneDrive** (Microsoft Graph + chunked upload session), **Dropbox** (API v2 + upload session), **WebDAV** (`PROPFIND`/`MKCOL`/`MOVE`/`PUT` streaming with presets for Nextcloud, Koofr, pCloud, and Custom), and **S3 Compatible** (lightweight AWS Signature v4 + Multipart Upload for Cloudflare R2, Backblaze B2, MinIO, Wasabi, and AWS S3).
- **OAuth 2.0 PKCE & Encrypted Keystore Storage**: added `CloudOAuthManager` (Chrome Custom Tabs + `com.dfdx047.liquidfiles://oauth2callback` deep link + automatic token refresh), `BuildConfig` Client IDs via `local.properties`, and AES-256-GCM encryption via Android Keystore in `CloudAccountStore`, plus `AddCloudDialog` (connection tester) and **Send to Cloud** (`SendToCloudDialog` with cloud folder browser + **New folder** button).
- **Native Multi-Core Archive Engine (JNI + NEON)**: added C++17 `libliquidfiles_archive.so` powered by vendored `libdeflate v1.27` with ARM64 NEON SIMD and ARMv8 hardware CRC32/PMULL acceleration plus parallel multi-core worker pools for fast ZIP and TAR.GZ compression and extraction.
- **Long-Press Range Selection**: holding any second item while selection mode is active selects the entire contiguous range between anchor and target in both `FilesScreen` and `AppsScreen`.
- **Streamlined `StorageModeSheet`**: enabled instant 1-gesture/1-tap dismiss (`skipPartiallyExpanded = true`), added a discreet header Close button, removed duplicate Apps/Settings entries, integrated the **Cloud** section, made **Advanced Access** (`Root /`, `/Android/data`, `/Android/obb`) compact, collapsed **Privileges — Live Status** by default, and paired Trash/Tasks side by side.
- **Flash-Free Package Inspection**: added a 250 ms debounce before showing `BusyOverlay` when inspecting `.apk`, `.xapk`, `.apks`, or `.apkm` files so `PackageInspectorSheet` opens directly without flashing over the list.

### Português (Brasil)
- **Armazenamento em Nuvem Modular (`data/cloud/`)**: adicionado `BackendMode.CLOUD` com `CloudProviderClient` e `CloudFileBackend`, suportando **Google Drive** (REST API v3 + upload resumable + lixeira nativa), **OneDrive** (Microsoft Graph + upload session), **Dropbox** (API v2 + upload session), **WebDAV** (`PROPFIND`/`MKCOL`/`MOVE`/`PUT` em streaming com presets Nextcloud, Koofr, pCloud e Custom) e **S3 Compatível** (AWS Signature v4 leve + Multipart Upload para Cloudflare R2, Backblaze B2, MinIO, Wasabi e AWS S3).
- **OAuth 2.0 PKCE & Criptografia Keystore**: adicionados `CloudOAuthManager` (Chrome Custom Tabs + deep link `com.dfdx047.liquidfiles://oauth2callback` + refresh automático), Client IDs via `local.properties` (`BuildConfig`), armazenamento criptografado AES-256-GCM no Android Keystore em `CloudAccountStore`, `AddCloudDialog` (com **Testar Conexão**) e ação **Enviar para a Nuvem** (`SendToCloudDialog` com navegação de pastas + botão **Nova pasta**).
- **Motor Nativo Multi-Core (JNI + NEON)**: nova biblioteca C++17 `libliquidfiles_archive.so` com `libdeflate v1.27`, aceleração ARM64 NEON SIMD + CRC32/PMULL por hardware e pool multi-core para compactação e extração ultrarrápida em ZIP e TAR.GZ.
- **Seleção de Intervalo por Toque Longo**: segurar um segundo item com o modo de seleção ativo seleciona todos os itens entre o primeiro e o segundo na `FilesScreen` e na `AppsScreen`.
- **Gaveta `StorageModeSheet` Enxuta**: fechamento imediato em 1 gesto/toque (`skipPartiallyExpanded = true`), botão discreto de fechar no cabeçalho, remoção de atalhos duplicados do dock, seção **Nuvem** integrada, **Acesso Avançado** compacto (`Raiz /`, `/Android/data`, `/Android/obb`), **Privilégios — Status ao Vivo** recolhidos por padrão e botões compactos de **Lixeira** e **Tarefas**.
- **Inspeção de Pacotes Sem Flash**: adicionado debounce de 250 ms antes de exibir `BusyOverlay` ao inspecionar `.apk`, `.xapk`, `.apks` ou `.apkm`, abrindo o `PackageInspectorSheet` diretamente sem piscar sobre a lista.

### Español
- **Almacenamiento en la Nube Modular (`data/cloud/`)**: añadido `BackendMode.CLOUD` con `CloudProviderClient` y `CloudFileBackend`, compatible con **Google Drive** (REST API v3 + subida reanudable + papelera nativa), **OneDrive** (Microsoft Graph + sesión de subida), **Dropbox** (API v2 + sesión de subida), **WebDAV** (`PROPFIND`/`MKCOL`/`MOVE`/`PUT` en streaming con ajustes rápidos Nextcloud, Koofr, pCloud y Custom) y **S3 Compatible** (AWS Signature v4 ligero + Multipart Upload para Cloudflare R2, Backblaze B2, MinIO, Wasabi y AWS S3).
- **OAuth 2.0 PKCE y Almacenamiento Cifrado Keystore**: añadidos `CloudOAuthManager` (Chrome Custom Tabs + enlace profundo `com.dfdx047.liquidfiles://oauth2callback` + renovación automática), Client IDs en `local.properties` (`BuildConfig`), cifrado AES-256-GCM en Android Keystore con `CloudAccountStore`, `AddCloudDialog` (con **Probar Conexión**) y **Enviar a la Nube** (`SendToCloudDialog` con explorador de carpetas + botón **Nueva carpeta**).
- **Motor Nativo Multi-Core (JNI + NEON)**: nueva librería C++17 `libliquidfiles_archive.so` basada en `libdeflate v1.27` con aceleración ARM64 NEON SIMD y CRC32/PMULL por hardware junto a ejecución paralela para comprimir y extraer ZIP y TAR.GZ.
- **Selección de Rango por Pulsación Larga**: mantener pulsado otro elemento durante el modo de selección selecciona todos los elementos intermedios tanto en `FilesScreen` como en `AppsScreen`.
- **`StorageModeSheet` Simplificada**: cierre inmediato con un gesto/toque (`skipPartiallyExpanded = true`), botón discreto de cerrar en el encabezado, eliminación de accesos duplicados del dock, sección **Nube** integrada, **Acceso Avanzado** compacto (`Raíz /`, `/Android/data`, `/Android/obb`), **Privilegios — Estado en Vivo** contraído por defecto y botones compactos de **Papelera** y **Tareas**.
- **Inspección de Paquetes Sin Parpadeos**: añadido debounce de 250 ms antes de mostrar `BusyOverlay` al inspeccionar `.apk`, `.xapk`, `.apks` o `.apkm`, abriendo `PackageInspectorSheet` directamente sin parpadear sobre la lista.

---

## v0.4.0-beta — 2026-12-08

### English
- **Zero-Shift Selection Mode**: removed the inline top chip bar that pushed lists/grids downward during long-press; fixed-height `TopBar` now switches in-place to the selection header (`X selected`, Select All, Invert, Close) while the floating bottom overlay holds quick selection chips (`Select All`, `Invert`, `Range`).
- **Drag-to-Select Toggle**: added `dragToSelectEnabled` preference (`SettingsRepository` + Settings → View & Interaction); turning it off keeps long-press single-item selection without continuous drag selection or auto-scroll.
- **Live Task Progress Bars**: continuous 64 KB chunked progress emission across Copy, Move, Extract, Verify, and Compress (`JvmArchiveEngine`, `FileOperationService`, `TaskQueueManager`), precomputed folder sizes for native Move, smooth speed window, Material 3 `LinearProgressIndicator` (indeterminate while calculating size, determinate during transfer) in `TasksScreen`, new floating `ActiveTaskProgressPill` in `FilesScreen`, and throttled persistent notifications.
- **"New Folder" in Destination Pickers**: added a **New folder** (`CreateNewFolder`) button to `ClipboardActionBar` (creates and enters the new folder immediately across all backends) as well as to `ExtractDialog` and the new `FolderPickerDialog` folder browser.
- **Restored & Hardened In-Place Extraction**: restored `SpacePlanner` reduced in-place space calculation (including split ZIP `.z01`–`.z99` parts), instant cached space recalculation in `ExtractDialog`, preserved `inPlace` flag on `ArchiveJournal` resume, and safe post-completion truncation/deletion (original archive is never deleted on error or cancellation).
- **Interactive First-Install Onboarding Wizard**: 4-step live-preview setup assistant in `WelcomeScreen` (Language `PT / EN / ES` with instant live switching + Storage Permission, Visual Style/Theme + Pure Black OLED + Accent/Material You, List vs Grid + Compact Mode + Detail Level, and Multi-Tab / Dual Panel / Drag-to-Select), persisted via `onboardingCompleted` and `appLanguage`, plus a replay shortcut in Settings.

### Português (Brasil)
- **Seleção Sem Deslocamento de Layout**: removida a barra de chips acima da lista que empurrava os arquivos durante o toque longo; a `TopBar` de altura fixa agora alterna no mesmo espaço para o cabeçalho de seleção (`X selecionado(s)`, Selecionar tudo, Inverter, Fechar), mantendo os chips rápidos (`Selecionar tudo`, `Inverter`, `Intervalo`) no overlay inferior.
- **Toggle "Deslizar para selecionar"**: adicionada a preferência `dragToSelectEnabled` (`SettingsRepository` + Configurações → Visualização e Interação); quando desligada, pressionar e segurar apenas seleciona o item sem arraste contínuo nem auto-rolagem.
- **Barras de Progresso ao Vivo nas Tarefas**: emissão contínua em blocos de 64 KB para Copiar, Mover, Extrair, Verificar e Compactar (`JvmArchiveEngine`, `FileOperationService`, `TaskQueueManager`), tamanho pré-calculado de pastas no Mover nativo, leitura suave de velocidade, `LinearProgressIndicator` do Material 3 (indeterminada ao calcular tamanho, determinada durante a transferência) na `TasksScreen`, nova pílula flutuante `ActiveTaskProgressPill` na `FilesScreen` e notificação persistente com throttle.
- **Botão "Nova pasta" nos Seletores de Destino**: adicionado botão claro **Nova pasta** (`CreateNewFolder`) na `ClipboardActionBar` (cria e já entra na nova pasta em todos os backends) e no `ExtractDialog` junto ao novo navegador `FolderPickerDialog`.
- **Extração In-Place Restaurada e Corrigida**: restaurado o cálculo de espaço reduzido no `SpacePlanner` (incluindo volumes divididos `.z01`–`.z99`), recálculo instantâneo em cache no `ExtractDialog`, preservação do modo `inPlace` ao retomar pelo `ArchiveJournal` e truncamento/remoção segura somente após conclusão sem erros nem cancelamento.
- **Assistente Interativo de Boas-Vindas (Onboarding)**: assistente inicial em 4 etapas com prévia visual ao vivo na `WelcomeScreen` (Idioma `PT / EN / ES` imediato + Permissão de armazenamento, Tema/Estilo Visual + Preto Puro OLED + Cor de destaque/Material You, Lista vs Grade + Modo Compacto + Nível de Detalhes, e Multi-Abas / Painel Duplo / Deslizar para selecionar), persistido via `onboardingCompleted` e `appLanguage` e reabrível pelas Configurações.

### Español
- **Modo de Selección Sin Desplazamiento**: eliminada la barra superior de chips que desplazaba la lista/cuadrícula durante la pulsación larga; la `TopBar` de altura fija cambia en su lugar al encabezado de selección (`X seleccionado(s)`, Seleccionar todo, Invertir, Cerrar) y el overlay inferior aloja los chips rápidos (`Seleccionar todo`, `Invertir`, `Rango`).
- **Interruptor "Deslizar para seleccionar"**: añadida la preferencia `dragToSelectEnabled` (`SettingsRepository` + Ajustes → Vista e Interacción); al desactivarla, mantener pulsado solo selecciona el elemento sin arrastre continuo ni autodesplazamiento.
- **Barras de Progreso en Vivo en Tareas**: emisión continua en bloques de 64 KB para Copiar, Mover, Extraer, Verificar y Comprimir (`JvmArchiveEngine`, `FileOperationService`, `TaskQueueManager`), tamaño precalculado de carpetas al mover nativamente, cálculo fluido de velocidad, `LinearProgressIndicator` de Material 3 (indeterminada al calcular tamaño, determinada durante la operación) en `TasksScreen`, nueva píldora flotante `ActiveTaskProgressPill` en `FilesScreen` y notificación persistente optimizada.
- **Botón "Nueva carpeta" en Selectores de Destino**: añadido botón **Nueva carpeta** (`CreateNewFolder`) en `ClipboardActionBar` (crea y entra inmediatamente en la carpeta en todos los backends) y en `ExtractDialog` junto al nuevo selector de carpetas `FolderPickerDialog`.
- **Extracción In-Place Restaurada y Reforzada**: restaurado el cálculo de espacio reducido en `SpacePlanner` (incluyendo partes ZIP divididas `.z01`–`.z99`), recálculo instantáneo en caché en `ExtractDialog`, preservación de `inPlace` al reanudar desde `ArchiveJournal` y truncamiento/eliminación segura solo al completar sin errores ni cancelación.
- **Asistente Interactivo de Bienvenida (Onboarding)**: asistente inicial en 4 pasos con vista previa en vivo en `WelcomeScreen` (Idioma `PT / EN / ES` en tiempo real + Permiso de almacenamiento, Estilo Visual/Tema + Negro Puro OLED + Color de acento/Material You, Lista vs Cuadrícula + Modo Compacto + Nivel de Detalles, y Multipestaña / Panel Doble / Deslizar para seleccionar), guardado mediante `onboardingCompleted` y `appLanguage` y accesible desde Ajustes.

---

## v0.3.0-beta — 2026-12-07

### English
- **Auto-Update & Global English Fallback**: added `AppUpdater` (GitHub Releases API with prerelease fallback, semantic/versionCode comparison, trilingual changelog parser supporting Markdown headers/tags/`<!-- lang -->`/`update.json`, streaming APK download to `cacheDir/updates/`, and `FileProvider` install), Liquid Glass `UpdateDialog` (`PT · EN · ES` switcher, progress bar, ignore version), 24h silent auto-check toggle and manual check in Settings/About, plus `AppLanguage.resolve` ensuring English (`en`) fallback for unsupported locales.
- **Library Hub**: expanded `AppsScreen` into a unified Library Hub with Liquid Glass tabs for **Apps**, **Images**, **Videos** (`VideoThumbnail` with cache), and **Documents** (`MediaStore` on-demand query), supporting search, Date/Name/Size sort, List/Grid toggle, Compact Mode, Detail Level, swipe ImageViewer, TextEditor, Share, Trash delete, SHA-256 Properties, and "Open file folder".
- **Local Network (SMB / FTP / FTPS + Built-in FTP Server)**: added `SmbFileBackend` (SMB2/SMB3 via SMBJ), `FtpFileBackend` (FTP/FTPS passive UTF-8 binary via Apache Commons Net), cross-backend copy/move between local storage and remote shares, `LocalNetworkServerService` (lightweight pure-Kotlin FTP foreground server over Wi-Fi with random password or anonymous mode), `LanScanner` (parallel `/24` port 445/21/2121 discovery), and `NetworkScreen` with connection tester.
- **UI & Layout Refinements**: removed duplicate List/Grid icon from `TopBar` (consolidated in `⋮` menu), implemented real **Compact Mode** across file rows and grids, added **Detail Level** (`Minimal` / `Standard` / `Full`) in Settings and `⋮` menu, and dynamically adjusted bottom toast/banner clearance above `FloatingMenu`, selection bar, and clipboard bar.
- **Universal ADB & Privilege Hardening**: added built-in Direct ADB TCP/TLS provider (`AdbProtocolClient`, `AdbWirelessPairing` with TLS 1.3 + SPAKE2 + mDNS discovery, `AdbConnectDialog`) supporting Wireless Debugging, `adb tcpip 5555`, LADB, Brevent, and Termux ADB alongside Shizuku/Sui; hardened `RootShell` and `BackendRouter` command escaping, symlink resolution, and file operations.
- **Unified Task Queue & Package Installer**: consolidated background task management into `TaskQueueManager` + `FileOperationService` (including batch app backup, silent uninstall, and cache clearing via `XapkInstaller`); removed duplicate legacy managers and dead preferences.
- **Archive, XAPK & Concurrency Fixes**: enforced thread-safe `JvmArchiveEngine` cancellation, Zip Slip canonical path checks, `SpacePlanner` accuracy, unified `SafStore` + `SettingsRepository`, and clean async loading/cancellation across `FileItem`, `AppsViewModel`, and `DetailsDialog`.
- **OLED & Decluttered Liquid Glass UI**: proper `PureBlack` OLED mode with readable `onPrimary` contrast across themes, single root ambient background renderer, lighter `LiquidGlass`/`FrostedScrollEdge`/`MediaThumbnail` rendering, and single-text line-number gutter in `TextEditorScreen`.
- **Full Localization (PT-BR / EN / ES)**: added complete automatic Portuguese, English, and Spanish translations across all screens, dialogs, ViewModels, foreground notifications, and storage/ADB/network providers with `locales_config.xml`.

### Português (Brasil)
- **Auto-Update & Fallback Global em Inglês**: novo motor `AppUpdater` (API do GitHub Releases com fallback para pré-releases, comparação semântica/`versionCode`, parser trilíngue com suporte a cabeçalhos/tags/`<!-- lang -->`/`update.json`, download em `cacheDir/updates/` com progresso e instalação via `FileProvider`), `UpdateDialog` em Liquid Glass (alternador `PT · EN · ES`, barra de progresso e "Ignorar esta versão"), verificação automática a cada 24h e manual em Configurações/Sobre, além de `AppLanguage.resolve` garantindo Inglês (`en`) para idiomas não suportados.
- **Central de Biblioteca**: evolução do gerenciador de apps para uma central unificada com abas em vidro líquido para **Apps**, **Imagens**, **Vídeos** (`VideoThumbnail` com cache) e **Documentos** via `MediaStore`, com busca, ordenação por Data/Nome/Tamanho, alternância Lista/Grade, Modo Compacto, Nível de Detalhes, visualizador com swipe, editor de texto, compartilhar, Lixeira, propriedades SHA-256 e atalho para abrir a pasta do arquivo.
- **Rede Local (SMB / FTP / FTPS + Servidor FTP Embutido)**: novos backends `SmbFileBackend` (SMB2/SMB3 via SMBJ) e `FtpFileBackend` (FTP/FTPS passivo UTF-8 via Apache Commons Net), cópia/movimento cross-backend entre armazenamento local e servidores remotos, `LocalNetworkServerService` (servidor FTP embutido em Kotlin puro no Wi-Fi), `LanScanner` (`/24` em paralelo nas portas 445/21/2121) e tela `NetworkScreen` com teste de conexão.
- **Ajustes de Interface & Layout**: remoção do botão duplicado Lista/Grade na barra superior (mantido no menu `⋮`), **Modo Compacto** real na lista e na grade, seletor **Nível de Detalhes** (`Mínimo` / `Padrão` / `Completo`) em Configurações e no menu `⋮`, e ajuste dinâmico da altura de avisos Toast/banner acima do `FloatingMenu` e barras flutuantes.
- **ADB Universal & Endurecimento de Privilégios**: provedor embutido ADB Direto TCP/TLS (`AdbProtocolClient`, `AdbWirelessPairing` com TLS 1.3 + SPAKE2 + mDNS, `AdbConnectDialog`) compatível com Depuração Sem Fio, `adb tcpip 5555`, LADB, Brevent e Termux ADB além do Shizuku/Sui; escape seguro e resolução de symlinks em `RootShell` e `BackendRouter`.
- **Fila de Tarefas & Instalador Unificados**: consolidação da fila em segundo plano no `TaskQueueManager` + `FileOperationService` (incluindo backup em lote, desinstalação silenciosa e limpeza de cache via `XapkInstaller`); remoção de gerenciadores legados e preferências órfãs.
- **Correções de Arquivos, XAPK & Concorrência**: cancelamento seguro no `JvmArchiveEngine`, validação canônica anti-Zip Slip, `SafStore` unificado com `SettingsRepository`, e carregamento assíncrono seguro em `DetailsDialog`, `FileManagerViewModel` e `AppsViewModel`.
- **OLED & Interface Liquid Glass Enxuta**: modo `PureBlack` (OLED) real, contraste `onPrimary`, fundo ambiente único na raiz, otimização de `LiquidGlass`/`FrostedScrollEdge`/`MediaThumbnail` e gutter único de linhas no `TextEditorScreen`.
- **Tradução Completa (PT-BR / EN / ES)**: detecção automática e tradução integral para Português, Inglês e Espanhol em todas as telas, diálogos, ViewModels, notificações e provedores com `locales_config.xml`.

### Español
- **Auto-Update & Respaldo Global en Inglés**: nuevo motor `AppUpdater` (API de GitHub Releases con respaldo para prelanzamientos, comparación semántica/`versionCode`, analizador trilingüe compatible con encabezados/etiquetas/`<!-- lang -->`/`update.json`, descarga en `cacheDir/updates/` con progreso e instalación vía `FileProvider`), `UpdateDialog` en Liquid Glass (selector `PT · EN · ES`, barra de progreso e "Ignorar esta versión"), comprobación automática cada 24h y manual en Ajustes/Acerca de, junto con `AppLanguage.resolve` garantizando Inglés (`en`) para idiomas no soportados.
- **Central de Biblioteca**: evolución hacia una biblioteca unificada con pestañas Liquid Glass para **Apps**, **Imágenes**, **Videos** (`VideoThumbnail` en caché) y **Documentos** mediante `MediaStore`, con búsqueda, orden por Fecha/Nombre/Tamaño, cambio Lista/Cuadrícula, Modo Compacto, Nivel de Detalles, visor con deslizamiento, editor de texto, compartir, Papelera, propiedades SHA-256 y acceso a la carpeta del archivo.
- **Red Local (SMB / FTP / FTPS + Servidor FTP Integrado)**: nuevos backends `SmbFileBackend` (SMB2/SMB3 mediante SMBJ) y `FtpFileBackend` (FTP/FTPS pasivo UTF-8 mediante Apache Commons Net), copia/movimiento entre almacenamiento local y red, `LocalNetworkServerService` (servidor FTP ligero en Kotlin sobre Wi-Fi), `LanScanner` (`/24` paralelo en puertos 445/21/2121) y pantalla `NetworkScreen` con prueba de conexión.
- **Ajustes de Interfaz & Diseño**: eliminación del botón duplicado Lista/Cuadrícula en la barra superior (unificado en el menú `⋮`), **Modo Compacto** real en lista y cuadrícula, selector **Nivel de Detalles** (`Mínimo` / `Estándar` / `Completo`) en Ajustes y en el menú `⋮`, y margen dinámico inferior para evitar solapamientos con `FloatingMenu` y barras flotantes.
- **ADB Universal & Seguridad de Privilegios**: cliente integrado ADB Directo TCP/TLS (`AdbProtocolClient`, `AdbWirelessPairing` TLS 1.3 + SPAKE2 + mDNS, `AdbConnectDialog`) compatible con Depuración inalámbrica, `adb tcpip 5555`, LADB, Brevent y Termux ADB además de Shizuku/Sui; escape seguro en `RootShell` y `BackendRouter`.
- **Cola de Tareas e Instalador Unificados**: consolidación en `TaskQueueManager` + `FileOperationService` (incluyendo respaldo por lotes, desinstalación silenciosa y limpieza de caché con `XapkInstaller`); eliminación de gestores duplicados y ajustes huérfanos.
- **Correcciones en Comprimidos, XAPK & Concurrencia**: cancelación segura en `JvmArchiveEngine`, protección canónica anti-Zip Slip, `SafStore` unificado y carga asíncrona segura en `DetailsDialog`, `FileManagerViewModel` y `AppsViewModel`.
- **OLED e Interfaz Liquid Glass Optimizada**: modo `PureBlack` (OLED) real, contraste `onPrimary`, fondo ambiental único en la raíz, optimización de `LiquidGlass`/`FrostedScrollEdge`/`MediaThumbnail` y numeración eficiente en `TextEditorScreen`.
- **Traducción Completa (PT-BR / EN / ES)**: detección automática y traducción completa al Portugués, Inglés y Español en todas las pantallas, diálogos, ViewModels, notificaciones y proveedores con `locales_config.xml`.

---

## v0.2.0-beta — 2026-12-07

### English
- **Smart Trash (`.LiquidTrash`)**: JSON-indexed soft delete, collision-safe restore to original path, permanent deletion, and automatic expiration cleanup (1–365 days).
- **Multi-Tab & Global Clipboard**: `HorizontalPager` tabs preserving per-tab scroll state, internal + downloads startup tabs, cross-backend copy/move clipboard, and one-tap transfer to the other tab.
- **Background Task Queue (`FileOperationService`)**: foreground `dataSync` queue with persistent notification, speed readout, pause/resume/cancel, interactive conflict dialog (Replace/Skip/Keep Both/Merge + apply to all), recursive folder stats, and streaming SHA-256 checksums.
- **Advanced Archive Engine**: virtual in-tab archive browsing, `.tar.lz4` support, compression levels (Store–Ultra), AES-256 with filename encryption, space planner (safety margin + FAT32 4 GB warning), CRC pre-verification, resumable extraction journal, and HatchZip-style in-place ZIP/ZIP64 extraction.
- **Package Inspector, Installer & XAPK Packer**: `.apk`/`.xapk`/`.apks`/`.apkm` inspector (`BASE`/`ABI`/`DPI`/`LANG`/`OTHER` splits, ABI conflict detection, OBBs), unified `PackageInstaller.Session` installer, and **XAPK Packer** generating XAPK v2 containers.
- **App SAF Folders**: persistent `OpenDocumentTree` folder mounting for Termux/emulators with cross-backend copy/move support.
- **Built-in Media & Text/Code Viewers**: Coil 3 local image thumbnails in lists, full-screen pinch-to-zoom image viewer with pager and share, and evolved monospace text/code editor with direct Local/SAF/Root/Shizuku IO, >2 MB read-only protection (512 KB preview), word wrap, live search, font sizing, and UTF-8 status bar.
- **Fixes & Improvements**: continuous drag-to-select moved to list viewport (`LazyColumn`), `su --mount-master` + toybox stat fallback for Root, Pure Black (OLED) mode, and updated R8 release rules.

### Português (Brasil)
- **Lixeira Inteligente (`.LiquidTrash`)**: exclusão reversível com índice JSON, restauração ao caminho original sem colisões, exclusão permanente e limpeza automática por retenção (1–365 dias).
- **Multi-Abas & Clipboard Global**: abas no `HorizontalPager` com rolagem preservada por aba, abertura com Interno + Downloads, copiar/mover entre backends e transferência direta para a outra aba.
- **Fila de Tarefas (`FileOperationService`)**: serviço foreground `dataSync` com notificação, velocidade, pausar/retomar/cancelar, diálogo de conflito (Substituir/Pular/Manter ambos/Mesclar + aplicar a todos), estatísticas recursivas de pastas e SHA-256 em streaming.
- **Motor Avançado de Compactados**: navegação virtual dentro de compactados, suporte a `.tar.lz4`, níveis Store–Ultra, AES-256 com encriptação de nomes, planejador de espaço (margem + aviso FAT32 4 GB), verificação CRC, journal retomável e extração In-Place estilo HatchZip.
- **Inspetor de Pacotes, Instalador & Empacotador XAPK**: inspetor para `.apk`/`.xapk`/`.apks`/`.apkm` (splits `BASE`/`ABI`/`DPI`/`LANG`/`OTHER`, conflito de ABI, OBBs), instalador via `PackageInstaller.Session` e **XapkPacker** gerando contêineres XAPK v2.
- **Pastas SAF de Apps**: conexão persistente via `OpenDocumentTree` para Termux/emuladores com cópia/movimento cross-backend.
- **Visualizadores Embutidos**: miniaturas Coil 3 na lista, visualizador de imagens em tela cheia com pinch-to-zoom/pager/compartilhar e editor de texto/código com leitura/gravação via `BackendRouter`, proteção > 2 MB (somente leitura 512 KB), quebra de linha, busca, ajuste de fonte e barra UTF-8.
- **Correções & Melhorias**: seleção contínua por arraste na `LazyColumn`, `su --mount-master` + fallback toybox no Root, modo Preto Puro (OLED) e regras R8 atualizadas para release.

### Español
- **Papelera Inteligente (`.LiquidTrash`)**: borrado reversible con índice JSON, restauración sin colisiones, borrado permanente y limpieza automática por retención (1–365 días).
- **Multipestaña & Portapapeles Global**: pestañas en `HorizontalPager` con desplazamiento independiente, inicio con Interno + Descargas, copia/movimiento entre backends y transferencia directa a la otra pestaña.
- **Cola de Tareas (`FileOperationService`)**: servicio `dataSync` en primer plano con notificación, velocidad, pausa/reanudación/cancelación, diálogo de conflictos (Reemplazar/Omitir/Mantener ambos/Fusionar + aplicar a todos), estadísticas recursivas y SHA-256 en streaming.
- **Motor Avanzado de Comprimidos**: navegación virtual dentro de comprimidos, soporte `.tar.lz4`, niveles Store–Ultra, AES-256 con cifrado de nombres, planificador de espacio (margen + aviso FAT32 4 GB), verificación CRC, journal reanudable y extracción In-Place estilo HatchZip.
- **Inspector de Paquetes, Instalador & Empaquetador XAPK**: inspector para `.apk`/`.xapk`/`.apks`/`.apkm` (splits `BASE`/`ABI`/`DPI`/`LANG`/`OTHER`, conflicto ABI, OBBs), instalador mediante `PackageInstaller.Session` y **XapkPacker** para generar contenedores XAPK v2.
- **Carpetas SAF de Apps**: conexión persistente mediante `OpenDocumentTree` para Termux/emuladores con copia/movimiento entre backends.
- **Visores Integrados**: miniaturas Coil 3 en listas, visor de imágenes a pantalla completa con pinch-to-zoom/pager/compartir y editor de texto/código con lectura/escritura vía `BackendRouter`, protección > 2 MB (solo lectura 512 KB), ajuste de línea, búsqueda, tamaño de fuente y barra UTF-8.
- **Correcciones y Mejoras**: selección continua por arrastre en `LazyColumn`, `su --mount-master` + respaldo toybox en Root, modo Negro Puro (OLED) y reglas R8 actualizadas.

---

## v0.1-beta — 2026-12-06

### Português (Brasil)

Primeira beta pública do LiquidFiles — o gerenciador de arquivos em "vidro líquido" para Android.

- **Temas visuais**: Liquid Glass (glassmorphism com orbes animados e blur), Sólido Material You (cores dinâmicas) e Synthwave (neon magenta/ciano), com paleta de 7 cores de destaque.
- **Backends de acesso**: armazenamento local, Root, Shizuku/ADB e SAF, com selo de privilégio ativo e abas independentes.
- **Compactação/extração multi-formato**: ZIP (AES-256 opcional), 7z, TAR, TAR.GZ, TAR.BZ2, TAR.XZ — listar, extrair, testar CRC e compactar (níveis de compressão + senha).
- **Extração In-Place estilo HatchZip** (ZIP/ZIP64): fsync + truncate em tempo real, checagem de espaço e confirmação.
- **Instalador de pacotes**: APK, APKS, XAPK, APKM (splits + OBB) com instalação silenciosa via Root/Shizuku e fallback nativo.
- **Gerenciador de apps**: filtros/busca, seleção múltipla, backup `.apk`/`.apks`, desinstalar, limpar cache e info.
- **Painel Duplo** e múltiplas abas; fila de tarefas em segundo plano com notificação e painel de progresso (MB/s, cancelar).
- **Editor embutido** (TXT/XML/Markdown/JSON/código): preview Markdown, busca, nº de linhas, quebra e aviso >5 MB; criação de arquivos novos com pré-visualização.
- **UI/UX**: barra superior expansível, troca de abas animada, esmaecimento fosco de rolagem, modo horizontal adaptativo e sliders de blur/transparência do vidro.
- **Build Release otimizado**: R8 minify + shrink de recursos (APK ~4,4 MB), assinado com keystore local fora do git.

### English

First public beta of LiquidFiles — the "liquid glass" file manager for Android.

- **Visual themes**: Liquid Glass (glassmorphism with animated orbs and blur), Solid Material You (dynamic colors) and Synthwave (neon magenta/cyan), with a 7-color accent palette.
- **Access backends**: local storage, Root, Shizuku/ADB and SAF, with an active-privilege badge and independent tabs.
- **Multi-format compression/extraction**: ZIP (optional AES-256), 7z, TAR, TAR.GZ, TAR.BZ2, TAR.XZ — list, extract, CRC test and compress (levels + password).
- **HatchZip-style In-Place extraction** (ZIP/ZIP64): real-time fsync + truncate, free-space check and confirmation.
- **Package installer**: APK, APKS, XAPK, APKM (splits + OBB) with silent install via Root/Shizuku and native fallback.
- **App manager**: filters/search, multi-select, `.apk`/`.apks` backup, uninstall, clear cache and app info.
- **Dual Panel** and multiple tabs; background task queue with notification and progress pill (MB/s, cancel).
- **Built-in editor** (TXT/XML/Markdown/JSON/code): Markdown preview, search, line numbers, word wrap and >5 MB warning; new-file creation with preview.
- **UI/UX**: expanding top bar, animated tab switching, frosted scroll-edge fade, adaptive landscape mode and glass blur/transparency sliders.
- **Optimized Release build**: R8 minify + resource shrinking (~4.4 MB APK), signed with a local keystore kept out of git.

### Español

Primera beta pública de LiquidFiles — el gestor de archivos de "vidrio líquido" para Android.

- **Temas visuales**: Liquid Glass (glassmorphism con orbes animados y blur), Sólido Material You (colores dinámicos) y Synthwave (neón magenta/cian), con paleta de 7 colores de acento.
- **Backends de acceso**: almacenamiento local, Root, Shizuku/ADB y SAF, con sello de privilegio activo y pestañas independientes.
- **Compresión/extracción multi-formato**: ZIP (AES-256 opcional), 7z, TAR, TAR.GZ, TAR.BZ2, TAR.XZ — listar, extraer, probar CRC y comprimir (niveles + contraseña).
- **Extracción In-Place estilo HatchZip** (ZIP/ZIP64): fsync + truncate en tiempo real, comprobación de espacio y confirmación.
- **Instalador de paquetes**: APK, APKS, XAPK, APKM (splits + OBB) con instalación silenciosa vía Root/Shizuku y respaldo nativo.
- **Gestor de apps**: filtros/búsqueda, selección múltiple, respaldo `.apk`/`.apks`, desinstalar, limpiar caché e info.
- **Panel Doble** y múltiples pestañas; cola de tareas en segundo plano con notificación y píldora de progreso (MB/s, cancelar).
- **Editor integrado** (TXT/XML/Markdown/JSON/código): vista previa Markdown, búsqueda, nº de líneas, ajuste y aviso >5 MB; creación de archivos nuevos con previsualización.
- **UI/UX**: barra superior expandible, cambio de pestañas animado, desvanecido escarchado de desplazamiento, modo horizontal adaptativo y sliders de blur/transparencia del vidrio.
- **Build Release optimizado**: R8 minify + reducción de recursos (APK ~4,4 MB), firmado con una keystore local fuera de git.
