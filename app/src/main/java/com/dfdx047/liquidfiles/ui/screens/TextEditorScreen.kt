package com.dfdx047.liquidfiles.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FormatListNumbered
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dfdx047.liquidfiles.ui.EditorUi
import com.dfdx047.liquidfiles.ui.components.GlassButton
import com.dfdx047.liquidfiles.ui.components.GlassChip
import com.dfdx047.liquidfiles.ui.components.GlassIconButton
import com.dfdx047.liquidfiles.ui.components.isCompactHeight
import com.dfdx047.liquidfiles.ui.components.liquidGlass
import com.dfdx047.liquidfiles.ui.dialogs.GlassDialog
import com.dfdx047.liquidfiles.ui.theme.LocalLiquidPalette
import com.dfdx047.liquidfiles.ui.theme.TextPrimary
import com.dfdx047.liquidfiles.ui.theme.TextSecondary
import kotlinx.coroutines.launch

/** Aviso de arquivo grande: acima disso a edição pode ficar lenta. */
const val BIG_FILE_WARN_BYTES = 5L * 1024 * 1024

/**
 * Leitor/editor embutido do LiquidFiles para Texto, XML, Markdown e código.
 *
 * Funciona sobre qualquer backend (Local, Root, Shizuku, SAF) via
 * openInputStream/openOutputStream. Abre em MODO LEITURA (sem teclado);
 * o botão "Editar" ativa a edição. Recursos: pré-visualização de Markdown,
 * fonte monoespaçada, numeração de linhas, quebra de linha e busca no
 * arquivo. Indicador de modificado (*) com confirmação ao sair sem salvar.
 */
