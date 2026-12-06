<p align="center">
  <a href="README.md"><img src="https://img.shields.io/badge/English_%F0%9F%87%BA%F0%9F%87%B8-555555?style=for-the-badge" alt="English" /></a>
  <a href="README.es.md"><img src="https://img.shields.io/badge/Espa%C3%B1ol_%F0%9F%87%AA%F0%9F%87%B8-FFC400?style=for-the-badge" alt="Español" /></a>
</p>

<h1 align="center">💧 LiquidFiles</h1>

<p align="center"><em>O gerenciador de arquivos que flui como vidro.</em></p>

<p align="center">
  <img src="https://img.shields.io/github/v/release/dfdx047/LiquidFiles?include_prereleases&style=for-the-badge&color=00F0FF" alt="Última versão" />
  <img src="https://img.shields.io/github/downloads/dfdx047/LiquidFiles/total?style=for-the-badge&color=9D4EDD" alt="Total de downloads" />
  <img src="https://img.shields.io/github/license/dfdx047/LiquidFiles?style=for-the-badge&color=F59E0B" alt="Licença" />
  <img src="https://img.shields.io/badge/Android-10%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Android 10+" />
  <img src="https://img.shields.io/badge/Kotlin-2.2-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white" alt="Kotlin 2.2" />
</p>

<p align="center">
  <a href="https://discord.gg/nXSANX9V6k"><img src="https://img.shields.io/badge/Discord-7289DA?style=for-the-badge&logo=discord&logoColor=white" alt="Discord" /></a>
  <a href="https://www.youtube.com/@DFDX47"><img src="https://img.shields.io/badge/YouTube-FF0000?style=for-the-badge&logo=youtube&logoColor=white" alt="YouTube" /></a>
  <a href="https://ko-fi.com/dfdx047"><img src="https://img.shields.io/badge/Ko--fi-FF5E5B?style=for-the-badge&logo=ko-fi&logoColor=white" alt="Ko-fi" /></a>
  <a href="https://github.com/dfdx047"><img src="https://img.shields.io/badge/GitHub-181717?style=for-the-badge&logo=github&logoColor=white" alt="GitHub" /></a>
</p>

O **LiquidFiles** é um gerenciador de arquivos open-source para Android construído com
Jetpack Compose e um design glassmorphism de verdade: orbes ambiente animados, blur
fosco, profundidade dinâmica — e três temas visuais completos. Vai muito além de
navegar: backends Root, Shizuku/ADB e SAF, extração In-Place estilo HatchZip,
compactados multi-formato com AES-256, instalador APK/XAPK embutido, gerenciador de
apps e editor de Markdown/código integrado. **100% local — seus arquivos nunca saem
do aparelho.**

## 📸 Galeria

<p align="center">
  <img width="220" src="docs/screenshots/01-liquid-glass.png" alt="Tema Liquid Glass" />
  <img width="220" src="docs/screenshots/02-settings.png" alt="Configurações" />
  <img width="220" src="docs/screenshots/03-synthwave.png" alt="Tema Synthwave" />
  <img width="220" src="docs/screenshots/04-editor.png" alt="Editor embutido" />
</p>

## ✨ Recursos

- 🎨 **Três temas visuais**: **Liquid Glass** (glassmorphism com orbes animados e
  blur), **Sólido Material You** (cores dinâmicas no Android 12+) e **Synthwave**
  (neon magenta/ciano).
- 🔐 **Múltiplos backends de acesso**: armazenamento local, **Root**, **Shizuku/ADB**
  e **SAF** (Storage Access Framework) — alterne por aba.
- ⚡ **Extração In-Place estilo HatchZip** para ZIP: suporte a ZIP64, fsync +
  truncate em tempo real, checagem de espaço livre e confirmação.
- 📦 **Compactados multi-formato**: ZIP (com **AES-256** opcional), 7z, TAR, TAR.GZ,
  TAR.BZ2, TAR.XZ — listar, extrair, testar CRC e compactar em arquivo único ou
  seleção múltipla.
- 📱 **Instalador de pacotes**: `.apk`, `.apks`, `.xapk`, `.apkm` — splits em sessão
  única + OBB embutido, instalação silenciosa via Root/Shizuku com fallback nativo.
- 🧩 **Gerenciador de apps**: apps instalados com filtro/busca, seleção múltipla,
  backup `.apk`/`.apks`, desinstalar, limpar cache (Root/Shizuku) e info do app.
- 🪟 **Painel Duplo** (lado a lado em horizontal/tablet, empilhado em retrato) e
  múltiplas abas.
- 📝 **Editor embutido** para TXT / XML / Markdown / JSON / código: preview Markdown,
  busca com navegação, nº de linhas, quebra de linha e aviso para arquivos >5 MB.
- 🌊 Animações fluidas: barra superior expansível, troca de abas animada, esmaecimento
  de rolagem fosco e intensidade de blur / transparência do vidro configuráveis.
- 🔒 **Privacidade em primeiro lugar**: sem anúncios, sem rastreadores, sem contas —
  tudo roda no aparelho.

## 📥 Download

Baixe a release **v0.1-beta** (APK anexado) na
[página de Releases](https://github.com/dfdx047/LiquidFiles/releases).
Requer **Android 10+** (API 29).

## 🛠️ Compilando a partir do código-fonte

Requisitos: **JDK 17** e o Android SDK (compileSdk 35). O Gradle 8.14.x não suporta
Java 27, então aponte sempre o `JAVA_HOME` para o JDK 17:

```bash
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk
./gradlew --no-daemon assembleRelease
```

O APK release é gerado em `app/build/outputs/apk/release/` (minificado com R8 +
shrink de recursos). As travas de memória e o JDK 17 ficam no `gradle.properties` —
mantenha-as.

### Builds release assinados (opcional)

Crie um `keystore.properties` na raiz do projeto (nunca o commite — está no
`.gitignore`):

```properties
storeFile=/caminho/para/liquidfiles-release.jks
storePassword=sua-senha-da-loja
keyAlias=liquidfiles
keyPassword=sua-senha-da-chave
```

Gere a keystore com `keytool -genkeypair -v -keystore liquidfiles-release.jks -keyalg RSA -keysize 2048 -validity 10000 -alias liquidfiles`.

## 🌐 Comunidade

- 💬 [Discord](https://discord.gg/nXSANX9V6k) — feedback e suporte
- ▶️ [YouTube @DFDX47](https://www.youtube.com/@DFDX47) — vídeos e demos
- ☕ [Ko-fi](https://ko-fi.com/dfdx047) — apoie o projeto
- 🐙 [GitHub @dfdx047](https://github.com/dfdx047) — mais projetos

## 📄 Licença

Distribuído sob a [Licença MIT](LICENSE). Notas de versão em
[CHANGELOG.md](CHANGELOG.md).