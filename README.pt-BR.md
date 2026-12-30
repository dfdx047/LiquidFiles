<h1 align="center">LiquidFiles</h1>

<p align="center">
  Gerenciador de arquivos open-source para Android construído com Jetpack Compose.<br>
  Desenvolvido por <b>dfdx047</b>.
</p>

<p align="center">
  <a href="./README.md">English</a> · <b>Português (Brasil)</b> · <a href="./README.es.md">Español</a>
</p>

<p align="center">
  <a href="https://github.com/dfdx047/LiquidFiles/releases"><img src="https://img.shields.io/github/v/release/dfdx047/LiquidFiles?include_prereleases&style=for-the-badge&color=00F0FF" alt="Última versão" /></a>
  <img src="https://img.shields.io/github/downloads/dfdx047/LiquidFiles/total?style=for-the-badge&color=9D4EDD" alt="Total de downloads" />
  <img src="https://img.shields.io/github/license/dfdx047/LiquidFiles?style=for-the-badge&color=F59E0B" alt="Licença" />
  <img src="https://img.shields.io/badge/Android-10%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Android 10+" />
  <img src="https://img.shields.io/badge/Kotlin-2.2-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white" alt="Kotlin 2.2" />
</p>

---

## Visão geral

O **LiquidFiles** é um gerenciador de arquivos open-source para Android desenvolvido em Kotlin com Jetpack Compose e Material 3. Combina interface em glassmorphism com backends privilegiados (Root, Shizuku/Sui, ADB Direto embutido TCP/TLS e SAF), motor de compactação multi-formato com extração In-Place estilo HatchZip, fila unificada de tarefas em segundo plano, inspetor/instalador de pacotes APK/XAPK/APKS/APKM, visualizadores de imagens e texto/código e tradução completa automática para Português (Brasil), Inglês e Espanhol.

Tudo executa localmente no aparelho — sem anúncios, sem rastreadores, sem contas.

## Capturas de tela

<p align="center">
  <img width="215" src="docs/screenshots/01-liquid-glass.png" alt="Tema Liquid Glass" />
  <img width="215" src="docs/screenshots/02-settings.png" alt="Tela de Configurações" />
  <img width="215" src="docs/screenshots/03-synthwave.png" alt="Tema Synthwave" />
  <img width="215" src="docs/screenshots/04-editor.png" alt="Editor embutido" />
</p>

## Recursos

### Interface & Temas
- **Três temas visuais**: **Liquid Glass** (orbes ambiente animados, superfícies foscas, intensidade de desfoque e transparência configuráveis), **Sólido** (cores dinâmicas Material You no Android 12+ ou paleta de 7 cores) e **Synthwave** (superfície escura com acentos magenta/ciano).
- **Preto Puro (OLED)** mantendo realces e efeitos de vidro em todos os temas.
- **Detecção automática de idioma**: tradução completa em **Português (Brasil)**, **English** e **Español** com suporte a idioma por app no Android 13+ (`locales_config.xml`) e atualização imediata na interface.
- **Layout adaptativo**: barra superior recolhível ao rolar, esmaecimento fosco nas bordas das listas, adaptação para modo horizontal/tablet e 3 estilos de menu flutuante (Cápsula Flutuante, Barra Acoplada na Base e Botão Circular Expansível).

### Multi-Abas & Gerenciamento de Arquivos
- **Navegador multi-abas com deslize** (`HorizontalPager`), preservando posição de rolagem e estado por aba; abre com Armazenamento Interno e Downloads prontos.
- **Painel Duplo**: lado a lado em horizontal/tablet ou empilhado em retrato, com destaque do painel ativo.
- **Clipboard Global & Transferência Direta**: copie ou mova itens entre abas e backends distintos (inclusive entre Local e SAF), ou envie direto para a outra aba com um toque.
- **Seleção contínua por arraste**: segure e arraste pelas linhas com auto-rolagem nas bordas, além de selecionar tudo, inverter seleção e selecionar intervalo.
- **Metadados na lista**: opções para exibir contagem de itens das pastas, data das pastas e data de criação dos arquivos.

