# PROGRESS.md — LiquidFiles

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