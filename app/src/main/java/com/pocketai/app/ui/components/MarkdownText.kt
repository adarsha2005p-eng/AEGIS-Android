package com.pocketai.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pocketai.app.ui.theme.ElectricCyan
import com.pocketai.app.ui.theme.HairlineBorder
import com.pocketai.app.ui.theme.MutedVioletSoft
import com.pocketai.app.ui.theme.StatusOffline
import com.pocketai.app.ui.theme.SurfaceLayer1
import com.pocketai.app.ui.theme.SurfaceLayer2
import com.pocketai.app.ui.theme.TextPrimary
import com.pocketai.app.ui.theme.TextSecondary
import com.pocketai.app.ui.theme.TextTertiary

private sealed interface MarkdownBlock {
    data class TextBlock(val lines: List<String>) : MarkdownBlock
    data class CodeBlock(val language: String, val code: String) : MarkdownBlock
}

@Composable
fun MarkdownText(
    markdown: String,
    modifier: Modifier = Modifier,
    textColor: Color = TextPrimary
) {
    val blocks = remember(markdown) { parseMarkdownBlocks(markdown) }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        blocks.forEach { block ->
            when (block) {
                is MarkdownBlock.CodeBlock -> {
                    CodeBlockCard(language = block.language, code = block.code)
                }
                is MarkdownBlock.TextBlock -> {
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        block.lines.forEach { line ->
                            MarkdownLine(line = line, textColor = textColor)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CodeBlockCard(language: String, code: String) {
    val clipboard = LocalClipboardManager.current
    var copied by remember(code) { mutableStateOf(false) }
    val highlighted = remember(code) { highlightCode(code) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF0E1016))
            .border(0.75.dp, HairlineBorder, RoundedCornerShape(10.dp))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(SurfaceLayer1)
                .padding(horizontal = 12.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = language.ifBlank { "code" }.lowercase(),
                style = MaterialTheme.typography.labelSmall.copy(
                    color = TextSecondary,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp
                )
            )
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable {
                        clipboard.setText(AnnotatedString(code))
                        copied = true
                    }
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = if (copied) Icons.Default.Check else Icons.Default.ContentCopy,
                    contentDescription = "Copy code",
                    tint = if (copied) StatusOffline else TextSecondary,
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = if (copied) "Copied" else "Copy",
                    style = MaterialTheme.typography.labelSmall.copy(
                        color = if (copied) StatusOffline else TextSecondary,
                        fontSize = 11.sp
                    )
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(12.dp)
        ) {
            Text(
                text = highlighted,
                style = MaterialTheme.typography.bodySmall.copy(
                    color = TextPrimary,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.5.sp,
                    lineHeight = 19.sp
                )
            )
        }
    }
}

private val codeKeywords = setOf(
    "fun", "val", "var", "class", "object", "interface", "return", "if", "else", "when",
    "for", "while", "in", "is", "as", "import", "package", "private", "public", "override",
    "def", "lambda", "async", "await", "const", "let", "function", "true", "false", "null",
    "None", "True", "False", "int", "float", "str", "bool", "void", "new", "try", "catch"
)

private fun highlightCode(code: String): AnnotatedString = buildAnnotatedString {
    val lines = code.lines()
    lines.forEachIndexed { lineIdx, line ->
        val commentIdx = when {
            line.contains("//") -> line.indexOf("//")
            line.trimStart().startsWith("#") -> line.indexOf('#')
            else -> -1
        }
        val codePart = if (commentIdx >= 0) line.substring(0, commentIdx) else line
        val commentPart = if (commentIdx >= 0) line.substring(commentIdx) else ""

        var i = 0
        while (i < codePart.length) {
            val ch = codePart[i]
            when {
                ch == '"' || ch == '\'' -> {
                    val end = codePart.indexOf(ch, i + 1).let { if (it == -1) codePart.length - 1 else it }
                    withStyle(SpanStyle(color = Color(0xFF86EFAC))) {
                        append(codePart.substring(i, end + 1))
                    }
                    i = end + 1
                }
                ch.isLetter() || ch == '_' -> {
                    var j = i
                    while (j < codePart.length && (codePart[j].isLetterOrDigit() || codePart[j] == '_')) j++
                    val word = codePart.substring(i, j)
                    if (word in codeKeywords) {
                        withStyle(SpanStyle(color = MutedVioletSoft, fontWeight = FontWeight.Medium)) {
                            append(word)
                        }
                    } else {
                        append(word)
                    }
                    i = j
                }
                ch.isDigit() -> {
                    var j = i
                    while (j < codePart.length && (codePart[j].isDigit() || codePart[j] == '.')) j++
                    withStyle(SpanStyle(color = ElectricCyan)) {
                        append(codePart.substring(i, j))
                    }
                    i = j
                }
                else -> {
                    append(ch)
                    i++
                }
            }
        }

        if (commentPart.isNotEmpty()) {
            withStyle(SpanStyle(color = TextTertiary, fontStyle = FontStyle.Italic)) {
                append(commentPart)
            }
        }
        if (lineIdx < lines.lastIndex) append('\n')
    }
}

@Composable
private fun MarkdownLine(line: String, textColor: Color) {
    val trimmed = line.trimStart()
    when {
        trimmed.startsWith("### ") -> {
            Text(
                text = formatInlineMarkdown(trimmed.removePrefix("### "), textColor),
                style = MaterialTheme.typography.titleSmall.copy(
                    color = textColor,
                    fontWeight = FontWeight.SemiBold
                )
            )
        }
        trimmed.startsWith("## ") -> {
            Text(
                text = formatInlineMarkdown(trimmed.removePrefix("## "), textColor),
                style = MaterialTheme.typography.titleMedium.copy(
                    color = textColor,
                    fontWeight = FontWeight.SemiBold
                )
            )
        }
        trimmed.startsWith("# ") -> {
            Text(
                text = formatInlineMarkdown(trimmed.removePrefix("# "), textColor),
                style = MaterialTheme.typography.titleLarge.copy(
                    color = textColor,
                    fontWeight = FontWeight.SemiBold
                )
            )
        }
        trimmed.startsWith("- ") || trimmed.startsWith("* ") -> {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "•",
                    style = MaterialTheme.typography.bodyLarge.copy(
                        color = ElectricCyan,
                        fontWeight = FontWeight.Bold
                    )
                )
                Text(
                    text = formatInlineMarkdown(trimmed.drop(2), textColor),
                    style = MaterialTheme.typography.bodyLarge.copy(color = textColor)
                )
            }
        }
        else -> {
            Text(
                text = formatInlineMarkdown(line, textColor),
                style = MaterialTheme.typography.bodyLarge.copy(color = textColor)
            )
        }
    }
}

