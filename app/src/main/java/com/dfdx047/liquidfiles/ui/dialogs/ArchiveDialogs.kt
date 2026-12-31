// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.ui.dialogs

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dfdx047.liquidfiles.data.archive.ArchiveEntryInfo
import com.dfdx047.liquidfiles.data.archive.ArchiveFormat
import com.dfdx047.liquidfiles.data.archive.ArchiveJournal
import com.dfdx047.liquidfiles.data.archive.ArchiveJournalState
import com.dfdx047.liquidfiles.data.archive.CompressOptions
import com.dfdx047.liquidfiles.data.archive.CompressionLevel
import com.dfdx047.liquidfiles.data.archive.ExtractOptions
import com.dfdx047.liquidfiles.data.archive.JvmArchiveEngine
import com.dfdx047.liquidfiles.data.archive.SpacePlan
import com.dfdx047.liquidfiles.data.archive.SpacePlanner
import com.dfdx047.liquidfiles.data.formatSize
import com.dfdx047.liquidfiles.ui.components.GlassButton
import com.dfdx047.liquidfiles.ui.components.GlassChip
import com.dfdx047.liquidfiles.ui.components.liquidGlass
import com.dfdx047.liquidfiles.ui.i18n.LocalAppLang
import com.dfdx047.liquidfiles.ui.i18n.localizedLabel
import com.dfdx047.liquidfiles.ui.i18n.localizedShortLabel
import com.dfdx047.liquidfiles.ui.i18n.s
import com.dfdx047.liquidfiles.ui.i18n.tr
import com.dfdx047.liquidfiles.ui.theme.TextPrimary
import com.dfdx047.liquidfiles.ui.theme.TextSecondary
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun ActionRow(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .liquidGlass(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        Column(
            Modifier
                .weight(1f)
                .padding(horizontal = 12.dp),
        ) {
            Text(title, color = TextPrimary, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
            Text(subtitle, color = TextSecondary, style = MaterialTheme.typography.labelSmall, maxLines = 1)
        }
    }
}

// ---------------------------------------------------------------------------
// Etapa 4C — Compactar / Extrair (motor JvmArchiveEngine + fila de tarefas)
// ---------------------------------------------------------------------------

/**
 * Diálogo de Compactar (Etapa 4C): seletor de formato
 * (ZIP/SEVEN_Z/TAR/TAR_GZ/TAR_LZ4), nível de compressão (STORE…ULTRA), nome
 * do arquivo de saída, senha opcional (AES-256 no ZIP) com a opção
 * "Encriptar nomes dos arquivos", além de "Criar um arquivo separado para
 * cada item selecionado" e "Apagar arquivos de origem após comprimir".
 *
 * [onConfirm] recebe o caminho final de saída (diretório padrão + nome com a
 * extensão do formato escolhido) e as [CompressOptions] prontas para a fila.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CompressDialog(
    sourcePaths: List<String>,
    defaultDir: String,
    defaultName: String,
    onDismiss: () -> Unit,
    onConfirm: (outputPath: String, options: CompressOptions) -> Unit,
) {
    var name by remember { mutableStateOf(defaultName) }
    var format by remember { mutableStateOf(ArchiveFormat.ZIP) }
    var level by remember { mutableStateOf(CompressionLevel.NORMAL) }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var separatePerItem by remember { mutableStateOf(false) }
    var deleteSource by remember { mutableStateOf(false) }

    val trimmedName = name.trim()
    val extension = format.extensions.first()
    val finalName = when {
        trimmedName.isBlank() -> ""
        trimmedName.endsWith(".$extension", ignoreCase = true) -> trimmedName
        else -> "$trimmedName.$extension"
    }
    val outputPath = when {
        finalName.isBlank() -> ""
        defaultDir.isBlank() -> finalName
        else -> defaultDir.trimEnd('/') + "/" + finalName
    }

    val lang = LocalAppLang.current
    GlassDialog(
        onDismiss = onDismiss,
        title = s(
            "Compactar ${sourcePaths.size} ${if (sourcePaths.size == 1) "item" else "itens"}",
            "Compress ${sourcePaths.size} ${if (sourcePaths.size == 1) "item" else "items"}",
            "Comprimir ${sourcePaths.size} ${if (sourcePaths.size == 1) "elemento" else "elementos"}",
        ),
        confirmText = s("Compactar", "Compress", "Comprimir"),
        confirmEnabled = outputPath.isNotBlank(),
        onConfirm = {
            onConfirm(
                outputPath,
                CompressOptions(
                    format = format,
                    level = level,
                    // Senha com AES-256 somente no ZIP (outros formatos ignoram).
                    password = if (format == ArchiveFormat.ZIP && password.isNotBlank()) password else null,
                    encryptFileNames = false,
                    separateArchivePerItem = separatePerItem,
                    deleteSourceAfter = deleteSource,
                ),
            )
        },
    ) {
        DialogScrollContent {
            GlassTextField(
                value = name,
                onValueChange = { name = it },
                placeholder = s("Nome do arquivo de saída", "Output archive name", "Nombre del archivo de salida"),
            )
            Spacer(Modifier.height(12.dp))

            Text(s("Formato", "Format", "Formato"), style = MaterialTheme.typography.labelSmall, color = TextSecondary)
            Spacer(Modifier.height(6.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                listOf(
                    ArchiveFormat.ZIP, ArchiveFormat.SEVEN_Z, ArchiveFormat.TAR,
                    ArchiveFormat.TAR_GZ, ArchiveFormat.TAR_BZ2, ArchiveFormat.TAR_XZ, ArchiveFormat.TAR_LZ4,
                ).forEach { f ->
                    GlassChip(
                        text = f.label,
                        onClick = { format = f },
                        selected = format == f,
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            Text(
                s("Nível de compressão", "Compression level", "Nivel de compresión"),
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
            )
            Spacer(Modifier.height(6.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                CompressionLevel.entries.forEach { l ->
                    GlassChip(
                        text = l.localizedShortLabel(lang),
                        onClick = { level = l },
                        selected = level == l,
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = level.localizedLabel(lang),
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary.copy(alpha = 0.8f),
            )

            if (format == ArchiveFormat.ZIP) {
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Rounded.Lock, null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = s("Senha (AES-256, opcional)", "Password (AES-256, optional)", "Contraseña (AES-256, opcional)"),
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                    )
                }
                Spacer(Modifier.height(6.dp))
                PasswordGlassField(
                    value = password,
                    visible = showPassword,
                    onValueChange = { password = it },
                    onToggleVisible = { showPassword = !showPassword },
                )
            } else {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = s(
                        "Senha disponível apenas para ZIP (AES-256)",
                        "Password available only for ZIP (AES-256)",
                        "Contraseña disponible solo para ZIP (AES-256)",
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary.copy(alpha = 0.7f),
                )
            }

            Spacer(Modifier.height(14.dp))
            ArchiveCheckRow(
                checked = separatePerItem,
                onToggle = { separatePerItem = !separatePerItem },
                label = s(
                    "Criar um arquivo separado para cada item selecionado",
                    "Create a separate archive for each selected item",
                    "Crear un archivo separado para cada elemento seleccionado",
                ),
            )
            if (separatePerItem) {
                Text(
                    text = s(
                        "Um arquivo por item, com o nome de cada item + a extensão do formato (em colisão de nomes, sufixos .001, .002…).",
                        "One archive per item, named after each item + format extension (on name collision, .001, .002… suffixes).",
                        "Un archivo por elemento, con el nombre de cada uno + extensión del formato (en colisión, sufijos .001, .002…).",
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary.copy(alpha = 0.7f),
                    modifier = Modifier.padding(start = 40.dp, top = 2.dp, bottom = 2.dp),
                )
            }
            Spacer(Modifier.height(6.dp))
            ArchiveCheckRow(
                checked = deleteSource,
                onToggle = { deleteSource = !deleteSource },
                label = s(
                    "Apagar arquivos de origem após comprimir",
                    "Delete source files after compressing",
                    "Eliminar archivos de origen tras comprimir",
                ),
            )
            if (deleteSource) {
                Text(
                    text = s(
                        "As origens só serão apagadas depois que TODA a compactação concluir sem erros.",
                        "Source files will only be deleted after the ENTIRE compression finishes without errors.",
                        "Los archivos de origen solo se eliminarán después de que TODA la compresión finalice sin errores.",
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFFFBBF24).copy(alpha = 0.85f),
                    modifier = Modifier.padding(start = 40.dp, top = 2.dp),
                )
            }
        }
    }
}

/** Linha de verificação no estilo dos checkboxes Liquid Glass do app. */
@Composable
private fun ArchiveCheckRow(checked: Boolean, onToggle: () -> Unit, label: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(
                    if (checked) MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
                    else Color.White.copy(alpha = 0.07f)
                )
                .border(
                    1.dp,
                    if (checked) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.18f),
                    RoundedCornerShape(8.dp),
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = TextPrimary,
        )
    }
}

