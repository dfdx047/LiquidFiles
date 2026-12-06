# PROGRESS.md — LiquidFiles

## 2026-12-06 — App criado do zero e build concluído

- Projeto Android completo em Kotlin + Jetpack Compose + Material 3 (BOM 2025.09.00),
  AGP 8.13.0, Kotlin 2.2.10, Gradle 8.14.3 (wrapper, --no-daemon), minSdk 29 / target 35.
- `gradle.properties` com restrições de memória obrigatórias (daemon=false, -Xmx2048m,
  parallel=false, workers.max=2) + JDK 17 (Gradle 8.14 não roda no Java 27 do sistema).
- Permissões: MANAGE_EXTERNAL_STORAGE (Android 11+) com WelcomeScreen Liquid Glass e
  detecção automática no ON_RESUME; fallback READ/WRITE no Android 10.
- Navegação em /storage/emulated/0: breadcrumb clicável, back físico/gesto (BackHandler),
  barra de armazenamento (StatFs), chips de atalhos (Interno/Downloads/Documentos/Imagens/Músicas),
  busca instantânea, ordenação (Nome/Data/Tamanho + direção), mostrar/ocultar ocultos.
- Operações reais: criar pasta, renomear, copiar/mover (barra flutuante "Colar aqui"/"Cancelar",
  recursivo com nomes únicos), excluir com confirmação, abrir via FileProvider + ACTION_VIEW
  com MIME, detalhes (caminho, tamanho exato, data, permissões), seleção múltipla por toque longo.
- Estética Liquid Glass: fundo #060913/#0B1020 com 3 orbes radiais animados (ciano/azul/roxo)
  com blur RenderEffect (Android 12+) e fallback limpo; `Modifier.liquidGlass`, `LiquidGlassCard`,
  `GlassPill`, pills flutuantes com statusBars/navigationBarsPadding e feedback de escala.
- Build: `./gradlew --no-daemon assembleDebug` → BUILD SUCCESSFUL.
- APK: app/build/outputs/apk/debug/app-debug.apk (~56 MB, debug sem minify; icons-extended pesa).