package com.example.ui.components

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.ClickableText
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.Indigo400
import com.example.ui.theme.Indigo500
import com.example.ui.theme.MonoFontFamily
import com.example.utils.ExportAndShareUtils

private sealed interface MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Paragraph(val text: String) : MdBlock
    data class BulletList(val items: List<String>) : MdBlock
    data class NumberedList(val items: List<String>) : MdBlock
    data class Quote(val text: String) : MdBlock
    data class Table(val headers: List<String>, val rows: List<List<String>>) : MdBlock
}

private fun parseMarkdownBlocks(raw: String): List<MdBlock> {
    val lines = raw.lines()
    val blocks = mutableListOf<MdBlock>()
    var i = 0
    while (i < lines.size) {
        val trimmed = lines[i].trim()
        if (trimmed.isEmpty()) { i++; continue }

        // GFM Table
        if (trimmed.startsWith("|") && i + 1 < lines.size && lines[i + 1].trim().startsWith("|") && lines[i + 1].contains("---")) {
            val headers = trimmed.trim('|').split('|').map { it.trim() }
            val rows = mutableListOf<List<String>>()
            i += 2
            while (i < lines.size && lines[i].trim().startsWith("|")) {
                rows += lines[i].trim().trim('|').split('|').map { it.trim() }
                i++
            }
            blocks += MdBlock.Table(headers, rows)
            continue
        }

        when {
            trimmed.startsWith("### ") -> { blocks += MdBlock.Heading(3, trimmed.removePrefix("### ")); i++ }
            trimmed.startsWith("## ") -> { blocks += MdBlock.Heading(2, trimmed.removePrefix("## ")); i++ }
            trimmed.startsWith("# ") -> { blocks += MdBlock.Heading(1, trimmed.removePrefix("# ")); i++ }
            trimmed.startsWith("> ") -> {
                val qLines = mutableListOf<String>()
                while (i < lines.size && lines[i].trim().startsWith(">")) {
                    qLines += lines[i].trim().removePrefix(">").trim()
                    i++
                }
                blocks += MdBlock.Quote(qLines.joinToString(" "))
            }
            trimmed.startsWith("- ") || trimmed.startsWith("* ") -> {
                val items = mutableListOf<String>()
                while (i < lines.size && (lines[i].trim().startsWith("- ") || lines[i].trim().startsWith("* "))) {
                    items += lines[i].trim().drop(2).trim()
                    i++
                }
                blocks += MdBlock.BulletList(items)
            }
            Regex("""^\d+\.\s+""").containsMatchIn(trimmed) -> {
                val items = mutableListOf<String>()
                while (i < lines.size && Regex("""^\d+\.\s+""").containsMatchIn(lines[i].trim())) {
                    items += lines[i].trim().replaceFirst(Regex("""^\d+\.\s+"""), "")
                    i++
                }
                blocks += MdBlock.NumberedList(items)
            }
            else -> {
                val pLines = mutableListOf<String>()
                while (i < lines.size) {
                    val cur = lines[i].trim()
                    if (cur.isEmpty() || cur.startsWith("#") || cur.startsWith(">") ||
                        cur.startsWith("|") || cur.startsWith("- ") || cur.startsWith("* ") ||
                        Regex("""^\d+\.\s+""").containsMatchIn(cur)
                    ) break
                    pLines += cur
                    i++
                }
                if (pLines.isNotEmpty()) blocks += MdBlock.Paragraph(pLines.joinToString(" ")) else i++
            }
        }
    }
    return blocks
}

private val inlineTokenRegex = Regex("""\[([^\]]+)\]\((https://[^)]+)\)|\*\*([^*]+)\*\*|`([^`]+)`|\*([^*]+)\*""")

@Composable
private fun rememberInlineAnnotated(text: String): AnnotatedString {
    val linkColor = Indigo400
    val codeBg = MaterialTheme.colorScheme.surfaceVariant
    return remember(text, linkColor, codeBg) {
        buildAnnotatedString {
            var last = 0
            for (m in inlineTokenRegex.findAll(text)) {
                if (m.range.first > last) append(text.substring(last, m.range.first))
                when {
                    m.groupValues[1].isNotEmpty() -> {
                        val label = m.groupValues[1]
                        val url = m.groupValues[2]
                        val start = length
                        append(label)
                        addStyle(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline, fontWeight = FontWeight.Medium), start, length)
                        addStringAnnotation("URL", url, start, length)
                    }
                    m.groupValues[3].isNotEmpty() -> {
                        val start = length
                        append(m.groupValues[3])
                        addStyle(SpanStyle(fontWeight = FontWeight.SemiBold), start, length)
                    }
                    m.groupValues[4].isNotEmpty() -> {
                        val start = length
                        append(" ${m.groupValues[4]} ")
                        addStyle(SpanStyle(fontFamily = MonoFontFamily, background = codeBg, fontSize = 12.sp), start, length)
                    }
                    m.groupValues[5].isNotEmpty() -> {
                        val start = length
                        append(m.groupValues[5])
                        addStyle(SpanStyle(fontStyle = FontStyle.Italic), start, length)
                    }
                }
                last = m.range.last + 1
            }
            if (last < text.length) append(text.substring(last))
        }
    }
}

