# PROGRESS.md — LiquidFiles

## 2026-12-10 — Correções, Performance de E/S e Automação (Fases 1–6, validado no Odin 2 Mini)

- **Fase 1 (UI)**: card do cartão SD sincronizado, seleção fantasma após excluir/mover, menus/diálogos em paisagem, criar/renomear seguros, "Nova Pasta" na barra de colar.
- **Fase 2 (APK/Root)**: Clonar/Assinar (v1+v2, keystore embutida, JKS/PKCS#12), XAPK/.apks empacotar+instalar, corrida na listagem Root corrigida.
- **Fase 3 (Arquivos compactados)**: RAR/RAR5 e .tar.zst via libarchive 1.1.6; .gz/.bz2/.xz avulsos; 7z/ZIP com senha (erro de senha → nova tentativa); RAR criptografado com aviso claro; TAR.XZ com preset limitado pela heap.
- **Fase 4 (E/S)**: mover no mesmo volume via rename atômico, `transferTo` em blocos de 8 MB, SAF com cursor único + cache de URIs, progresso com throttle (80 ms / 1%), MB/s e cancelamento que limpa parciais.
- **Fase 5 (Automação / Regras)**: menu ⋮ → regras em DataStore (filtros por pasta/extensão/nome/idade; Mover/Copiar/Renomear `{date}_{name}`/Lixeira; conflito Pular/Auto-renomear/Sobrescrever), Simular (dry-run), Executar agora/todas, gatilhos ao abrir o app (debounce 15 min) e periódico 6/12/24 h (WorkManager 2.10.5), MediaScanner e presets Telegram/WhatsApp → Galeria e Limpar APKs.
- **Fase 6 (Qualidade)**: testes do motor de automação, codec, seleção, FileNames, E/S e arquivos (38 testes, 0 falhas); `AxmlEditorTest` usa o APK release ou é pulado; 3 erros de lint antigos corrigidos (`lintDebug` com 0 erros); `assembleRelease` instalado no Odin 2 Mini.
- **Odin (validação real)**: extração RAR4/RAR5/sólido/zst/7z/ZIP-AES com MD5 conferido; 1,46 GB copiado em ~2 s; mover interno→SD com cancelamento; regras executadas pelos 3 gatilhos (manual, abertura, periódico); modo Root sem regressão.

## 2026-12-08 — Ferramentas APK (Clonar, Assinar, Injetar DocumentsProvider), Adicionar Armazenamento & Correções UX

- **Suíte de Ferramentas APK (`data/apk/`)**: `AxmlEditor` (parser/patcher/serializador de `AndroidManifest.xml` binário), `ApkSignerEngine` (`apksig` v1/v2/v3 com keystore PKCS#12 RSA-2048 automática ou personalizada) e `ApkPatcher` (zipalign 4B/16KB + `Clonar APK`, `Assinar APK` e `Injetar DocumentsProvider` com DEX `InjectedDocumentsProvider` compilado em `assets/docprovider/liquid_doc_provider.dex`), integrados em `ApkToolsDialog`, `FileActionsSheet` e `AppsScreen`.
- **Adicionar Armazenamento Unificado**: novo `AddStorageDialog` acessível em `StorageModeSheet` reunindo **DocumentsProvider / SAF**, **Nuvem**, **Rede Local (SMB/FTP)** e **Atalho de Pasta**.
- **Correções de UX**: transparência da taskbar (`0%`–`100%`) corrigida no tema **Sólido** (`LiquidGlass.kt`/`SettingsScreen`), botão Voltar passa a subir diretórios durante Mover/Copiar (`FilesScreen`), e novo `CustomizeShortcutsDialog` + ação **Fixar nos atalhos** para adicionar/remover atalhos de pastas e armazenamentos (`CustomShortcut` em `SettingsRepository`).
- **Validação real no HONOR**: build Release R8 aprovado, `apksigner verify` + `aapt2 dump xmltree` + instalação paralela do clone `com.dfdx047.liquidfiles.clonetest` com `InjectedDocumentsProvider` validados ao vivo no HONOR Magic 7 Pro.

## 2026-12-08 — Nuvem Modular (Drive / OneDrive / Dropbox / WebDAV / S3), Sheet Enxuta & Inspeção Instantânea

- **Armazenamento em Nuvem (`data/cloud/`)**: arquitetura modular com `CloudProviderClient` + `CloudFileBackend` (`BackendMode.CLOUD`), suporte a **Google Drive** (REST v3 + lixeira), **OneDrive** (Microsoft Graph + upload session), **Dropbox** (API v2 + sessions), **WebDAV** (`PROPFIND`/`MKCOL`/`MOVE`/`PUT` streaming com presets Nextcloud, Koofr, pCloud, Custom) e **S3 Compatível** (AWS Signature v4 leve + Multipart Upload para R2/B2/MinIO/Wasabi/S3).
- **OAuth 2.0 PKCE & Criptografia**: `CloudOAuthManager` (Chrome Custom Tabs + deep link `com.dfdx047.liquidfiles://oauth2callback` + refresh automático), Client IDs centralizados em `local.properties` (`BuildConfig`) e armazenamento AES-256-GCM no Android Keystore via `CloudAccountStore`.
- **UI de Nuvem & Upload**: `AddCloudDialog` (OAuth 1-tap + Testar Conexão WebDAV/S3), seção **Nuvem** em `StorageModeSheet`, ação **Enviar para a Nuvem** em `FileActionsSheet` e seleção múltipla com `SendToCloudDialog` (navegação de pastas + **Nova pasta**).
- **Sheet Enxuta & Fechamento Imediato**: `StorageModeSheet` com `skipPartiallyExpanded = true`, botão fechar no cabeçalho, remoção de itens duplicados do dock, **Acesso Avançado** compacto e **Privilégios** recolhidos por padrão.
- **Inspeção de Pacotes sem Flash**: `inspectPackage` agora aplica debounce de `250ms` antes de exibir `BusyOverlay`, abrindo `PackageInspectorSheet` diretamente sem piscar sobre a lista.

## 2026-12-07 — RELEASE v0.3.0-beta (Atualização): Auto-Update Trilíngue, Biblioteca, Rede Local SMB/FTP e UI Refinada

- **Auto-Update & Fallback Inglês**: `AppUpdater` (GitHub Releases + parser trilíngue + `update.json` + download em `cacheDir/updates/` + `FileProvider`), `UpdateDialog` Liquid Glass (`PT · EN · ES`), verificação silenciosa a cada 24h, checagem manual em Configurações/Sobre e `AppLanguage.resolve` com fallback para Inglês (`en`).

- **Onda 1 (UI e Preferências)**: remoção do botão duplicado Lista/Grade na TopBar (mantido no menu `⋮`), **Modo Compacto** real na lista e na grade, **Nível de Detalhes** (`Mínimo`, `Padrão`, `Completo`) em Configurações e no menu `⋮`, e ajuste dinâmico de altura de Toast/banners acima do `FloatingMenu` e barras flutuantes.
- **Onda 2 (Central de Biblioteca)**: `AppsScreen`/`AppsViewModel` e `LibraryRepository` unificando **Apps**, **Imagens**, **Vídeos** (`VideoThumbnail` em cache) e **Documentos** via MediaStore com busca, ordenação, alternância Lista/Grade, compartilhamento, Lixeira, SHA-256 e atalho para abrir a pasta no navegador.
- **Onda 3 (Camada de Rede Local)**: `BackendMode.SMB` (`SmbFileBackend` via SMBJ) e `BackendMode.FTP` (`FtpFileBackend` FTP/FTPS via Apache Commons Net), `NetworkStore`, `LanScanner` e `LocalNetworkServerService` (servidor FTP embutido em Kotlin puro sobre `ServerSocket`).
- **Onda 4 (UI de Rede Local & Integração)**: `NetworkScreen` em Liquid Glass (servidor FTP Wi-Fi com cópia rápida e opções, conexões salvas com diálogo e **Testar Conexão**, e scanner LAN), integrado em `StorageModeSheet`, `FilesScreen` (selos/breadcrumbs) e `MainActivity`.
- **Tradução PT-BR / EN / ES**: todas as telas, diálogos, notificações e enums recém-adicionados traduzidos integralmente.

## 2026-12-07 — RELEASE v0.3.0-beta: Auditoria completa (Ondas 1–5), ADB Universal e i18n PT-BR/EN/ES

- **Ondas 1–5 (Auditoria)**: endurecimento de `RootShell`/`BackendRouter` (escape e symlinks), provedor embutido ADB Direto TCP/TLS (`AdbProtocolClient`, `AdbWirelessPairing` TLS 1.3 + SPAKE2 + mDNS, `AdbConnectDialog`), fila e instalador unificados no `TaskQueueManager`/`FileOperationService`/`XapkInstaller`, cancelamento seguro no `JvmArchiveEngine`, `SafStore` unificado no `SettingsRepository`, `PureBlack` OLED + `LiquidGlass`/`TextEditorScreen` otimizados e remoção de classes/preferências legadas.
- **Tradução Completa (PT-BR / EN / ES)**: detecção automática via `LocalConfiguration.locales` + `locales_config.xml` (`L10n.kt`, `values-pt`, `values-es`) cobrindo todas as telas, diálogos, ViewModels, notificações e provedores.
- **Build & Entrega**: `versionCode 4` / `versionName 0.3.0-beta` (`:app:assembleRelease` R8 → **BUILD SUCCESSFUL**), APK assinado salvo em `APK/versao-jogavel/LiquidFiles-v0.3.0-beta-release.apk`, instalado via USB no HONOR Magic 7 Pro e publicado no GitHub Release `v0.3.0-beta`.

## 2026-12-07 — RELEASE v0.2.0-beta: Docs minimalistas + créditos + APK assinado no GitHub

- `app/build.gradle.kts`: `versionCode 3` / `versionName 0.2.0-beta`; `proguard-rules.pro` atualizado com keeps para `kotlinx.serialization`, `lz4-java` e `coil3`.
- Docs reescritas em padrão sério e minimalista sem emojis (`README.md`, `README.pt-BR.md`, `README.es.md`, `CHANGELOG.md`) com seções completas, referências (HatchZip, Solid Explorer, ZArchiver) e créditos de bibliotecas, mantendo as 4 capturas em `docs/screenshots/`.
- Build Release JDK 17 (`assembleRelease --no-daemon`) → **BUILD SUCCESSFUL**; APK assinado salvo em `APK/versao-jogavel/LiquidFiles-v0.2.0-beta-release.apk`, enviado ao GitHub (`master` + Release `v0.2.0-beta`).

## 2026-12-07 — ETAPA 6 CONCLUÍDA: Miniaturas Coil 3, Visualizador de Imagens e Editor de Texto/Código

- **6A — Miniaturas e Visualizador de Imagens**: `MediaThumbnail.kt` (`AsyncImage` Coil 3 128 px com `crossfade` e fallback para ícone de imagem); `ImageViewerScreen.kt` (overlay preto puro, `HorizontalPager`, pinch-to-zoom 1x–5x com pan sem conflitar com o pager, duplo toque 1x/2.5x, toque simples para ocultar/exibir barras `liquidGlass` superior/inferior e compartilhamento via `FileOpener.shareIntentFor`).
- **6B — Editor de Texto/Código**: `TextEditorScreen.kt` evoluído com leitura/gravação direta em `Dispatchers.IO` via `BackendRouter` (Local/SAF/Root/Shizuku), proteção de arquivos > 2 MB (somente leitura com os primeiros 512 KB), indicador `•` de modificação, `BackHandler` com confirmação, Word Wrap, busca com contagem de ocorrências, fonte monoespaçada `-`/`+`, numeração de linhas, barra de status (`linhas · caracteres · UTF-8`) e feedback `"Salvo"` + `onSaved`.
- **6C — Wiring**: `FilesScreen.kt` usa `MediaThumbnail` na lista e abre `ImageViewerScreen`/`TextEditorScreen` ao tocar em imagens ou arquivos de texto/código (`.yaml`/`.yml`/`.toml`/`.csv` adicionados em `FileItem.kt`); `MainActivity.kt` gerencia `imageViewerState` e `textEditorEntry` com `BackHandler` prioritário e `viewModel.reloadAllTabs()`.
- Build JDK 17 (`--no-daemon`) `:app:assembleDebug` → **BUILD SUCCESSFUL** (`APK/debug/LiquidFiles-stage6-debug.apk`).

## 2026-12-07 — ETAPA 5 CONCLUÍDA: Inspetor/Instalador XAPK+APKS+APKM, XapkPacker e Pastas SAF de Apps

- **5A — Pacotes**: `PackageModels.kt`, `PackageInspector.kt` (metadados APK + `manifest.json`/`info.json` + classificação de splits BASE/ABI/DPI/LANG/OTHER + conflito de ABI + OBBs), `XapkInstaller.kt` (`PackageInstaller.Session` + `PackageInstallReceiver` + OBB best-effort), `XapkPacker.kt` (`manifest.json` v2 + `icon.png` + APKs/OBBs) e `PackageInspectorSheet.kt` (Liquid Glass).
- **5B — Pastas SAF de Apps**: `SavedSafFolder` + `addSafFolder`/`removeSafFolder` em `SettingsRepository.kt`; seção "PASTAS DE APPS (SAF)" em `StorageModeSheet.kt`; `OpenDocumentTree` persistente em `MainActivity.kt` e `openSafFolder` em `FileManagerViewModel.kt`, com suporte cross-backend (cópia/movimento entre SAF e Local) em `BackendRouter`, `SafFileBackend`, `TaskQueueManager` e `FileOperationService`.
- **Wiring UI**: toque em `.apk`/`.xapk`/`.apks`/`.apkm` abre `PackageInspectorSheet` (mantendo "Extrair" em `⋮` via `JvmArchiveEngine`); ação **"Empacotar como XAPK"** em `FileActionsSheet` e na barra de seleção múltipla de `FilesScreen` para `.apk`/`.obb`.
- Build JDK 17 (`--no-daemon`) `:app:assembleDebug` → **BUILD SUCCESSFUL** (`APK/debug/LiquidFiles-stage5-debug.apk`). Etapa 6: ainda não iniciada.

## 2026-12-07 — ETAPA 4 CONCLUÍDA: Motor de compactação/extração avançado + navegação interna em arquivos

- **4A/4B — Motor**: contratos em `ArchiveModels.kt` (`ArchiveFormat` com 9 formatos, `CompressionLevel` STORE…ULTRA, `ArchiveEntryInfo`, `Compress/ExtractOptions`, `ArchiveProgress`, `SpacePlan`); `JvmArchiveEngine` (zip4j p/ ZIP+AES-256 e Split-ZIP; commons-compress/xz p/ 7z/TAR/GZ/BZ2/XZ; lz4-java p/ `.tar.lz4`); `ArchiveJournal` (retomada de extração) e `SpacePlanner` (espaço livre × necessário, Normal vs In-Place, risco FAT32).
- **4C — Fila/serviço**: `TaskQueueManager` com `TaskType.COMPRESS/EXTRACT` + `compressOptions/extractOptions`; `FileOperationService` delega ao `JvmArchiveEngine` com progresso; `viewModel.enqueueCompress/enqueueExtract`.
- **4C — UI**: `CompressDialog` (formato/nível/senha AES/nomes/1-arquivo-por-item/apagar origem) e `ExtractDialog` (plano de espaço, In-Place, Verify First, senha, banner de journal Resume/Limpar) reescritos para as novas assinaturas; `FileActionsSheet` ganhou `FileAction.EXTRACT` ("Extrair", visível só p/ formatos reconhecidos).
- **4D — Wiring**: os 2 `CompressDialog` (seleção múltipla + item único) na nova assinatura → `enqueueCompress`; toque em compactado → `openArchive` (navegação interna na aba ativa, substitui o menu rápido da Fase 2); `ExtractDialog` → `enqueueExtract`.
- **Limpeza**: removido o estado/dialogs mortos da Fase 2 (`ArchiveBrowserUi`/`InPlaceUi`/`TestResultUi`, `ArchiveActionsSheet`, `ExtractTargetDialog`, `InPlaceConfirmDialog`, `TestResultDialog`, `ArchiveBrowserSheet`) e apagado `ArchiveFormat.kt` (colidia com `ArchiveModels.kt`).
- Build JDK 17 (`--no-daemon`) `:app:assembleDebug` → **BUILD SUCCESSFUL** (APK debug ~72 MB). Etapa 5 (miniaturas/rotas tipadas): ainda não iniciada.

## 2026-12-06 — ETAPA 3 CONCLUÍDA: Fila de Tarefas + Foreground Service + Conflitos + SHA-256

- **3A — Núcleo**: `TaskQueueManager` (fila reativa: `TaskType` COPY/MOVE/DELETE/EXTRACT/COMPRESS, `TaskStatus` com pausa/conflito, `ConflictInfo`/`FileTask`, gates via `CompletableDeferred` + decisão "aplicar a todos"); `FileOperationService` (foreground `dataSync`, canal `liquidfiles_tasks`, notificação persistente com progresso/velocidade/arquivo atual + ação "Cancelar"; worker em `Dispatchers.IO` com velocidade B/s, pausa/retomada, cancelamento limpo — remove parcial inacabado — e conflitos REPLACE/SKIP/KEEP_BOTH/MERGE recursivo; `stopSelf` automático quando a fila esvazia).
- **3B — UI**: `TasksScreen` (overlay Liquid Glass: "Em andamento/Na fila" + "Histórico", cards com barra de progresso/percentual/velocidade/status, Pausar/Retomar/Cancelar e "Limpar concluídas"); `ConflictDialog` (comparação Origem × Destino com nome/tamanho/data, 4 decisões — Mesclar só para pastas — e checkbox "Aplicar a todos os próximos conflitos desta tarefa"); `DetailsDialog` evoluído: pasta → tamanho total + contagem de arquivos/subpastas recursiva em IO com loading; arquivo → seção SHA-256 (blocos de 64 KB em IO com progresso) + "Copiar hash" para o clipboard.
- **Wiring final**: `pasteHere`/`transferEntriesToOtherTab` agora enfileiram no `TaskQueueManager` + `FileOperationService.start` (POST_NOTIFICATIONS reaproveitado no `MainActivity`); `observeTaskQueue()` chama `reloadAllTabs()` automaticamente quando uma tarefa termina; pílula clicável de tarefas na top bar do `FilesScreen` (`onOpenTasks`); overlay `TasksScreen` + `ConflictDialog` global (coletando `activeConflict`) no `LiquidRoot`; `TaskStatus` legado da Fase 2 renomeado para `LegacyTaskStatus` (colisão de pacote com o novo).
- Build JDK 17 (`--no-daemon`) `:app:assembleDebug` → **BUILD SUCCESSFUL** (corrigido import de `ConflictResolution` no serviço).
- Etapa 4 (miniaturas/rotas tipadas): ainda não iniciada.

## 2026-12-06 — ETAPAS 1+2 CONCLUÍDAS: Lixeira Inteligente + Navegador multi-abas (wiring final)

- **Etapa 1 — Lixeira**: `TrashManager` (pasta oculta `.LiquidTrash` + índice JSON serializado): mover para a lixeira, restaurar ao caminho original (sufixo " (1)" anti-colisão via backend de origem), excluir permanente, esvaziar e limpeza automática na inicialização por `trashRetentionDays` (1–365, padrão 30); `deleteEntries` usa a lixeira com fallback de exclusão permanente.
- **Etapa 1 — Configurações/base**: `pureBlack` (OLED), `keepFreeMb` (margem para extrair/compactar), contagem de itens e datas em pastas/arquivos, retenção da lixeira; plugin kotlinx-serialization + deps (DataStore, Coil 3) e `FileBackend.createFile`/contagem/birth-time nos 4 backends.
- **Etapa 2 — Navegador**: abas laterais com `BrowserTabState` (scroll e erro preservados por aba), clipboard GLOBAL entre abas (copiar/mover cross-backend), abertura SEMPRE com 2 abas (Interno + Downloads); `FilesScreen` reescrito sobre esse estado.
- **Etapa 2 — Wiring**: linha "Lixeira" no `StorageModeSheet` → `onOpenTrash` (via `FilesScreen`) → `MainActivity` (`showTrash`, overlay em tela cheia com fade/slide/escala + pilha de voltar); `TrashScreen` Liquid Glass: pílula com "Esvaziar" (desabilitada se vazia), cabeçalho com retenção + total de itens/tamanho, estado vazio, restaurar (via `BackendRouter.backendFor`) / excluir permanente por item e `GlassDialog` de confirmação; `viewModel.reloadAllTabs()` após restaurar; switch "Abrir com 2 abas" virou informativo (desabilitado).
- Build JDK 17 (`--no-daemon`) `:app:assembleDebug` → **BUILD SUCCESSFUL** (corrigidos `readIndex`/`writeIndex` suspend no `TrashManager` e `tab?.isLoading` no `FilesScreen`).
- Etapa 3 (miniaturas/rotas tipadas): ainda não iniciada.

## 2026-12-06 — FIX seleção por arraste (v0.1.1.2) validada em aparelho
- Causa raiz: drag-after-long-press por linha recebia coordenadas locais inconsistentes e pointerInput duplicado; loop morria ~5–28 ms após `onDragStart` (zero `onDrag`).
- Correção em `FilesScreen.kt`: seleção por arraste movida para a `LazyColumn` (espaço do viewport da lista), eventos consumidos no loop, `userScrollEnabled=false` durante o arraste; highlight com modifiers sempre presentes na cadeia (evita recriação do nó de ponteiro).
- Validado: gesto 20 s → "4 selecionado(s)" com faixa consecutiva destacada; regressões OK (long-press 1 item, rolagem, toque abre pasta); logs de diagnóstico removidos.
- Relatório completo em `build/test/relatorio-testes-v0.1.1-beta.md`.

## 2026-12-06 — Validação em aparelho da v0.1.1-beta (HONOR PTP-N49, Android 17)
- APK release reinstalado (hash conferido); sessão de testes sem `FATAL` no logcat.
- Editor 6/6: novo arquivo abre direto em edição com teclado; top bar abaixo da status bar; texto acima do teclado; save/persistência; existente abre em leitura; "Editar" foca+sobe teclado; diálogo "Descartar alterações?" ok.
- FloatingMenu: oculto com seleção (FAB ausente), volta ao limpar via back; "Voltar" da top bar desabilitado na raiz = correto.
- **Seleção por arraste: FAIL em aparelho** — long-press seleciona 1 item; arraste lento (20 s e 60 s) cruzando linhas não estende a faixa; gesto consumido pela linha (lista não rola); swipe rápido rola normal (injeção ok). Falta instrumentar `onDrag*` + teste com dedo real.
- Root: não testável (sem `su` no aparelho); código dos 3 níveis + `su --mount-master` conferido por revisão.
- Nota de ferramenta: `uiautomator dump` capturou janela do Parallel Space (YouTube) uma vez; screenshots = verdade.
- `teste_v011.txt` removido do celular; relatório completo em `build/test/relatorio-testes-v0.1.1-beta.md`.

## 2026-12-06 — v0.1.1-BETA: 4 correções de teste real + seleção por arraste + auditoria Root

- **Editor**: raiz com `statusBarsPadding/displayCutoutPadding/navigationBarsPadding/imePadding` (nada atrás da câmera/notch; teclado não cobre o texto); arquivo recém-criado abre direto em Modo Edição; botão "Editar" foca o campo e sobe o teclado via `LaunchedEffect(isEditing)` + `keyboard.show()`; `defaultMinSize(300.dp)` no `BasicTextField`.
- **FloatingMenu**: oculto com AnimatedVisibility nos 3 estilos de `FabStyle` quando há seleção (`selectionActive`), sem sobrepor a barra de ferramentas; volta suave ao limpar.
- **Drag-to-select**: `detectDragGesturesAfterLongPress` por linha, mapeamento Y→índice via `visibleItemsInfo`, faixa `lastIndex..currentIndex`, auto-rolagem a 96dp das bordas (`ScrollScope.scrollBy`); ligado nos 5 `FileList` (incluindo painel duplo).
- **Root**: shell persistente tenta `su --mount-master` (fallback `su`); 3º fallback de listagem `for`+`stat -c` para toybox sem `-printf` (aspas POSIX p/ espaços/acentos, symlinks via `%F`).
- `versionName 0.1.1-beta`/`versionCode 2`; `assembleDebug`+`assembleRelease` → BUILD SUCCESSFUL; APK assinado 4,4 MB em `release/LiquidFiles-v0.1.1-beta-release.apk`.
- Release no GitHub **ainda não criada** — aguardando teste real do APK no celular.

## 2026-12-06 — LANÇAMENTO v0.1-beta: APK Release + screenshots + docs trilíngue + GitHub

- `app/build.gradle.kts`: versionName `0.1-beta`/versionCode 1, `isMinifyEnabled`+`isShrinkResources` no release, `signingConfigs.release` lendo `keystore.properties`.
- `proguard-rules.pro`: keeps p/ Shizuku+AIDL, zip4j, commons-compress, xz, coroutines (+Parcelable/enum/SourceFile).
- Keystore `~/.android/liquidfiles-release.jks` fora do git; `.gitignore`: `keystore.properties`, `*.jks`, `release/`.
- `assembleRelease` (JDK 17, `--no-daemon`) → BUILD SUCCESSFUL; APK assinado **4,4 MB** (debug ~99 MB).
- Celular real via ADB: uninstall da build debug (assinatura), install do release, `appops MANAGE_EXTERNAL_STORAGE`; screenshots `01-liquid-glass`, `02-settings`, `03-synthwave`, `04-editor` em `docs/screenshots/`.
- Docs: `README.md` (EN) + `README.pt-BR.md` + `README.es.md` (badges for-the-badge, cards sociais, galeria, recursos, build JDK 17), `CHANGELOG.md` v0.1-beta em 3 idiomas, `LICENSE` MIT.
- Repo público `dfdx047/LiquidFiles` no GitHub + Release `v0.1-beta` (--prerelease) com APK anexado.

## 2026-12-06 — v0.1-BETA: Novo Arquivo + editor embutido + compactação acessível

- **Novo Arquivo**: diálogo no tema ativo com chips de extensão (.txt/.md/.xml/
  .json/.sh/.ini), extensão livre, pré-visualização e checkbox "Abrir no editor
  após criar"; cria o arquivo real em Local/Root/Shizuku/SAF (novo
  `FileBackend.createFile`, com override no SAF via DocumentFile); botão no
  FloatingMenu nos 3 estilos de FAB.
- **Editor embutido** (`TextEditorScreen.kt`): abre ao tocar em .txt/.md/.xml/
  .json/.ini/.cfg/.conf/.prop/.sh/.log/.kt/.java/.py/.html/.css/.js ou via
  "Abrir como texto"; leitura/edição em qualquer backend (openInput/Output),
  aviso >5 MB (teto de 10 MB), `*` de modificado + confirmação ao sair, modo
  leitura → botão "Editar", preview Markdown em Compose (títulos, negrito,
  itálico, listas, citações, código), monoespaçada, nº de linhas, quebra e
  busca com navegação; BackHandler fecha e volta aos arquivos; barra compacta
  no horizontal.
- **Compactação**: menu de contexto `⋮` em toda linha (Abrir, Abrir como texto,
  Compactar, Renomear, Detalhes, Excluir, Instalar) e chip TAR.BZ2 no diálogo
  (FlowRow) — ZIP (AES-256 opcional)/7z/tar/tar.gz/tar.bz2/tar.xz no arquivo
  único e na seleção múltipla.
- Build JDK 17 (`--no-daemon`) → BUILD SUCCESSFUL; APK debug ~99 MB.

## 2026-12-06 — RODADA DE CORREÇÕES: animações suaves + fixes de UX

- Fim do "pulo seco": barra superior com `expandVertically`/`shrinkVertically`
  (spring StiffnessMediumLow) + fade e `animateContentSize` no container pai
  (Arquivos, Configurações e Sobre).
- Troca de aba fluida via `AnimatedContent(activeTabId)` (fade+slide+scale 0.98);
  Sobre/Configurações/Apps/diálogos (`GlassDialog`) com fade+slide+scale leve.
- Removida a cápsula ⚡ da barra superior (cortava o título): top bar limpa com
  voltar, breadcrumb, selo de privilégio e Busca/Configurações discretas; card
  "Atalhos rápidos" e `TopBarShortcut` excluídos das Configurações.
- Abertura direta corrigida: `ensureStartupLoaded()` cria/recarrega a aba inicial
  (Interno/Downloads/Última pasta) sem toque; tocar em pasta agora grava a última
  pasta e `rememberOpenedPath` persiste com `commit()` síncrono.
- `BackHandler` respeita a pilha (Sobre→Configurações→Arquivos; Apps limpa
  seleção/fecha) — nunca sai do app dentro de sub-telas.
- Material You oculto (AnimatedVisibility) quando o tema é Synthwave.
- Novas prefs `liquidBlurIntensity` (0–1) e `liquidTransparency` (0.15–0.95) com
  sliders em Configurações; conectadas ao blur dos orbes e à transparência dos
  cards em `LiquidGlass.kt`/`LiquidAmbientBackground.kt`.
- Painel Duplo real: lado a lado (horizontal/tablet) e topo/base (retrato), com
  borda do painel ativo, toque para ativar e carga imediata ao ligar o switch.
- Build JDK 17 (`--no-daemon`) → BUILD SUCCESSFUL; APK debug ~99 MB.

## 2026-12-06 — FASE 4: UI/UX + Modo Horizontal + Personalização + Sobre dedicado

- `FrostedScrollEdge`: alcance ampliado (topo 40dp / base 88dp) + `frostedItemEdge` anima
  alpha/scale (0.95→1) dos itens nas zonas de esmaecimento (via `layoutInfo`); máscara
  `DstIn` única de 100% da altura mantida.
- `AdaptiveUi`: `isCompactHeight`/`isWideLayout` + `AutoHideTracker` (nestedScroll) — top
  bar esconde ao rolar para baixo e volta ao subir (Arquivos/Configurações); paddings
  compactos em modo horizontal.
- Material You + paleta de 7 cores também no **Liquid Glass**: cor tingindo orbes,
  brilhos especulares, botões, ícones e seleções.
- Barra superior dinâmica: cápsula ⚡ expansível com atalhos configuráveis (Busca,
  Ordenar, Ocultos, Nova Pasta, Configurações) + modo compacto.
- `FloatingMenu` (FAB): Cápsula Flutuante, Barra Acoplada na Base ou Botão Circular
  Expansível, com opção "Esconder ao rolar".
- Opacidade da barra inferior/painéis: slider 35%–100% (padrão 85%) via `LocalGlassOpacity`
  (seleção, pílulas e `TaskPanel`).
- Modo Duas Abas (Interno + Downloads ao iniciar) e Painel Duplo lado a lado em
  horizontal/tablet.
- "Sobre" virou card clicável (`>`) → sub-tela `AboutScreen` (voltar, ícone, versão
  `BuildConfig`, DFD/dfdx047, GitHub/YouTube/Discord/Ko-fi).
- Build JDK 17 (`--no-daemon`) → BUILD SUCCESSFUL; APK debug ~99 MB.

## 2026-12-06 — FASE 3: Temas + Configurações + Sobre + Esmaecimento de rolagem

- `SettingsRepository` (SharedPreferences + `StateFlow`): tema, Material You, cor de
  destaque, pasta inicial, ocultos por padrão e última pasta aberta — tudo reativo.
- `Theme.kt` via `LocalLiquidPalette`: **Liquid Glass** (orbes+blur), **Sólido**
  (Material You no Android 12+ ou cor fixa) e **Synthwave** (`#0D061A` + neon magenta/ciano).
- `SettingsScreen` (PT-BR): prévia dos 3 temas, paleta de 7 cores, toggles, pasta inicial
  e seção **Sobre** (ícone, versão `BuildConfig`, DFD/dfdx047 + GitHub/YouTube/Discord/Ko-fi).
- Abertura direta na pasta inicial configurada; engrenagem na top bar e no `StorageModeSheet`.
- `Modifier.frostedScrollEdge`: esmaecimento `DstIn` + vidro fosco nas bordas das rolagens
  (Files/Apps/Archive/Settings), dinâmico e por tema, sem bloquear toques.
- `liquidGlass`/`LiquidAmbientBackground`/diálogos/painel reagem ao tema; acentos viraram
  `colorScheme.primary` em todo o app. Build JDK 17 → BUILD SUCCESSFUL (APK ~99 MB).

## 2026-12-06 — FASE 2: Compactação/Extração multi-formato + Fila + Instalador + Apps

- `ArchiveEngine` (commons-compress 1.27.1 + xz 1.10 + zip4j 2.11.5): ZIP/7z/TAR/TAR.GZ/
  TAR.BZ2/TAR.XZ sobre qualquer backend — listar, extrair (seleção), testar CRC e
  compactar via staging local (níveis + senha AES-256 no ZIP).
- `HatchZipExtractor` (In-Place, só .zip): CD via RandomAccessFile (ZIP64), entradas do
  maior offset p/ o menor, fsync + truncate em tempo real, checagem de espaço + confirmação.
- Fila `TaskManager` (2 simultâneas) + `TaskService` foreground dataSync com notificação
  agregada; `TaskPanel` pill Liquid Glass (progresso real, MB/s, cancelar); POST_NOTIFICATIONS.
- `PackageInstallManager`: .apk/.apks/.xapk/.apkm — splits em sessão única + OBB embutido,
  silencioso `pm install-create/write/commit` (Root/Shizuku) c/ fallback nativo
  (createSession/openWrite/commit); `ApkIconLoader` c/ cache memória+disco.
- Apps: "Apps Instalados" no StorageModeSheet — filtros/busca/seleção múltipla, backup
  .apk/.apks em LiquidFiles/Backups/, desinstalar, limpar cache (Root/Shizuku), info.
- UI: menu rápido em compactados (Exibir/Extrair aqui|pasta|para…|In-Place/Testar/Instalar),
  `ArchiveBrowserSheet` interno, diálogo Compactar (formato/nível/senha), seleção turbinada
  (tudo/inverter/intervalo) + Compactar/Instalar na barra; tudo PT-BR + Liquid Glass.
- Build JDK 17 → BUILD SUCCESSFUL; APK app/build/outputs/apk/debug/app-debug.apk (~99 MB).
- Fase 1 (motor de arquivos Local/Root/Shizuku/SAF + abas): commit 75a84cf.