@Composable
internal fun PasswordGlassField(
    value: String,
    visible: Boolean,
    onValueChange: (String) -> Unit,
    onToggleVisible: () -> Unit,
    modifier: Modifier = Modifier,
    onImeDone: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .liquidGlass(RoundedCornerShape(16.dp))
            .padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) {
                Text(
                    text = "••••••••",
                    color = TextSecondary.copy(alpha = 0.5f),
                    style = TextStyle(fontSize = 15.sp),
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                    keyboardType = androidx.compose.ui.text.input.KeyboardType.Password,
                    imeAction = androidx.compose.ui.text.input.ImeAction.Done,
                    autoCorrectEnabled = false,
                ),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { onImeDone?.invoke() }),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                textStyle = TextStyle(color = TextPrimary, fontSize = 15.sp),
                modifier = modifier.fillMaxWidth(),
            )
        }
        GlassButton(
            text = if (visible) s("Ocultar", "Hide", "Ocultar") else s("Mostrar", "Show", "Mostrar"),
            onClick = onToggleVisible,
        )
    }
}

/**
 * Diálogo de Extração (Etapa 4C): planeja o espaço com
 * [SpacePlanner.planExtraction] em `Dispatchers.IO` (espaço livre ×
 * necessário no Modo Normal vs Modo In-Place, com [SpacePlan.warningMessage]
 * quando houver), oferece switches de **Extração In-Place** e **Verificar
 * integridade antes (Verify First)**, senha opcional para arquivos
 * criptografados e, quando [ArchiveJournal.findJournal] encontra um journal
 * existente, um banner com **Continuar (Resume)** e **Limpar journal**.
 *
 * [onConfirm] recebe as [ExtractOptions] prontas para a fila; quem chama
 * decide o fechamento do diálogo.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExtractDialog(
    archivePath: String,
    defaultDestDir: String,
    onDismiss: () -> Unit,
    onConfirm: (ExtractOptions) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var destDir by remember { mutableStateOf(defaultDestDir) }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var inPlace by remember { mutableStateOf(false) }
    var verifyFirst by remember { mutableStateOf(false) }
    var plan by remember { mutableStateOf<SpacePlan?>(null) }
    var cachedEntries by remember { mutableStateOf<List<ArchiveEntryInfo>?>(null) }
    var loading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }
    // Senha ausente/errada: o campo de senha sobe para logo abaixo do erro.
    var needsPassword by remember { mutableStateOf(false) }
    var journal by remember(archivePath) { mutableStateOf<ArchiveJournalState?>(null) }
    var showCreateFolder by remember { mutableStateOf(false) }
    var showFolderPicker by remember { mutableStateOf(false) }
    var folderActionError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(archivePath) {
        journal = withContext(Dispatchers.IO) { ArchiveJournal.findJournal(archivePath) }
    }

    // ---- listagem do archive (cacheada por archivePath + senha)
    val listPassword = password.trim().ifEmpty { null }
    LaunchedEffect(archivePath, listPassword) {
        delay(250)
        loading = true
        loadError = null
        cachedEntries = null
        plan = null
        val result = runCatching {
            withContext(Dispatchers.IO) {
                JvmArchiveEngine().listEntries(archivePath, listPassword)
            }
        }
        result.onSuccess { entries ->
            cachedEntries = entries
            if (entries.any { it.isEncrypted }) needsPassword = true
            val effectiveDest = if (inPlace) {
                File(archivePath).parentFile?.absolutePath ?: destDir
            } else {
                destDir
            }
            plan = withContext(Dispatchers.IO) {
                SpacePlanner.planExtraction(archivePath, effectiveDest, entries)
            }
        }.onFailure {
            // Uma vez exibido no topo, o campo não muda de lugar enquanto se digita.
            needsPassword = needsPassword || it is SecurityException
            loadError = it.message ?: tr(
                "Falha ao ler o arquivo compactado",
                "Failed to read archive",
                "Error al leer el archivo comprimido",
            )
        }
        loading = false
    }

    // ---- recálculo instantâneo do plano de espaço ao trocar destino ou modo In-Place
    LaunchedEffect(cachedEntries, destDir, inPlace) {
        val entries = cachedEntries ?: return@LaunchedEffect
        val effectiveDest = if (inPlace) {
            File(archivePath).parentFile?.absolutePath ?: destDir
        } else {
            destDir
        }
        plan = withContext(Dispatchers.IO) {
            SpacePlanner.planExtraction(archivePath, effectiveDest, entries)
        }
    }

    fun buildOptions(
        resume: Boolean,
        overrideDestDir: String? = null,
        overrideInPlace: Boolean? = null,
    ): ExtractOptions {
        val resolvedInPlace = overrideInPlace ?: inPlace
        val trimmed = overrideDestDir ?: destDir.trim()
        val effectiveDest = if (resolvedInPlace) {
            File(archivePath).parentFile?.absolutePath ?: trimmed
        } else {
            trimmed
        }
        return ExtractOptions(
            destDir = effectiveDest,
            password = listPassword,
            inPlace = resolvedInPlace,
            verifyFirst = verifyFirst,
            resumeFromJournal = resume,
        )
    }

    val spaceOk = plan == null ||
        (if (inPlace) plan!!.canExtractInPlace else plan!!.canExtractNormal)

    GlassDialog(
        onDismiss = onDismiss,
        title = s(
            "Extrair ${File(archivePath).name}",
            "Extract ${File(archivePath).name}",
            "Extraer ${File(archivePath).name}",
        ),
        confirmText = s("Extrair", "Extract", "Extraer"),
        confirmEnabled = !loading && loadError == null &&
            (inPlace || destDir.isNotBlank()) && spaceOk &&
            !(needsPassword && listPassword == null),
        onConfirm = { onConfirm(buildOptions(resume = false)) },
    ) {
        DialogScrollContent {
            if (needsPassword) {
                Text(
                    text = s("Senha do arquivo", "Archive password", "Contraseña del archivo"),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                )
                Spacer(Modifier.height(6.dp))
                PasswordGlassField(
                    value = password,
                    visible = showPassword,
                    onValueChange = { password = it },
                    onToggleVisible = { showPassword = !showPassword },
                )
                Spacer(Modifier.height(10.dp))
            }
            // ---- banner de journal existente (resume / limpar)
            journal?.let { j ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .liquidGlass(RoundedCornerShape(16.dp))
                        .padding(12.dp),
                ) {
                    Text(
                        text = s(
                            "Extração interrompida encontrada",
                            "Interrupted extraction found",
                            "Extracción interrumpida encontrada",
                        ),
                        style = MaterialTheme.typography.labelLarge,
                        color = Color(0xFFFBBF24),
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = s(
                            "${j.completedEntries.size} de ${j.totalEntries} entradas concluídas (destino: ${j.destDir}).",
                            "${j.completedEntries.size} of ${j.totalEntries} entries completed (destination: ${j.destDir}).",
                            "${j.completedEntries.size} de ${j.totalEntries} entradas completadas (destino: ${j.destDir}).",
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GlassButton(
                            text = s("Continuar (Resume)", "Resume", "Reanudar"),
                            onClick = {
                                destDir = j.destDir
                                inPlace = j.inPlace
                                onConfirm(
                                    buildOptions(
                                        resume = true,
                                        overrideDestDir = j.destDir,
                                        overrideInPlace = j.inPlace,
                                    ),
                                )
                            },
                        )
                        GlassButton(
                            text = s("Limpar journal", "Clear journal", "Limpiar registro"),
                            onClick = {
                                scope.launch(Dispatchers.IO) {
                                    ArchiveJournal.clear(archivePath)
                                    withContext(Dispatchers.Main) { journal = null }
                                }
                            },
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
            }

            // ---- destino
            Text(
                s("Pasta de destino", "Destination folder", "Carpeta de destino"),
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
            )
            Spacer(Modifier.height(6.dp))
            if (inPlace) {
                val archiveDir = File(archivePath).parentFile?.absolutePath ?: destDir
                DetailRow(
                    label = s("Destino (modo In-Place)", "Destination (In-Place mode)", "Destino (modo In-Place)"),
                    value = archiveDir,
                )
            } else {
                GlassTextField(
                    value = destDir,
                    onValueChange = {
                        destDir = it
                        folderActionError = null
                    },
                    placeholder = s("Caminho de destino", "Destination path", "Ruta de destino"),
                )
                Spacer(Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    GlassChip(
                        text = s("Nova pasta", "New folder", "Nueva carpeta"),
                        icon = Icons.Rounded.CreateNewFolder,
                        onClick = {
                            folderActionError = null
                            showCreateFolder = true
                        },
                    )
                    GlassChip(
                        text = s("Procurar", "Browse", "Explorar"),
                        icon = Icons.Rounded.FolderOpen,
                        onClick = {
                            folderActionError = null
                            showFolderPicker = true
                        },
                    )
                    GlassChip(text = s("Interno", "Internal", "Interno"), onClick = { destDir = "/storage/emulated/0" })
                    GlassChip(text = s("Downloads", "Downloads", "Descargas"), onClick = { destDir = "/storage/emulated/0/Download" })
                    GlassChip(text = s("Documentos", "Documents", "Documentos"), onClick = { destDir = "/storage/emulated/0/Documents" })
                }
                folderActionError?.let { err ->
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = err,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFFF8A96),
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            // ---- plano de espaço
            when {
                loading -> Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = s("Planejando espaço…", "Planning space…", "Calculando espacio…"),
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                    )
                }

                loadError != null -> Column {
                    Text(
                        text = if (needsPassword && listPassword == null) {
                            s(
                                "Este arquivo é protegido por senha.",
                                "This archive is password-protected.",
                                "Este archivo está protegido con contraseña.",
                            )
                        } else {
                            loadError ?: ""
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFFF8A96),
                    )
                }

                plan != null -> {
                    val p = plan!!
                    DetailRow(
                        label = s("Espaço livre no destino", "Free space at destination", "Espacio libre en el destino"),
                        value = formatSize(p.availableBytes),
                    )
                    DetailRow(
                        label = s("Modo Normal — necessário", "Normal Mode — required", "Modo Normal — necesario"),
                        value = formatSize(p.requiredNormalBytes) +
                            if (p.canExtractNormal) s("  ✓ cabe", "  ✓ fits", "  ✓ cabe")
                            else s("  ✗ NÃO cabe", "  ✗ DOES NOT fit", "  ✗ NO cabe"),
                    )
                    DetailRow(
                        label = s("Modo In-Place — necessário", "In-Place Mode — required", "Modo In-Place — necesario"),
                        value = formatSize(p.requiredInPlaceBytes) +
                            if (p.canExtractInPlace) s("  ✓ cabe", "  ✓ fits", "  ✓ cabe")
                            else s("  ✗ NÃO cabe", "  ✗ DOES NOT fit", "  ✗ NO cabe"),
                    )
                    p.warningMessage?.let { warning ->
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = warning,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFFBBF24),
                        )
                    }
                    if (!spaceOk) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = if (inPlace) {
                                s(
                                    "Espaço insuficiente até para o modo In-Place.",
                                    "Insufficient space even for In-Place mode.",
                                    "Espacio insuficiente incluso para el modo In-Place.",
                                )
                            } else {
                                s(
                                    "Espaço insuficiente no destino (ative o modo In-Place ou libere espaço).",
                                    "Insufficient space at destination (enable In-Place mode or free up space).",
                                    "Espacio insuficiente en el destino (activa el modo In-Place o libera espacio).",
                                )
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFFF8A96),
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            // ---- switches
            val highlightInPlace = plan?.let { !it.canExtractNormal && it.canExtractInPlace && !inPlace } == true
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        if (highlightInPlace) Color(0xFFFBBF24).copy(alpha = 0.08f)
                        else Color.Transparent,
                    )
                    .border(
                        width = if (highlightInPlace) 1.dp else 0.dp,
                        color = if (highlightInPlace) Color(0xFFFBBF24).copy(alpha = 0.45f) else Color.Transparent,
                        shape = RoundedCornerShape(14.dp),
                    )
                    .clickable { inPlace = !inPlace }
                    .padding(horizontal = if (highlightInPlace) 8.dp else 0.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Switch(
                    checked = inPlace,
                    onCheckedChange = { inPlace = it },
                    colors = SwitchDefaults.colors(
                        checkedTrackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.9f),
                        uncheckedTrackColor = Color.White.copy(alpha = 0.10f),
                        uncheckedBorderColor = Color.White.copy(alpha = 0.25f),
                    ),
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = s("Extração In-Place", "In-Place Extraction", "Extracción In-Place"),
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (highlightInPlace) Color(0xFFFBBF24) else TextPrimary,
                        fontWeight = if (highlightInPlace) FontWeight.SemiBold else FontWeight.Normal,
                    )
                    Text(
                        text = if (highlightInPlace) {
                            s(
                                "Recomendado: o espaço livre comporta este modo e o arquivo original é removido ao concluir.",
                                "Recommended: free space fits this mode and the original archive is deleted on completion.",
                                "Recomendado: el espacio libre admite este modo y el archivo original se elimina al terminar.",
                            )
                        } else {
                            s(
                                "Extrai na pasta do próprio arquivo e o remove ao concluir.",
                                "Extracts into the archive's folder and deletes it upon completion.",
                                "Extrae en la carpeta del propio archivo y lo elimina al terminar.",
                            )
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(
                    checked = verifyFirst,
                    onCheckedChange = { verifyFirst = it },
                    colors = SwitchDefaults.colors(
                        checkedTrackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.9f),
                        uncheckedTrackColor = Color.White.copy(alpha = 0.10f),
                        uncheckedBorderColor = Color.White.copy(alpha = 0.25f),
                    ),
                )
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(
                        text = s(
                            "Verificar integridade antes (Verify First)",
                            "Verify integrity first (Verify First)",
                            "Verificar integridad antes (Verify First)",
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary,
                    )
                    Text(
                        text = s(
                            "Passada de CRC antes de gravar qualquer arquivo.",
                            "CRC check pass before writing any file.",
                            "Comprobación CRC antes de escribir cualquier archivo.",
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                    )
                }
            }

            if (!needsPassword) {
            Spacer(Modifier.height(12.dp))

            // ---- senha opcional
            Text(
                text = s(
                    "Senha (apenas se o arquivo tiver entradas criptografadas)",
                    "Password (only if archive has encrypted entries)",
                    "Contraseña (solo si el archivo tiene entradas cifradas)",
                ),
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
            )
            Spacer(Modifier.height(6.dp))
            PasswordGlassField(
                value = password,
                visible = showPassword,
                onValueChange = { password = it },
                onToggleVisible = { showPassword = !showPassword },
            )
            }
        }
    }

    if (showCreateFolder) {
        CreateFolderDialog(
            onDismiss = { showCreateFolder = false },
            onCreate = { folderName ->
                val clean = folderName.trim()
                if (clean.isEmpty() || clean.contains('/') || clean == "." || clean == "..") {
                    folderActionError = tr(
                        "Nome de pasta inválido.",
                        "Invalid folder name.",
                        "Nombre de carpeta no válido.",
                    )
                    showCreateFolder = false
                    return@CreateFolderDialog
                }
                showCreateFolder = false
                scope.launch {
                    val baseDir = destDir.trim().ifEmpty { "/storage/emulated/0" }
                    val newDir = File(baseDir, clean)
                    val ok = withContext(Dispatchers.IO) {
                        newDir.isDirectory || newDir.mkdirs()
                    }
                    if (ok) {
                        destDir = newDir.absolutePath
                        folderActionError = null
                    } else {
                        folderActionError = tr(
                            "Não foi possível criar a pasta em $baseDir",
                            "Could not create folder in $baseDir",
                            "No se pudo crear la carpeta en $baseDir",
                        )
                    }
                }
            },
        )
    }

    if (showFolderPicker) {
        FolderPickerDialog(
            initialDir = destDir.trim().ifEmpty { "/storage/emulated/0" },
            onDismiss = { showFolderPicker = false },
            onSelect = { chosen ->
                destDir = chosen
                folderActionError = null
                showFolderPicker = false
            },
        )
    }
}

/**
 * Seletor de pasta local com navegação por subpastas e criação imediata
 * de "Nova pasta" já entrando na pasta criada.
 */