@Composable
@Suppress("DEPRECATION")
private fun RichInlineText(
    text: String,
    style: androidx.compose.ui.text.TextStyle,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val annotated = rememberInlineAnnotated(text)
    val merged = style.copy(color = MaterialTheme.colorScheme.onSurface)
    ClickableText(
        text = annotated,
        style = merged,
        modifier = modifier,
        onClick = { offset ->
            annotated.getStringAnnotations("URL", offset, offset).firstOrNull()?.let { ann ->
                ExportAndShareUtils.openSafeUrl(context, ann.item)
            }
        },
    )
}

@Composable
fun MarkdownText(
    markdown: String,
    modifier: Modifier = Modifier,
) {
    val blocks = remember(markdown) { parseMarkdownBlocks(markdown) }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (block in blocks) {
            when (block) {
                is MdBlock.Heading -> {
                    val st = when (block.level) {
                        1 -> MaterialTheme.typography.titleLarge
                        2 -> MaterialTheme.typography.titleMedium
                        else -> MaterialTheme.typography.titleSmall
                    }
                    RichInlineText(block.text, st.copy(fontWeight = FontWeight.Bold))
                }
                is MdBlock.Paragraph -> RichInlineText(block.text, MaterialTheme.typography.bodyMedium)
                is MdBlock.Quote -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Indigo500.copy(alpha = 0.08f)),
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .fillMaxHeight()
                                .background(Indigo500)
                        )
                        RichInlineText(
                            block.text,
                            MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        )
                    }
                }
                is MdBlock.BulletList -> {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        block.items.forEach { item ->
                            Row(modifier = Modifier.padding(start = 6.dp)) {
                                Text("•  ", style = MaterialTheme.typography.bodyMedium, color = Indigo400)
                                RichInlineText(item, MaterialTheme.typography.bodyMedium, Modifier.weight(1f))
                            }
                        }
                    }
                }
                is MdBlock.NumberedList -> {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        block.items.forEachIndexed { idx, item ->
                            Row(modifier = Modifier.padding(start = 4.dp)) {
                                Text("${idx + 1}. ", style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = Indigo400)
                                RichInlineText(item, MaterialTheme.typography.bodyMedium, Modifier.weight(1f))
                            }
                        }
                    }
                }
                is MdBlock.Table -> {
                    val colCount = block.headers.size.coerceAtLeast(1)
                    val colWidths = remember(block) {
                        List(colCount) { c ->
                            when (c) {
                                0 -> 112.dp
                                1 -> 124.dp
                                2 -> 188.dp
                                4 -> 150.dp
                                else -> 102.dp
                            }
                        }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp))
                            .horizontalScroll(rememberScrollState()),
                    ) {
                        Column {
                            Row(modifier = Modifier.background(Indigo500.copy(alpha = 0.16f))) {
                                block.headers.forEachIndexed { idx, h ->
                                    Text(
                                        text = h,
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier
                                            .width(colWidths[idx])
                                            .padding(horizontal = 8.dp, vertical = 8.dp),
                                    )
                                }
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            block.rows.forEachIndexed { rIdx, row ->
                                Row(
                                    modifier = Modifier.background(
                                        if (rIdx % 2 == 1) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                                        else MaterialTheme.colorScheme.surface
                                    )
                                ) {
                                    for (c in 0 until colCount) {
                                        val cell = row.getOrElse(c) { "" }
                                        RichInlineText(
                                            text = cell,
                                            style = MaterialTheme.typography.bodySmall,
                                            modifier = Modifier
                                                .widthIn(min = colWidths[c], max = colWidths[c])
                                                .padding(horizontal = 8.dp, vertical = 7.dp),
                                        )
                                    }
                                }
                                if (rIdx < block.rows.lastIndex) {
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
