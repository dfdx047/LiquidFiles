// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FormatListNumbered
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Preview
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.WrapText
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dfdx047.liquidfiles.data.backend.BackendEntry
import com.dfdx047.liquidfiles.data.backend.BackendMode
import com.dfdx047.liquidfiles.data.backend.BackendRouter
import com.dfdx047.liquidfiles.ui.components.GlassButton
import com.dfdx047.liquidfiles.ui.components.GlassIconButton
import com.dfdx047.liquidfiles.ui.components.isCompactHeight
import com.dfdx047.liquidfiles.ui.components.liquidGlass
import com.dfdx047.liquidfiles.ui.dialogs.GlassDialog
import com.dfdx047.liquidfiles.ui.i18n.s
import com.dfdx047.liquidfiles.ui.i18n.tr
import com.dfdx047.liquidfiles.ui.theme.LocalLiquidPalette
import com.dfdx047.liquidfiles.ui.theme.TextPrimary
import com.dfdx047.liquidfiles.ui.theme.TextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.text.DecimalFormat

/** Limite acima do qual o arquivo abre em modo Somente Leitura (512 KB iniciais). */
const val LARGE_FILE_THRESHOLD_BYTES = 2L * 1024 * 1024

/** Trecho máximo carregado para visualização em arquivos > 2 MB. */
const val LARGE_FILE_PREVIEW_BYTES = 512 * 1024

private data class EditorLoadResult(
    val content: String,
    val isReadOnlyLargeFile: Boolean,
)

/**
 * Leitor/editor embutido em Liquid Glass para Texto, XML, Markdown e código.
 *
 * Lê e grava diretamente via [BackendRouter] em [Dispatchers.IO] (suportando
 * armazenamento local, pastas SAF de outros apps, Root e Shizuku). Arquivos
 * maiores que 2 MB abrem automaticamente em modo Somente Leitura (primeiros
 * 512 KB) para proteger a memória.
 */
