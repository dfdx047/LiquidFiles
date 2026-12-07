package com.dfdx047.liquidfiles.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dfdx047.liquidfiles.ui.components.liquidGlass
import com.dfdx047.liquidfiles.ui.theme.LocalLiquidPalette
import com.dfdx047.liquidfiles.ui.theme.TextPrimary
import com.dfdx047.liquidfiles.ui.theme.TextSecondary

// ---------------------------------------------------------------------- blocos

/** Blocos de um Markdown simples (títulos, listas, citações, código…). */
private sealed interface MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Paragraph(val text: String) : MdBlock
    data class Bullet(val text: String) : MdBlock
    data class Numbered(val number: String, val text: String) : MdBlock
    data class Quote(val text: String) : MdBlock
    data class CodeBlock(val code: String) : MdBlock
    data object Hr : MdBlock
}

private val HeadingRe = Regex("^\\s{0,3}(#{1,6})\\s+(.*)$")
private val QuoteRe = Regex("^\\s{0,3}>\\s?(.*)$")
private val BulletRe = Regex("^(\\s*)[-*+]\\s+(.*)$")
private val NumberedRe = Regex("^(\\s*)(\\d+)[.)]\\s+(.*)$")
private val HrRe = Regex("^\\s{0,3}([-*_])\\s*(\\1\\s*){2,}$")
private val FenceRe = Regex("^\\s{0,3}```")

/** Converte o texto Markdown em blocos renderizáveis. */
private fun parseMarkdownBlocks(md: String): List<MdBlock> {
    val out = mutableListOf<MdBlock>()
    val lines = md.split("\n")
    val para = StringBuilder()
    fun flushPara() {
        if (para.isNotBlank()) {
            out.add(MdBlock.Paragraph(para.toString().trim()))
            para.clear()
        }
    }
    var i = 0
    while (i < lines.size) {
        val line = lines[i]
        when {
            FenceRe.containsMatchIn(line) -> {
                flushPara()
                val sb = StringBuilder()
                i++
                while (i < lines.size && !FenceRe.containsMatchIn(lines[i])) {
                    sb.appendLine(lines[i])
                    i++
                }
                i++ // pula a cerca de fechamento
                out.add(MdBlock.CodeBlock(sb.toString().trimEnd()))
                continue
            }
            line.isBlank() -> { flushPara(); i++; continue }
            HrRe.matches(line) -> { flushPara(); out.add(MdBlock.Hr); i++; continue }
        }
        val heading = HeadingRe.find(line)
        val quote = if (heading == null) QuoteRe.find(line) else null
        val bullet = if (heading == null && quote == null) BulletRe.find(line) else null
        val numbered = if (heading == null && quote == null && bullet == null) NumberedRe.find(line) else null
        when {
            heading != null -> {
                flushPara()
                out.add(MdBlock.Heading(heading.groupValues[1].length, heading.groupValues[2].trim()))
            }
            quote != null -> {
                flushPara()
                out.add(MdBlock.Quote(quote.groupValues[1].trim()))
            }
            bullet != null -> {
                flushPara()
                out.add(MdBlock.Bullet(bullet.groupValues[2].trim()))
            }
            numbered != null -> {
                flushPara()
                out.add(MdBlock.Numbered(numbered.groupValues[2], numbered.groupValues[3].trim()))
            }
            else -> para.appendLine(line.trim())
        }
        i++
    }
    flushPara()
    return out
}

// ---------------------------------------------------------------------- inline

