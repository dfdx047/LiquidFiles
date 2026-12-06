# PROGRESS.md — LiquidFiles

## 2026-12-06 — FASE 1 concluída: Motor de Arquivos Unificado + Abas

- Backend unificado em `data/backend/`: interface `FileBackend` (list/stat/mkdir/rename/
  delete/copy/move/streams/chmod/chown/remountRw/resolveSymlink) + `BackendEntry` com
  dono/grupo/octal/symlink + `BackendRouter` (roteamento automático por caminho).
- `LocalFileBackend` (java.io.File) e `SafFileBackend` (DocumentFile + pastas persistidas
  via SharedPreferences, copy/move por streams, OpenDocumentTree + takePersistableUriPermission).
- `RootFileBackend` + `RootShell`: shell `su` persistente (protocolo de marcador, fallback
  `su -c` avulso) — listagem via `find -printf` com dono/grupo/permissões/symlinks,
  `cp -a`, chmod/chown, remountRw, readlink -f; status Root Disponível/Ativo/Indisponível.
  (libsu 6.0.0 descartado: removeu `Shell.su()` estático — verificado via javap no JitPack.)
- `ShizukuFileBackend` + `ShizukuManager` + `IShizukuFileService.aidl` + `LiquidFilesUserService`:
  User Service AIDL via `Shizuku.bindUserService(UserServiceArgs)` + `rikka.shizuku.ShizukuProvider`
  (api/provider 13.1.5, Maven Central); comandos privilegiados via `Shizuku.newProcess`
  (ShizukuRemoteProcess, uid 2000/0) com fallback ProcessBuilder; status ao vivo
  (Não instalado/Parado/Sem permissão/Conectado ADB|Root) + pedido de permissão.
- `BackendTransfer`: cópia/move cross-backend (comando nativo no mesmo espaço; streams
  recursivos entre espaços, ex.: SAF↔Root) com nomes únicos. `FileOpener`: abre qualquer
  backend via FileProvider (cache copy p/ remotos) + limpeza de cache >24h.
- Abas: cada `TabState` tem pilha/modo/backend/busca/ordenação/ocultos/seleção próprios;
  faixa de pills com +/×; transferência pendente cross-aba ("Colar aqui" na aba destino);
  selo de privilégio ROOT (âmbar) / ADB·SHIZUKU (ciano/roxo) / SAF; BackHandler por aba.
- `StorageModeSheet` (bottom sheet vidro): Interno, Raiz /, /Android/data, /Android/obb
  (Shizuku automático), pastas SAF + "Montar pasta SAF", status ao vivo de Root/Shizuku
  com ações (Ativar root, Conceder permissão, Abrir/Instalar Shizuku).
- Detalhes v2: caminho, tipo, tamanho exato, data, symlink→alvo, dono/grupo, editor chmod
  3×3 (Dono/Grupo/Outros × R/W/X) + campo octal + chown (modo Root/Shizuku).
- Build: `./gradlew --no-daemon assembleDebug` → BUILD SUCCESSFUL (JDK 17, restrições de
  memória mantidas). APK: app/build/outputs/apk/debug/app-debug.apk (~69 MB debug).
- Validação: ShizukuProvider no manifest final + classes AIDL nos dex confirmadas.