@Composable
fun TextEditorScreen(
    entry: BackendEntry,
    backendMode: BackendMode = BackendMode.LOCAL,
    safRootId: String? = null,
    startInEditMode: Boolean = false,
    onSaved: () -> Unit = {},
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val compact = isCompactHeight()
    val palette = LocalLiquidPalette.current
    val keyboard = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()
    val isMd = entry.name.lowercase().endsWith(".md")
    val numberFmt = remember { DecimalFormat("#,##0") }

    // ------------------------------------------------------------- estado de IO
    var isLoading by remember(entry.path, backendMode, safRootId) { mutableStateOf(true) }
    var loadError by remember(entry.path, backendMode, safRootId) { mutableStateOf<String?>(null) }
    var originalContent by remember(entry.path, backendMode, safRootId) { mutableStateOf("") }
    var textFieldValue by remember(entry.path, backendMode, safRootId) { mutableStateOf(TextFieldValue()) }
    var isReadOnlyLargeFile by remember(entry.path, backendMode, safRootId) { mutableStateOf(false) }

    var isSaving by remember(entry.path, backendMode, safRootId) { mutableStateOf(false) }
    var saveFeedback by remember(entry.path, backendMode, safRootId) { mutableStateOf<String?>(null) }
    var saveError by remember(entry.path, backendMode, safRootId) { mutableStateOf<String?>(null) }

    // ------------------------------------------------------------- estado de edição/UI
    var isEditing by remember(entry.path, backendMode, safRootId) { mutableStateOf(startInEditMode) }
    var showPreview by remember(entry.path, backendMode, safRootId) { mutableStateOf(false) }
    var showLineNumbers by remember { mutableStateOf(true) }
    var wrapText by remember { mutableStateOf(false) }
    var fontSizeSp by remember { mutableIntStateOf(14) }
    var searchVisible by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var matchIndex by remember { mutableIntStateOf(0) }
    var showExitDialog by remember { mutableStateOf(false) }

    val focusRequester = remember { FocusRequester() }
    val vScroll = rememberScrollState()
    val hScroll = rememberScrollState()
    val density = LocalDensity.current

    val isDirty = !isLoading &&
        loadError == null &&
        !isReadOnlyLargeFile &&
        textFieldValue.text != originalContent

    // Leitura assíncrona via BackendRouter em Dispatchers.IO
    LaunchedEffect(entry.path, backendMode, safRootId) {
        isLoading = true
        loadError = null
        saveError = null
        saveFeedback = null
        val outcome = withContext(Dispatchers.IO) {
            runCatching {
                val router = BackendRouter(context.applicationContext)
                val backend = router.backendFor(backendMode, safRootId)
                    ?: throw IOException(
                        tr(
                            "Backend indisponível para ${entry.name}",
                            "Backend unavailable for ${entry.name}",
                            "Backend no disponible para ${entry.name}",
                        ),
                    )
                try {
                    val knownSize = entry.size.takeIf { it >= 0L }
                        ?: backend.stat(entry.path)?.size
                        ?: -1L
                    val input = backend.openInputStream(entry.path)
                        ?: throw IOException(
                            tr(
                                "Não foi possível abrir o arquivo",
                                "Could not open file",
                                "No se pudo abrir el archivo",
                            ),
                        )

                    input.use { stream ->
                        if (knownSize > LARGE_FILE_THRESHOLD_BYTES) {
                            val bytes = readAtMost(stream, LARGE_FILE_PREVIEW_BYTES)
                            EditorLoadResult(
                                content = String(bytes, Charsets.UTF_8),
                                isReadOnlyLargeFile = true,
                            )
                        } else {
                            val limit = LARGE_FILE_THRESHOLD_BYTES.toInt() + 1
                            val bytes = readAtMost(stream, limit)
                            if (bytes.size > LARGE_FILE_THRESHOLD_BYTES) {
                                EditorLoadResult(
                                    content = String(bytes, 0, LARGE_FILE_PREVIEW_BYTES, Charsets.UTF_8),
                                    isReadOnlyLargeFile = true,
                                )
                            } else {
                                EditorLoadResult(
                                    content = String(bytes, Charsets.UTF_8),
                                    isReadOnlyLargeFile = false,
                                )
                            }
                        }
                    }
                } finally {
                    backend.close()
                }
            }
        }
        outcome
            .onSuccess { loaded ->
                originalContent = loaded.content
                textFieldValue = TextFieldValue(loaded.content)
                isReadOnlyLargeFile = loaded.isReadOnlyLargeFile
                if (loaded.isReadOnlyLargeFile) {
                    isEditing = false
                } else if (startInEditMode) {
                    isEditing = true
                }
                isLoading = false
            }
            .onFailure { err ->
                loadError = err.message ?: tr(
                    "Não foi possível ler o arquivo",
                    "Could not read file",
                    "No se pudo leer el archivo",
                )
                isLoading = false
            }
    }

    // Foca e exibe teclado ao entrar em Modo Edição
    LaunchedEffect(isEditing, isLoading, isReadOnlyLargeFile) {
        if (isEditing && !isLoading && !isReadOnlyLargeFile && loadError == null) {
            runCatching { focusRequester.requestFocus() }
            keyboard?.show()
        }
    }

    // Limpa o feedback "Salvo" automaticamente
    LaunchedEffect(saveFeedback) {
        if (saveFeedback != null) {
            delay(1800)
            saveFeedback = null
        }
    }

    fun saveFile() {
        if (!isDirty || isSaving || isReadOnlyLargeFile) return
        val contentToSave = textFieldValue.text
        keyboard?.hide()
        scope.launch {
            isSaving = true
            saveError = null
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val router = BackendRouter(context.applicationContext)
                    val backend = router.backendFor(backendMode, safRootId)
                        ?: throw IOException(
                            tr("Backend indisponível", "Backend unavailable", "Backend no disponible"),
                        )
                    try {
                        val output = backend.openOutputStream(entry.path, append = false)
                            ?: throw IOException(
                                tr(
                                    "Não foi possível abrir o arquivo para escrita",
                                    "Could not open file for writing",
                                    "No se pudo abrir el archivo para escritura",
                                ),
                            )
                        output.use { stream ->
                            stream.write(contentToSave.toByteArray(Charsets.UTF_8))
                            stream.flush()
                        }
                    } finally {
                        backend.close()
                    }
                }
            }
            isSaving = false
            res
                .onSuccess {
                    originalContent = contentToSave
                    saveFeedback = tr("Salvo", "Saved", "Guardado")
                    onSaved()
                }
                .onFailure { err ->
                    saveError = err.message ?: tr(
                        "Falha ao salvar o arquivo",
                        "Failed to save file",
                        "Error al guardar el archivo",
                    )
                }
        }
    }

    // ------------------------------------------------------------- busca no texto
    val matches = remember(textFieldValue.text, searchQuery) {
        if (searchQuery.isBlank()) {
            emptyList()
        } else {
            val hay = textFieldValue.text.lowercase()
            val needle = searchQuery.lowercase()
            buildList {
                var idx = hay.indexOf(needle)
                while (idx >= 0) {
                    add(idx)
                    idx = hay.indexOf(needle, idx + needle.length)
                }
            }
        }
    }
    LaunchedEffect(searchQuery) { matchIndex = 0 }

    fun goToMatch(index: Int) {
        if (matches.isEmpty()) return
        val i = ((index % matches.size) + matches.size) % matches.size
        matchIndex = i
        val start = matches[i]
        textFieldValue = textFieldValue.copy(
            selection = TextRange(start, start + searchQuery.length)
        )
        val upTo = textFieldValue.text.take(start)
        val line = upTo.count { it == '\n' }
        val col = upTo.length - upTo.lastIndexOf('\n') - 1
        val lineHeightPx = with(density) { (fontSizeSp * 1.45f).sp.toPx() }
        val charWidthPx = with(density) { (fontSizeSp * 0.62f).sp.toPx() }
        scope.launch {
            vScroll.animateScrollTo(
                (line * lineHeightPx - vScroll.viewportSize / 3f).coerceAtLeast(0f).toInt()
            )
            if (!wrapText) {
                hScroll.scrollTo(
                    (col * charWidthPx - hScroll.viewportSize * 0.4f).coerceAtLeast(0f).toInt()
                )
            }
        }
    }

    // Segue o cursor na horizontal quando a quebra de linha está desligada
    LaunchedEffect(textFieldValue.selection.start, isEditing, wrapText) {
        if (isEditing && !wrapText && textFieldValue.selection.collapsed) {
            val upTo = textFieldValue.text.take(textFieldValue.selection.start)
            val col = upTo.length - upTo.lastIndexOf('\n') - 1
            val charWidthPx = with(density) { (fontSizeSp * 0.62f).sp.toPx() }
            val cursorX = col * charWidthPx
            val viewWidth = hScroll.viewportSize
            if (viewWidth > 0) {
                if (cursorX < hScroll.value) {
                    hScroll.scrollTo((cursorX - 32f).coerceAtLeast(0f).toInt())
                } else if (cursorX > hScroll.value + viewWidth - 48f) {
                    hScroll.scrollTo((cursorX - viewWidth * 0.7f).coerceAtLeast(0f).toInt())
                }
            }
        }
    }

    fun requestClose() {
        if (isDirty) showExitDialog = true else onClose()
    }

    BackHandler(enabled = true) {
        requestClose()
    }

    val monoStyle = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontSize = fontSizeSp.sp,
        lineHeight = (fontSizeSp * 1.45f).sp,
        color = TextPrimary,
    )

    val lineCount = remember(textFieldValue.text) {
        if (textFieldValue.text.isEmpty()) 0 else textFieldValue.text.count { it == '\n' } + 1
    }
    val charCount = textFieldValue.text.length

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .displayCutoutPadding()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        // ------------------------------------------------------ barra superior liquidGlass
        val btnSize = if (compact) 34.dp else 38.dp
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = if (compact) 10.dp else 14.dp,
                    vertical = if (compact) 4.dp else 8.dp,
                )
                .liquidGlass(RoundedCornerShape(22.dp))
                .padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            GlassIconButton(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = s(
                    "Voltar para os arquivos",
                    "Back to files",
                    "Volver a los archivos",
                ),
                onClick = { requestClose() },
                size = btnSize,
            )
            Column(Modifier.weight(1f)) {
                Text(
                    text = if (isDirty) "${entry.name} •" else entry.name,
                    color = TextPrimary,
                    fontWeight = FontWeight.SemiBold,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = saveFeedback ?: if (isReadOnlyLargeFile) {
                        s("Somente leitura", "Read-only", "Solo lectura")
                    } else {
                        entry.path
                    },
                    color = when {
                        saveFeedback != null -> Color(0xFF4ADE80)
                        isReadOnlyLargeFile -> Color(0xFFFBBF24)
                        else -> TextSecondary
                    },
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            GlassIconButton(
                icon = Icons.Rounded.WrapText,
                contentDescription = s("Quebra de linha", "Word wrap", "Ajuste de línea"),
                onClick = { wrapText = !wrapText },
                size = btnSize,
                tint = if (wrapText) palette.accent else TextPrimary,
            )
            GlassIconButton(
                icon = Icons.Rounded.Search,
                contentDescription = s("Buscar no texto", "Search in text", "Buscar en el texto"),
                onClick = { searchVisible = !searchVisible },
                size = btnSize,
                tint = if (searchVisible) palette.accent else TextPrimary,
            )
            GlassIconButton(
                icon = Icons.Rounded.Save,
                contentDescription = if (isSaving) {
                    s("Salvando…", "Saving…", "Guardando…")
                } else {
                    s("Salvar", "Save", "Guardar")
                },
                enabled = isDirty && !isLoading && !isSaving && !isReadOnlyLargeFile,
                size = btnSize,
                tint = if (isDirty && !isSaving) palette.accent else TextPrimary,
                onClick = { saveFile() },
            )
        }

        // ------------------------------------------------------ barra secundária de ferramentas
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = if (compact) 10.dp else 14.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!isReadOnlyLargeFile) {
                ToolChip(
                    icon = if (isEditing) Icons.Rounded.Check else Icons.Rounded.Edit,
                    label = if (isEditing) s("Concluir", "Done", "Listo") else s("Editar", "Edit", "Editar"),
                    selected = isEditing,
                    onClick = {
                        if (isEditing) {
                            isEditing = false
                            keyboard?.hide()
                        } else {
                            showPreview = false
                            isEditing = true
                        }
                    },
                )
            } else {
                ToolChip(
                    icon = Icons.Rounded.Lock,
                    label = s("Somente leitura", "Read-only", "Solo lectura"),
                    selected = true,
                    enabled = false,
                    onClick = {},
                )
            }
            if (isMd) {
                ToolChip(
                    icon = Icons.Rounded.Preview,
                    label = if (showPreview) {
                        s("Código", "Code", "Código")
                    } else {
                        s("Visualizar", "Preview", "Vista previa")
                    },
                    selected = showPreview,
                    onClick = { showPreview = !showPreview },
                )
            }
            ToolChip(
                icon = Icons.Rounded.FormatListNumbered,
                label = s("Linhas", "Lines", "Líneas"),
                selected = showLineNumbers && !wrapText,
                enabled = !wrapText,
                onClick = { showLineNumbers = !showLineNumbers },
            )
            ToolChip(
                icon = null,
                label = "−",
                selected = false,
                enabled = fontSizeSp > 10,
                onClick = { fontSizeSp -= 1 },
            )
            Text(
                text = "${fontSizeSp}sp",
                color = TextSecondary,
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(horizontal = 2.dp),
            )
            ToolChip(
                icon = null,
                label = "+",
                selected = false,
                enabled = fontSizeSp < 24,
                onClick = { fontSizeSp += 1 },
            )
        }

        // ------------------------------------------------------ barra de busca
        AnimatedVisibility(visible = searchVisible) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = if (compact) 10.dp else 14.dp, vertical = 4.dp)
                    .liquidGlass(RoundedCornerShape(16.dp))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = s("Buscar", "Find", "Buscar"),
                    color = TextSecondary,
                    style = MaterialTheme.typography.labelMedium,
                )
                Box(Modifier.weight(1f)) {
                    BasicTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        singleLine = true,
                        cursorBrush = SolidColor(palette.accent),
                        textStyle = TextStyle(color = TextPrimary, fontSize = 14.sp),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = { if (matches.isNotEmpty()) goToMatch(matchIndex + 1) }
                        ),
                        modifier = Modifier.fillMaxWidth(),
                        decorationBox = { inner ->
                            Box {
                                if (searchQuery.isEmpty()) {
                                    Text(
                                        text = s(
                                            "Texto no arquivo…",
                                            "Text in file…",
                                            "Texto en el archivo…",
                                        ),
                                        color = TextSecondary.copy(alpha = 0.6f),
                                        style = TextStyle(fontSize = 14.sp),
                                    )
                                }
                                inner()
                            }
                        },
                    )
                }
                Text(
                    text = if (matches.isEmpty()) "0/0" else "${matchIndex + 1}/${matches.size}",
                    color = if (matches.isEmpty() && searchQuery.isNotEmpty()) {
                        Color(0xFFFF8A96)
                    } else {
                        TextSecondary
                    },
                    style = MaterialTheme.typography.labelMedium,
                )
                GlassIconButton(
                    icon = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                    contentDescription = s("Ocorrência anterior", "Previous match", "Coincidencia anterior"),
                    onClick = { goToMatch(matchIndex - 1) },
                    size = 34.dp,
                    enabled = matches.isNotEmpty(),
                )
                GlassIconButton(
                    icon = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = s("Próxima ocorrência", "Next match", "Siguiente coincidencia"),
                    onClick = { goToMatch(matchIndex + 1) },
                    size = 34.dp,
                    enabled = matches.isNotEmpty(),
                )
                GlassIconButton(
                    icon = Icons.Rounded.Close,
                    contentDescription = s("Fechar busca", "Close search", "Cerrar búsqueda"),
                    onClick = { searchVisible = false; searchQuery = "" },
                    size = 34.dp,
                )
            }
        }

        // ------------------------------------------------------ avisos (arquivo > 2 MB / erro ao salvar)
        if (isReadOnlyLargeFile && !isLoading && loadError == null) {
            Text(
                text = s(
                    "Arquivo maior que 2 MB — aberto em modo Somente Leitura (exibindo os primeiros 512 KB para proteger a memória).",
                    "File larger than 2 MB — opened in Read-Only mode (showing the first 512 KB to protect memory).",
                    "Archivo mayor de 2 MB — abierto en modo Solo lectura (mostrando los primeros 512 KB para proteger la memoria).",
                ),
                color = Color(0xFFFBBF24),
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = if (compact) 12.dp else 16.dp, vertical = 4.dp)
                    .background(Color(0xFFFBBF24).copy(alpha = 0.12f), RoundedCornerShape(12.dp))
                    .border(1.dp, Color(0xFFFBBF24).copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }

        saveError?.let { err ->
            Text(
                text = err,
                color = Color(0xFFFF8A96),
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 3.dp),
            )
        }

        // ------------------------------------------------------ corpo do editor
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) {
            when {
                isLoading -> {
                    Column(
                        Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        CircularProgressIndicator(color = palette.accent)
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = s("Lendo arquivo…", "Reading file…", "Leyendo archivo…"),
                            color = TextSecondary,
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
                loadError != null -> {
                    Column(
                        Modifier
                            .align(Alignment.Center)
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = s(
                                "Não foi possível abrir o arquivo",
                                "Could not open file",
                                "No se pudo abrir el archivo",
                            ),
                            color = Color(0xFFFF8A96),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = loadError.orEmpty(),
                            color = TextSecondary,
                            style = MaterialTheme.typography.labelSmall,
                        )
                        Spacer(Modifier.height(14.dp))
                        GlassButton(text = s("Fechar editor", "Close editor", "Cerrar editor"), onClick = onClose)
                    }
                }
                showPreview && isMd -> {
                    MarkdownPreview(
                        text = textFieldValue.text,
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(vScroll),
                    )
                }
                else -> {
                    val effectiveReadOnly = !isEditing || isReadOnlyLargeFile
                    if (wrapText) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .verticalScroll(vScroll),
                        ) {
                            BasicTextField(
                                value = textFieldValue,
                                onValueChange = { if (!isReadOnlyLargeFile) textFieldValue = it },
                                readOnly = effectiveReadOnly,
                                textStyle = monoStyle,
                                cursorBrush = SolidColor(palette.accent),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 300.dp)
                                    .focusRequester(focusRequester)
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                            )
                        }
                    } else {
                        Row(
                            Modifier
                                .fillMaxSize()
                                .verticalScroll(vScroll),
                        ) {
                            if (showLineNumbers) {
                                val visualLines = lineCount.coerceAtLeast(1)
                                val digits = visualLines.toString().length
                                val gutterWidth = 14.dp + (digits * (fontSizeSp * 0.65f)).dp
                                val gutterText = remember(visualLines) {
                                    (1..visualLines).joinToString("\n")
                                }
                                Text(
                                    text = gutterText,
                                    color = TextSecondary.copy(alpha = 0.55f),
                                    style = monoStyle.copy(color = TextSecondary.copy(alpha = 0.55f)),
                                    textAlign = TextAlign.End,
                                    modifier = Modifier
                                        .width(gutterWidth)
                                        .padding(top = 10.dp, bottom = 40.dp, end = 8.dp),
                                )
                            }
                            Box(Modifier.horizontalScroll(hScroll)) {
                                BasicTextField(
                                    value = textFieldValue,
                                    onValueChange = { if (!isReadOnlyLargeFile) textFieldValue = it },
                                    readOnly = effectiveReadOnly,
                                    textStyle = monoStyle,
                                    cursorBrush = SolidColor(palette.accent),
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 300.dp)
                                        .focusRequester(focusRequester)
                                        .padding(
                                            start = if (showLineNumbers) 0.dp else 16.dp,
                                            end = 24.dp,
                                            top = 10.dp,
                                            bottom = 40.dp,
                                        ),
                                )
                            }
                        }
                    }
                }
            }
        }

        // ------------------------------------------------------ barra de status inferior
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = if (compact) 10.dp else 14.dp,
                    vertical = if (compact) 4.dp else 8.dp,
                )
                .liquidGlass(RoundedCornerShape(16.dp))
                .padding(horizontal = 14.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = s(
                    "${numberFmt.format(lineCount)} linhas · ${numberFmt.format(charCount)} caracteres",
                    "${numberFmt.format(lineCount)} lines · ${numberFmt.format(charCount)} chars",
                    "${numberFmt.format(lineCount)} líneas · ${numberFmt.format(charCount)} caracteres",
                ),
                color = TextSecondary,
                style = MaterialTheme.typography.labelSmall,
            )
            Text(
                text = if (isReadOnlyLargeFile) {
                    s("UTF-8 · Somente leitura", "UTF-8 · Read-only", "UTF-8 · Solo lectura")
                } else {
                    "UTF-8"
                },
                color = if (isReadOnlyLargeFile) Color(0xFFFBBF24) else MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
            )
        }
    }

    // ------------------------------------------------------ sair sem salvar
    if (showExitDialog) {
        GlassDialog(
            onDismiss = { showExitDialog = false },
            title = s("Descartar alterações?", "Discard changes?", "¿Descartar cambios?"),
            confirmText = s("Descartar", "Discard", "Descartar"),
            danger = true,
            onConfirm = {
                showExitDialog = false
                onClose()
            },
        ) {
            Text(
                text = s(
                    "\"${entry.name}\" tem alterações não salvas. Se sair agora, elas serão perdidas.",
                    "\"${entry.name}\" has unsaved changes. If you leave now, they will be lost.",
                    "\"${entry.name}\" tiene cambios sin guardar. Si sales ahora, se perderán.",
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = s(
                    "Dica: use o botão \"Salvar\" na barra superior antes de sair.",
                    "Tip: use the \"Save\" button in the top bar before closing.",
                    "Consejo: usa el botón \"Guardar\" en la barra superior antes de salir.",
                ),
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary.copy(alpha = 0.7f),
            )
        }
    }
}