/** Aplica negrito (duplo asterisco), itálico (asterisco ou underscore) e código (crase). */
private fun inlineMd(text: String, base: androidx.compose.ui.text.TextStyle): AnnotatedString =
    buildAnnotatedString {
        var i = 0
        val codeBg = Color.White.copy(alpha = 0.09f)
        while (i < text.length) {
            when {
                text.startsWith("**", i) -> {
                    val end = text.indexOf("**", i + 2)
                    if (end > i) {
                        pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
                        append(text.substring(i + 2, end))
                        pop()
                        i = end + 2
                        continue
                    }
                }
                text.startsWith("*", i) &&
                    i + 1 < text.length && text[i + 1] != ' ' -> {
                    val end = text.indexOf('*', i + 1)
                    if (end > i + 1) {
                        pushStyle(SpanStyle(fontStyle = androidx.compose.ui.text.font.FontStyle.Italic))
                        append(text.substring(i + 1, end))
                        pop()
                        i = end + 1
                        continue
                    }
                }
                text.startsWith("_", i) &&
                    (i == 0 || !text[i - 1].isLetterOrDigit()) &&
                    i + 1 < text.length && text[i + 1] != ' ' -> {
                    var end = text.indexOf('_', i + 1)
                    while (end > i + 1 && end + 1 < text.length && text[end + 1].isLetterOrDigit()) {
                        end = text.indexOf('_', end + 1)
                    }
                    if (end > i + 1 && (end + 1 == text.length || !text[end + 1].isLetterOrDigit())) {
                        pushStyle(SpanStyle(fontStyle = androidx.compose.ui.text.font.FontStyle.Italic))
                        append(text.substring(i + 1, end))
                        pop()
                        i = end + 1
                        continue
                    }
                }
                text.startsWith("`", i) -> {
                    val end = text.indexOf("`", i + 1)
                    if (end > i) {
                        pushStyle(
                            SpanStyle(
                                fontFamily = FontFamily.Monospace,
                                background = codeBg,
                                fontSize = (base.fontSize.value * 0.92f).sp,
                            )
                        )
                        append(text.substring(i + 1, end))
                        pop()
                        i = end + 1
                        continue
                    }
                }
            }
            append(text[i])
            i++
        }
    }

private fun androidx.compose.ui.text.TextStyle.toSpanStyle(): SpanStyle = SpanStyle(
    fontFamily = fontFamily,
    fontWeight = fontWeight,
    fontSize = fontSize,
    color = color,
)

// ---------------------------------------------------------------------- preview

/**
 * Pré-visualização formatada de Markdown em Compose: títulos (#, ##, ###…),
 * negrito, itálico, listas, citações, blocos de código e separadores.
 */
@Composable
fun MarkdownPreview(text: String, modifier: Modifier = Modifier) {
    val palette = LocalLiquidPalette.current
    val blocks = remember(text) { parseMarkdownBlocks(text) }
    Column(modifier = modifier.padding(horizontal = 18.dp, vertical = 12.dp)) {
        blocks.forEach { block ->
            when (block) {
                is MdBlock.Heading -> {
                    val size = when (block.level) {
                        1 -> 26.sp; 2 -> 22.sp; 3 -> 19.sp
                        4 -> 17.sp; 5 -> 15.sp; else -> 14.sp
                    }
                    Text(
                        text = inlineMd(block.text, bodyStyle().copy(fontSize = size)),
                        color = if (block.level <= 2) palette.accent else TextPrimary,
                        fontSize = size,
                        lineHeight = (size.value * 1.3f).sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = if (block.level == 1) 4.dp else 10.dp, bottom = 2.dp),
                    )
                }
                is MdBlock.Paragraph -> Text(
                    text = inlineMd(block.text, bodyStyle()),
                    color = TextPrimary,
                    modifier = Modifier.padding(vertical = 3.dp),
                )
                is MdBlock.Bullet -> Row(Modifier.padding(start = 6.dp, top = 2.dp, bottom = 2.dp)) {
                    Text("•", color = palette.accent, modifier = Modifier.width(18.dp))
                    Text(text = inlineMd(block.text, bodyStyle()), color = TextPrimary)
                }
                is MdBlock.Numbered -> Row(Modifier.padding(start = 6.dp, top = 2.dp, bottom = 2.dp)) {
                    Text("${block.number}.", color = palette.accent, modifier = Modifier.width(26.dp))
                    Text(text = inlineMd(block.text, bodyStyle()), color = TextPrimary)
                }
                is MdBlock.Quote -> Row(
                    Modifier
                        .padding(vertical = 4.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.accent.copy(alpha = 0.07f)),
                ) {
                    Box(Modifier.width(3.dp).height(20.dp).background(palette.accent.copy(alpha = 0.6f)))
                    Text(
                        text = inlineMd(block.text, bodyStyle().copy(color = TextSecondary)),
                        color = TextSecondary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
                is MdBlock.CodeBlock -> Box(
                    Modifier
                        .padding(vertical = 6.dp)
                        .fillMaxWidth()
                        .liquidGlass(RoundedCornerShape(12.dp))
                        .padding(12.dp),
                ) {
                    Text(
                        text = block.code,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 13.sp,
                        color = TextPrimary,
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                    )
                }
                MdBlock.Hr -> HorizontalDivider(
                    color = Color.White.copy(alpha = 0.14f),
                    thickness = 1.dp,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun bodyStyle(): androidx.compose.ui.text.TextStyle =
    MaterialTheme.typography.bodyLarge