private fun parseMarkdownBlocks(text: String): List<MarkdownBlock> {
    val blocks = mutableListOf<MarkdownBlock>()
    val lines = text.lines()
    val currentTextLines = mutableListOf<String>()
    var inCodeBlock = false
    var codeLang = ""
    val codeLines = mutableListOf<String>()

    for (line in lines) {
        val trimmed = line.trim()
        if (trimmed.startsWith("```")) {
            if (!inCodeBlock) {
                if (currentTextLines.isNotEmpty()) {
                    blocks.add(MarkdownBlock.TextBlock(currentTextLines.toList()))
                    currentTextLines.clear()
                }
                inCodeBlock = true
                codeLang = trimmed.removePrefix("```").trim()
                codeLines.clear()
            } else {
                blocks.add(MarkdownBlock.CodeBlock(codeLang, codeLines.joinToString("\n")))
                inCodeBlock = false
                codeLang = ""
                codeLines.clear()
            }
        } else if (inCodeBlock) {
            codeLines.add(line)
        } else {
            currentTextLines.add(line)
        }
    }

    if (inCodeBlock && codeLines.isNotEmpty()) {
        blocks.add(MarkdownBlock.CodeBlock(codeLang, codeLines.joinToString("\n")))
    } else if (currentTextLines.isNotEmpty()) {
        blocks.add(MarkdownBlock.TextBlock(currentTextLines.toList()))
    }

    return blocks
}

private fun formatInlineMarkdown(text: String, baseColor: Color): AnnotatedString {
    return buildAnnotatedString {
        var i = 0
        while (i < text.length) {
            when {
                text.startsWith("**", i) -> {
                    val end = text.indexOf("**", i + 2)
                    if (end != -1) {
                        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = baseColor)) {
                            append(text.substring(i + 2, end))
                        }
                        i = end + 2
                    } else {
                        append("**")
                        i += 2
                    }
                }
                text[i] == '`' -> {
                    val end = text.indexOf('`', i + 1)
                    if (end != -1) {
                        withStyle(
                            SpanStyle(
                                fontFamily = FontFamily.Monospace,
                                background = SurfaceLayer2,
                                color = ElectricCyan,
                                fontSize = 13.5.sp
                            )
                        ) {
                            append(" ${text.substring(i + 1, end)} ")
                        }
                        i = end + 1
                    } else {
                        append('`')
                        i++
                    }
                }
                text[i] == '*' && (i + 1 < text.length && text[i + 1] != ' ') -> {
                    val end = text.indexOf('*', i + 1)
                    if (end != -1 && end > i + 1) {
                        withStyle(SpanStyle(fontStyle = FontStyle.Italic, color = baseColor)) {
                            append(text.substring(i + 1, end))
                        }
                        i = end + 1
                    } else {
                        append('*')
                        i++
                    }
                }
                else -> {
                    append(text[i])
                    i++
                }
            }
        }
    }
}