private fun readAtMost(stream: java.io.InputStream, maxBytes: Int): ByteArray {
    val buffer = ByteArray(32 * 1024)
    val out = ByteArrayOutputStream()
    var remaining = maxBytes
    while (remaining > 0) {
        val read = stream.read(buffer, 0, minOf(buffer.size, remaining))
        if (read <= 0) break
        out.write(buffer, 0, read)
        remaining -= read
    }
    return out.toByteArray()
}

/** Chip compacto das ferramentas do editor. */
@Composable
private fun ToolChip(
    icon: ImageVector?,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    val palette = LocalLiquidPalette.current
    val shape = RoundedCornerShape(50)
    Row(
        modifier = Modifier
            .liquidGlass(shape)
            .then(
                if (selected) {
                    Modifier
                        .background(palette.accent.copy(alpha = 0.16f), shape)
                        .border(1.dp, palette.accent.copy(alpha = 0.55f), shape)
                } else {
                    Modifier
                }
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        val tint = when {
            !enabled -> Color.White.copy(alpha = 0.3f)
            selected -> palette.accent
            else -> TextPrimary
        }
        if (icon != null) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(15.dp))
        }
        Text(
            text = label,
            color = tint,
            style = MaterialTheme.typography.labelMedium,
        )
    }
}