### Armazenamento & Backends de Acesso
- **Armazenamento local**: acesso direto ao sistema de arquivos (`MANAGE_EXTERNAL_STORAGE` no Android 11+) e detecção de cartão SD e USB OTG.
- **SAF & Pastas de Apps**: monte árvores do Storage Access Framework e conecte pastas persistentes de outros apps (como Termux e emuladores) com navegação em aba e cópia/movimento cross-backend.
- **Rede Local (SMB / FTP / FTPS & Servidor FTP Wi-Fi)**: conecte a compartilhamentos Windows/macOS/Linux (SMB2/SMB3) e servidores FTP/FTPS com cópia/movimento cross-backend, descubra dispositivos via scanner LAN `/24` ou compartilhe o aparelho no Wi-Fi pelo servidor FTP embutido.
- **ADB Universal (Shizuku / Sui & ADB Direto Embutido)**: acesso a `/Android/data` e `/Android/obb` via UserService AIDL do Shizuku/Sui OU via cliente ADB TCP/TLS embutido (descoberta mDNS e pareamento Depuração Sem Fio TLS 1.3 + SPAKE2, além de `adb tcpip 5555`, LADB, Brevent ou Termux ADB sem depender de apps externos).
- **Root**: shell root persistente (`su --mount-master` com fallback), editor de permissões `chmod`/`chown`, resolução de symlinks e remontagem R/W de partições.

### Fila de Tarefas, Integridade & Lixeira Inteligente
- **Fila em segundo plano** (`FileOperationService`): serviço `dataSync` com notificação persistente, velocidade em tempo real (B/s, KB/s, MB/s), pausar/retomar, cancelamento limpo (remove parciais inacabados) e gerenciador de tarefas in-app.
- **Resolução interativa de conflitos**: comparação Origem x Destino (nome, tamanho e data) com Substituir, Pular, Manter ambos e Mesclar (pastas), além de "Aplicar a todos os conflitos desta tarefa".
- **Detalhes & Integridade**: cálculo recursivo de tamanho/arquivos/subpastas e cálculo de hash SHA-256 em streaming (blocos de 64 KB com progresso e cópia para a área de transferência).
- **Lixeira Inteligente** (`.LiquidTrash`): exclusão reversível com índice JSON, restauração para o caminho original com proteção anti-colisão, exclusão permanente e limpeza automática por retenção configurável (1–365 dias, padrão 30).

### Motor de Compactação & Extração
- **Navegação virtual dentro de compactados**: abra arquivos compactados como pastas na própria aba.
- **Múltiplos formatos**: ZIP (inclusive dividido `.z01` e criptografia **AES-256**), 7z, TAR, TAR.GZ, TAR.BZ2, TAR.XZ e TAR.LZ4.
- **Opções de compactação**: níveis de Store até Ultra, arquivo separado por item e exclusão opcional da origem após concluir.
- **Extração In-Place (estilo HatchZip)** para ZIP/ZIP64: extração em ordem reversa de offsets com `fsync` e truncamento progressivo para economia de espaço.
- **Planejador de espaço & retomada**: checagem de espaço livre com margem configurável (`keepFreeMb`), aviso de limite de 4 GB do FAT32, verificação prévia de CRC e journal para retomar extrações interrompidas.

### Inspetor de Pacotes, Instalador & Empacotador XAPK
- **Inspetor de Pacotes**: toque em `.apk`, `.xapk`, `.apks` ou `.apkm` para visualizar ícone, nome do pacote, versão, `minSdk`/`targetSdk`, splits classificados em `BASE`, `ABI`, `DPI`, `LANG` e `OTHER`, alertas de conflito de ABI e arquivos `.obb`.
- **Instalador unificado**: instalação multi-split via `PackageInstaller.Session` com receiver de status em tempo real, cópia best-effort de `.obb` e suporte a instalação silenciosa via Root/Shizuku.
- **Empacotador XAPK**: gere pacotes `.xapk` v2 (`manifest.json` + `icon.png` + APKs/OBBs alinhados em STORE) a partir de arquivos `.apk` e `.obb` pelo menu de contexto ou barra de seleção múltipla.

### Visualizadores Embutidos de Mídia e Texto/Código
- **Miniaturas com Coil 3**: carregamento assíncrono de miniaturas recortadas na lista para imagens locais com fallback automático.
- **Visualizador de imagens em tela cheia**: fundo preto puro, deslize entre imagens da pasta (`HorizontalPager`), pinch-to-zoom (1x–5x), pan, duplo toque (1x / 2,5x), toque simples para ocultar/exibir barras `liquidGlass` e compartilhamento cross-backend.
- **Editor de Texto e Código**: editor monoespaçado para `.txt`, `.md`, `.xml`, `.json`, `.yaml`, `.yml`, `.toml`, `.csv`, `.ini`, `.cfg`, `.conf`, `.prop`, `.sh`, `.log`, `.kt`, `.java`, `.py`, `.html`, `.css`, `.js` via Local, SAF, Root e Shizuku; proteção > 2 MB em modo Somente Leitura (512 KB iniciais), quebra de linha, busca com contagem de ocorrências, numeração de linhas, ajuste de fonte, preview Markdown, confirmação ao sair com alterações não salvas e barra de status UTF-8.