@Composable
fun TextEditorScreen(
    editor: EditorUi,
    onSave: (String) -> Unit,
    onClose: () -> Unit,
) {
    val compact = isCompactHeight()
    val palette = LocalLiquidPalette.current
    val keyboard = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()
    val isMd = editor.entry.name.lowercase().endsWith(".md")
    val largeFile = editor.entry.size > BIG_FILE_WARN_BYTES || editor.truncated

    // ------------------------------------------------------------- estado
    var textFieldValue by remember(editor.entry.path) { mutableStateOf(TextFieldValue()) }
    var contentLoaded by remember(editor.entry.path) { mutableStateOf(false) }
    // v0.1.1: arquivo recém-criado (ou vazio) abre direto em Modo Edição
    var isEditing by remember(editor.entry.path) { mutableStateOf(editor.startInEditMode) }
    var showPreview by remember(editor.entry.path) { mutableStateOf(false) }
    var showLineNumbers by remember { mutableStateOf(true) }
    var wrapText by remember { mutableStateOf(false) }
    var fontSizeSp by remember { mutableStateOf(14) }
    var searchVisible by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var matchIndex by remember { mutableStateOf(0) }
    var showExitDialog by remember { mutableStateOf(false) }

    val focusRequester = remember { FocusRequester() }
    val vScroll = rememberScrollState()
    val hScroll = rememberScrollState()
    val density = LocalDensity.current

    val dirty = !editor.loading && editor.error == null && textFieldValue.text != editor.content

    // Carrega o conteúdo quando a leitura terminar
    LaunchedEffect(editor.loading, editor.content) {
        if (!editor.loading && !contentLoaded) {
            textFieldValue = TextFieldValue(editor.content)
            contentLoaded = true
        }
    }

    // v0.1.1: ao entrar em Modo Edição (novo arquivo ou botão "Editar"),
    // foca o campo e sobe o teclado automaticamente — nunca fica sem digitar
    LaunchedEffect(isEditing, contentLoaded, editor.loading) {
        if (isEditing && contentLoaded && !editor.loading) {
            runCatching { focusRequester.requestFocus() }
            keyboard?.show()
        }
    }

    // ------------------------------------------------------------- busca
    val matches = remember(textFieldValue.text, searchQuery) {
        if (searchQuery.isBlank()) emptyList() else {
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
        // Rola aproximadamente até a linha/coluna da ocorrência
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

    // Segue o cursor na horizontal quando a quebra está desligada
    LaunchedEffect(textFieldValue.selection.start, isEditing, wrapText) {
        if (isEditing && !wrapText && textFieldValue.selection.collapsed) {
            val upTo = textFieldValue.text.take(textFieldValue.selection.start)
            val col = upTo.length - upTo.lastIndexOf('\n') - 1
            val charWidthPx = with(density) { (fontSizeSp * 0.62f).sp.toPx() }
            val target = (col * charWidthPx - hScroll.viewportSize * 0.7f).coerceAtLeast(0f).toInt()
            if (target > hScroll.value || target < hScroll.value - hScroll.viewportSize) {
                hScroll.scrollTo(target)
            }
        }
    }

    // Voltar fecha o editor (nunca sai do app); pede confirmação se sujo
    BackHandler(enabled = true) {
        if (dirty) showExitDialog = true else onClose()
    }

    fun requestClose() {
        if (dirty) showExitDialog = true else onClose()
    }

    val monoStyle = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontSize = fontSizeSp.sp,
        lineHeight = (fontSizeSp * 1.45f).sp,
        color = TextPrimary,
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            // v0.1.1: barra superior nunca atrás da câmera/notch; teclado
            // nunca cobre o texto digitado
            .statusBarsPadding()
            .displayCutoutPadding()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        // ------------------------------------------------------ barra superior
        val btnSize = if (compact) 36.dp else 42.dp
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = if (compact) 10.dp else 14.dp,
                    vertical = if (compact) 4.dp else 8.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 8.dp),
        ) {
            GlassIconButton(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "Voltar para os arquivos",
                onClick = { requestClose() },
                size = btnSize,
            )
            Column(Modifier.weight(1f)) {
                Text(
                    text = editor.entry.name + if (dirty) " *" else "",
                    color = TextPrimary,
                    fontWeight = FontWeight.SemiBold,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
                Text(
                    text = editor.entry.path,
                    color = TextSecondary,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
            }
            if (!isEditing) {
                GlassButton(
                    text = "Editar",
                    icon = Icons.Rounded.Edit,
                    // v0.1.1: o LaunchedEffect(isEditing) foca o campo e sobe o teclado
                    onClick = { isEditing = true },
                )
            } else {
                GlassButton(
                    text = "Concluir",
                    icon = Icons.Rounded.Check,
                    onClick = {
                        isEditing = false
                        keyboard?.hide()
                    },
                )
            }
            GlassButton(
                text = "Salvar",
                icon = Icons.Rounded.Save,
                enabled = dirty && !editor.loading,
                fill = dirty,
                contentColor = if (dirty) Color(0xFF04222B) else TextPrimary,
                onClick = {
                    keyboard?.hide()
                    onSave(textFieldValue.text)
                },
            )
        }

        // ------------------------------------------------------ ferramentas
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = if (compact) 10.dp else 14.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ToolChip(
                icon = Icons.Rounded.Search,
                label = "Buscar",
                selected = searchVisible,
                onClick = { searchVisible = !searchVisible },
            )
            if (isMd) {
                ToolChip(
                    icon = Icons.Rounded.Preview,
                    label = if (showPreview) "Código" else "Visualizar",
                    selected = showPreview,
                    onClick = { showPreview = !showPreview },
                )
            }
            ToolChip(
                icon = Icons.Rounded.FormatListNumbered,
                label = "Linhas",
                selected = showLineNumbers && !wrapText,
                enabled = !wrapText,
                onClick = { showLineNumbers = !showLineNumbers },
            )
            ToolChip(
                icon = Icons.Rounded.WrapText,
                label = "Quebra",
                selected = wrapText,
                onClick = { wrapText = !wrapText },
            )
            ToolChip(
                icon = null,
                label = "A−",
                selected = false,
                enabled = fontSizeSp > 11,
                onClick = { fontSizeSp -= 1 },
            )
            ToolChip(
                icon = null,
                label = "A+",
                selected = false,
                enabled = fontSizeSp < 22,
                onClick = { fontSizeSp += 1 },
            )
            if (wrapText && showLineNumbers) {
                Text(
                    text = "nº de linhas exige quebra desligada",
                    color = TextSecondary.copy(alpha = 0.7f),
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(start = 4.dp),
                )
            }
        }

        // ------------------------------------------------------ barra de busca
        if (searchVisible) {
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
                    text = "Buscar",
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
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                            imeAction = androidx.compose.ui.text.input.ImeAction.Search
                        ),
                        keyboardActions = androidx.compose.foundation.text.KeyboardActions(
                            onSearch = { if (matches.isNotEmpty()) goToMatch(matchIndex + 1) }
                        ),
                        modifier = Modifier.fillMaxWidth(),
                        decorationBox = { inner ->
                            Box {
                                if (searchQuery.isEmpty()) {
                                    Text(
                                        text = "Texto no arquivo…",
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
                    color = if (matches.isEmpty() && searchQuery.isNotEmpty())
                        Color(0xFFFF8A96) else TextSecondary,
                    style = MaterialTheme.typography.labelMedium,
                )
                GlassIconButton(
                    icon = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                    contentDescription = "Ocorrência anterior",
                    onClick = { goToMatch(matchIndex - 1) },
                    size = 34.dp,
                    enabled = matches.isNotEmpty(),
                )
                GlassIconButton(
                    icon = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = "Próxima ocorrência",
                    onClick = { goToMatch(matchIndex + 1) },
                    size = 34.dp,
                    enabled = matches.isNotEmpty(),
                )
                GlassIconButton(
                    icon = Icons.Rounded.Close,
                    contentDescription = "Fechar busca",
                    onClick = { searchVisible = false; searchQuery = "" },
                    size = 34.dp,
                )
            }
        }

        // ------------------------------------------------------ aviso de tamanho
        if (largeFile && !editor.loading && editor.error == null) {
            Text(
                text = if (editor.truncated) {
                    "⚠ Arquivo maior que 5 MB — conteúdo truncado em 10 MB para proteger a memória. " +
                        "O salvar grava apenas o trecho carregado."
                } else {
                    "⚠ Arquivo maior que 5 MB — a leitura e a gravação podem ser lentas."
                },
                color = Color(0xFFFBBF24),
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
            )
        }

        // ------------------------------------------------------ corpo
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) {
            when {
                editor.loading -> {
                    Column(
                        Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        CircularProgressIndicator(color = palette.accent)
                        Spacer(Modifier.height(10.dp))
                        Text("Lendo arquivo…", color = TextSecondary, style = MaterialTheme.typography.labelMedium)
                    }
                }
                editor.error != null -> {
                    Column(
                        Modifier.align(Alignment.Center).padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = "Não foi possível abrir o arquivo",
                            color = Color(0xFFFF8A96),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = editor.error ?: "",
                            color = TextSecondary,
                            style = MaterialTheme.typography.labelSmall,
                        )
                        Spacer(Modifier.height(14.dp))
                        GlassButton(text = "Fechar editor", onClick = onClose)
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
                    // Corpo do editor (fonte monoespaçada)
                    if (wrapText) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .verticalScroll(vScroll),
                        ) {
                            BasicTextField(
                                value = textFieldValue,
                                onValueChange = { textFieldValue = it },
                                readOnly = !isEditing,
                                textStyle = monoStyle,
                                cursorBrush = SolidColor(palette.accent),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    // v0.1.1: área clicável mínima generosa p/ tocar e digitar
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
                                val lineCount = textFieldValue.text.count { it == '\n' } + 1
                                val gutterWidth = 10.dp + (lineCount.toString().length * 9).dp
                                Column(
                                    modifier = Modifier
                                        .width(gutterWidth)
                                        .padding(top = 10.dp, end = 8.dp),
                                    horizontalAlignment = Alignment.End,
                                ) {
                                    for (n in 1..lineCount) {
                                        Text(
                                            text = "$n",
                                            color = TextSecondary.copy(alpha = 0.55f),
                                            style = monoStyle.copy(color = TextSecondary.copy(alpha = 0.55f)),
                                            modifier = Modifier.fillMaxWidth(),
                                            textAlign = androidx.compose.ui.text.style.TextAlign.End,
                                        )
                                    }
                                }
                            }
                            Box(Modifier.horizontalScroll(hScroll)) {
                                BasicTextField(
                                    value = textFieldValue,
                                    onValueChange = { textFieldValue = it },
                                    readOnly = !isEditing,
                                    textStyle = monoStyle,
                                    cursorBrush = SolidColor(palette.accent),
                                    modifier = Modifier
                                        // v0.1.1: área clicável mínima generosa p/ tocar e digitar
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
    }

    // ------------------------------------------------------ sair sem salvar
    if (showExitDialog) {
        GlassDialog(
            onDismiss = { showExitDialog = false },
            title = "Descartar alterações?",
            confirmText = "Descartar",
            danger = true,
            onConfirm = {
                showExitDialog = false
                onClose()
            },
        ) {
            Text(
                text = "\"${editor.entry.name}\" tem alterações não salvas. " +
                    "Se sair agora, elas serão perdidas.",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Dica: use o botão \"Salvar\" na barra superior antes de sair.",
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary.copy(alpha = 0.7f),
            )
        }
    }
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
            .padding(horizontal = 12.dp, vertical = 7.dp),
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