@Composable
fun FolderPickerDialog(
    initialDir: String,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit,
    title: String? = null,
) {
    val scope = rememberCoroutineScope()
    var currentDir by remember {
        mutableStateOf(
            File(initialDir).takeIf { it.isDirectory }?.absolutePath
                ?: "/storage/emulated/0",
        )
    }
    var subdirs by remember { mutableStateOf<List<File>>(emptyList()) }
    var refreshTick by remember { mutableIntStateOf(0) }
    var showNewFolder by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(currentDir, refreshTick) {
        subdirs = withContext(Dispatchers.IO) {
            File(currentDir)
                .listFiles()
                ?.filter { it.isDirectory && !it.name.startsWith(".") }
                ?.sortedBy { it.name.lowercase() }
                .orEmpty()
        }
    }

    val parentFile = remember(currentDir) { File(currentDir).parentFile }

    GlassDialog(
        onDismiss = onDismiss,
        title = title ?: s("Escolher pasta de destino", "Choose destination folder", "Elegir carpeta de destino"),
        confirmText = s("Selecionar", "Select", "Seleccionar"),
        onConfirm = { onSelect(currentDir) },
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = currentDir,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(8.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlassButton(
                    text = s("Acima", "Up", "Subir"),
                    icon = Icons.Rounded.ArrowUpward,
                    enabled = parentFile != null && currentDir != "/",
                    onClick = {
                        parentFile?.let {
                            currentDir = it.absolutePath
                            errorMsg = null
                        }
                    },
                )
                GlassButton(
                    text = s("Nova pasta", "New folder", "Nueva carpeta"),
                    icon = Icons.Rounded.CreateNewFolder,
                    onClick = {
                        errorMsg = null
                        showNewFolder = true
                    },
                )
            }
            errorMsg?.let { err ->
                Spacer(Modifier.height(6.dp))
                Text(
                    text = err,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFFFF8A96),
                )
            }
            Spacer(Modifier.height(10.dp))
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 160.dp, max = 280.dp)
                    .liquidGlass(RoundedCornerShape(16.dp))
                    .padding(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (subdirs.isEmpty()) {
                    item {
                        Text(
                            text = s("Sem subpastas aqui", "No subfolders here", "Sin subcarpetas aquí"),
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                } else {
                    items(subdirs, key = { it.absolutePath }) { dir ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    currentDir = dir.absolutePath
                                    errorMsg = null
                                }
                                .padding(horizontal = 10.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Folder,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = dir.name,
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }

    if (showNewFolder) {
        CreateFolderDialog(
            onDismiss = { showNewFolder = false },
            onCreate = { folderName ->
                val clean = folderName.trim()
                if (clean.isEmpty() || clean.contains('/') || clean == "." || clean == "..") {
                    errorMsg = tr("Nome de pasta inválido.", "Invalid folder name.", "Nombre de carpeta no válido.")
                    showNewFolder = false
                    return@CreateFolderDialog
                }
                showNewFolder = false
                scope.launch {
                    val target = File(currentDir, clean)
                    val ok = withContext(Dispatchers.IO) {
                        target.isDirectory || target.mkdirs()
                    }
                    if (ok) {
                        currentDir = target.absolutePath
                        refreshTick++
                    } else {
                        errorMsg = tr(
                            "Não foi possível criar a pasta.",
                            "Could not create folder.",
                            "No se pudo crear la carpeta.",
                        )
                    }
                }
            },
        )
    }
}