### Central de Biblioteca & Gerenciador de Apps
- Central unificada em vidro líquido com abas para **Apps**, **Imagens**, **Vídeos** e **Documentos** via `MediaStore`, modos Lista e Grade, Modo Compacto, Nível de Detalhes (`Mínimo` / `Padrão` / `Completo`), busca/ordenação, backup em lote `.apk`/`.apks` em `LiquidFiles/Backups/`, desinstalação, limpeza de cache (Root/Shizuku), compartilhamento, Lixeira, propriedades SHA-256 e atalho para abrir a pasta do arquivo.

## Modos de Acesso

| Recurso | Local | SAF | Shizuku / ADB Direto | Root |
|---|---|---|---|---|
| Armazenamento interno & operações | Sim | Sim (árvores montadas) | Sim | Sim |
| `/Android/data` e `/Android/obb` | Restrito (Android 11+) | Por pasta (quando permitido) | Sim | Sim |
| Raiz do sistema `/` e partições protegidas | Não | Não | Leitura onde permitido | Sim (com remount R/W) |
| Edição de metadados `chmod` / `chown` | Não | Não | Sim (escopo ADB) | Sim |
| Limpar cache e instalação silenciosa | Não | Não | Sim | Sim |

## Download

Baixe o APK assinado mais recente (**v0.6.2-beta**) na [página de Releases](https://github.com/dfdx047/LiquidFiles/releases).
Requer **Android 10+** (API 29).

## Compilando a partir do código-fonte

Requisitos: **JDK 17** e Android SDK (`compileSdk 35`). O Gradle 8.14.x não suporta Java 27, portanto aponte sempre `JAVA_HOME` para o JDK 17:

```bash
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk
./gradlew --no-daemon assembleRelease
```

O APK release é gerado em `app/build/outputs/apk/release/` (minificado com R8 e redução de recursos).

### Builds release assinados (opcional)

Crie um arquivo `keystore.properties` na raiz do repositório (ignorado pelo Git — nunca commite chaves ou senhas):

```properties
storeFile=/caminho/para/liquidfiles-release.jks
storePassword=sua-senha-da-loja
keyAlias=liquidfiles
keyPassword=sua-senha-da-chave
```

Gere uma keystore caso necessário:

```bash
keytool -genkeypair -v -keystore liquidfiles-release.jks -keyalg RSA -keysize 2048 -validity 10000 -alias liquidfiles
```

## Referências & Créditos

### Referências de Arquitetura e UX
- **HatchZip** — inspiração para extração In-Place de ZIP por ordem reversa de offsets (`fsync` + truncamento progressivo).
- **Solid Explorer** & **ZArchiver** — inspiração de fluxo para painel duplo, seleção contínua por arraste e operações com arquivos compactados/pacotes.

### Bibliotecas Open-Source
- **Shizuku** (`dev.rikka.shizuku:api`, `dev.rikka.shizuku:provider`) por RikkaApps — serviço IPC privilegiado via ADB/root.
- **Zip4j** (`net.lingala.zip4j:zip4j`) por Srikanth Reddy Lingala — suporte a ZIP/ZIP64 e criptografia AES-256.
- **Apache Commons Compress** (`org.apache.commons:commons-compress`) — codecs e contêineres 7z, TAR, GZ, BZ2, XZ e LZ4 frame.
- **XZ for Java** (`org.tukaani:xz`) por Tukaani Project — compressão e descompressão LZMA2/XZ.
- **SMBJ** (`com.hierynomus:smbj`) — cliente SMB2/SMB3 para compartilhamentos em rede local.
- **Apache Commons Net** (`commons-net:commons-net`) — suporte aos protocolos clientes FTP e FTPS.
- **Coil 3** (`io.coil-kt.coil3:coil-compose`) — carregamento assíncrono de imagens e miniaturas.
- **Jetpack Compose**, **Material 3**, **AndroidX DocumentFile**, **AndroidX DataStore** e **Kotlin / kotlinx.serialization**.

## Links

- GitHub: https://github.com/dfdx047
- YouTube: https://www.youtube.com/@DFDX47
- Discord: https://discord.gg/nXSANX9V6k
- Ko-fi: https://ko-fi.com/dfdx047

## Como dar crédito

Se você fizer fork, redistribuir ou reutilizar código do LiquidFiles, mantenha os arquivos [LICENSE](LICENSE) e [NOTICE](NOTICE) intactos e dê crédito a:

- **DFD (dfdx047)** — [https://github.com/dfdx047/LiquidFiles](https://github.com/dfdx047/LiquidFiles)

Preserve também os avisos originais de copyright e licença dos componentes de terceiros listados em [NOTICE](NOTICE).

## Licença

Distribuído sob a [Licença MIT](LICENSE). Consulte [NOTICE](NOTICE) para atribuições de terceiros e [CHANGELOG.md](CHANGELOG.md) para o histórico de versões.
