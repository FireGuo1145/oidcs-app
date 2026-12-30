package cn.flweb.oidcs.broker

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import ui.feice.mochi.basic.Text
import ui.feice.mochi.icons.MochiLucideIcon
import ui.feice.mochi.theme.MochiTheme
import java.util.UUID

enum class WysiwygBlockType {
    Paragraph,
    Heading1,
    Heading2,
    Quote,
    Bullet,
    Code,
    Image,
}

enum class InlineFormatKind {
    Bold,
    Italic,
    Code,
    Link,
}

data class InlineSpan(
    val start: Int,
    val end: Int,
    val kind: InlineFormatKind,
    val url: String = "",
)

data class WysiwygBlock(
    val id: String = UUID.randomUUID().toString(),
    val type: WysiwygBlockType = WysiwygBlockType.Paragraph,
    val value: TextFieldValue = TextFieldValue(""),
    val spans: List<InlineSpan> = emptyList(),
    val imageUrl: String = "",
    val imageAlt: String = "图片",
)

/**
 * 真正的所见即所得编辑器状态：
 * - 编辑区不显示任何 Markdown 原始符号（##、**、*、`、>、-、![...](...)）
 * - 每个块在编辑时直接呈现最终排版视觉效果（大标题、加粗、斜体、引用竖条、列表圆点、代码底色、内嵌图片）
 * - 发布时自动序列化为标准 Markdown
 */
class WysiwygEditorState {
    val blocks = mutableStateListOf(WysiwygBlock())
    var focusedIndex by mutableIntStateOf(0)

    var activeBold by mutableStateOf(false)
    var activeItalic by mutableStateOf(false)
    var activeCode by mutableStateOf(false)

    fun currentBlock(): WysiwygBlock? = blocks.getOrNull(focusedIndex)

    fun updateText(index: Int, newValue: TextFieldValue) {
        val block = blocks.getOrNull(index) ?: return
        val oldText = block.value.text
        val newText = newValue.text

        // 在非代码段落中按回车换行时，如果新行以换行结束且当前是标题/列表，自动延续或开启新段落
        if (newText.length > oldText.length && newText.endsWith("\n") &&
            (block.type == WysiwygBlockType.Heading1 || block.type == WysiwygBlockType.Heading2 || block.type == WysiwygBlockType.Bullet)
        ) {
            val trimmedText = newText.dropLast(1)
            val adjustedSpans = adjustSpansForEdit(block.spans, oldText, trimmedText)
            blocks[index] = block.copy(
                value = TextFieldValue(trimmedText, TextRange(trimmedText.length)),
                spans = adjustedSpans,
            )
            val nextType = if (block.type == WysiwygBlockType.Bullet && trimmedText.isNotEmpty()) {
                WysiwygBlockType.Bullet
            } else {
                WysiwygBlockType.Paragraph
            }
            val insertAt = index + 1
            blocks.add(insertAt, WysiwygBlock(type = nextType))
            focusedIndex = insertAt
            return
        }

        var updatedSpans = adjustSpansForEdit(block.spans, oldText, newText)
        // 如果用户开启了行内样式开关并输入了新字符，自动为新输入的区间附加样式
        if (newText.length > oldText.length && block.type != WysiwygBlockType.Code) {
            val insertedLen = newText.length - oldText.length
            val insertEnd = newValue.selection.start.coerceIn(0, newText.length)
            val insertStart = (insertEnd - insertedLen).coerceAtLeast(0)
            if (insertStart < insertEnd) {
                if (activeBold) updatedSpans = addOrMergeSpan(updatedSpans, InlineSpan(insertStart, insertEnd, InlineFormatKind.Bold))
                if (activeItalic) updatedSpans = addOrMergeSpan(updatedSpans, InlineSpan(insertStart, insertEnd, InlineFormatKind.Italic))
                if (activeCode) updatedSpans = addOrMergeSpan(updatedSpans, InlineSpan(insertStart, insertEnd, InlineFormatKind.Code))
            }
        }
        blocks[index] = block.copy(value = newValue, spans = updatedSpans)
    }

    fun toggleBlockType(target: WysiwygBlockType) {
        val idx = focusedIndex.coerceIn(0, (blocks.size - 1).coerceAtLeast(0))
        val block = blocks.getOrNull(idx) ?: return
        if (block.type == WysiwygBlockType.Image) {
            val nextIdx = idx + 1
            blocks.add(nextIdx, WysiwygBlock(type = target))
            focusedIndex = nextIdx
            return
        }
        val nextType = if (block.type == target) WysiwygBlockType.Paragraph else target
        blocks[idx] = block.copy(type = nextType)
    }

    fun toggleInlineFormat(kind: InlineFormatKind) {
        val idx = focusedIndex.coerceIn(0, (blocks.size - 1).coerceAtLeast(0))
        val block = blocks.getOrNull(idx) ?: return
        if (block.type == WysiwygBlockType.Image || block.type == WysiwygBlockType.Code) return

        val sel = block.value.selection
        val start = minOf(sel.start, sel.end).coerceIn(0, block.value.text.length)
        val end = maxOf(sel.start, sel.end).coerceIn(0, block.value.text.length)

        if (start < end) {
            val alreadyCovered = block.spans.any { it.kind == kind && it.start <= start && it.end >= end }
            val nextSpans = if (alreadyCovered) {
                block.spans.filterNot { it.kind == kind && it.start < end && it.end > start }
            } else {
                addOrMergeSpan(block.spans, InlineSpan(start, end, kind))
            }
            blocks[idx] = block.copy(spans = nextSpans)
        } else {
            when (kind) {
                InlineFormatKind.Bold -> activeBold = !activeBold
                InlineFormatKind.Italic -> activeItalic = !activeItalic
                InlineFormatKind.Code -> activeCode = !activeCode
                InlineFormatKind.Link -> Unit
            }
        }
    }

    fun insertLink(label: String, url: String) {
        val idx = focusedIndex.coerceIn(0, (blocks.size - 1).coerceAtLeast(0))
        val block = blocks.getOrNull(idx) ?: return
        val targetIdx = if (block.type == WysiwygBlockType.Image || block.type == WysiwygBlockType.Code) {
            val newIdx = idx + 1
            blocks.add(newIdx, WysiwygBlock(type = WysiwygBlockType.Paragraph))
            focusedIndex = newIdx
            newIdx
        } else {
            idx
        }
        val b = blocks[targetIdx]
        val text = b.value.text
        val pos = b.value.selection.end.coerceIn(0, text.length)
        val display = label.ifBlank { url }
        val newText = text.substring(0, pos) + display + text.substring(pos)
        val shifted = adjustSpansForEdit(b.spans, text, newText)
        val withLink = shifted + InlineSpan(pos, pos + display.length, InlineFormatKind.Link, url)
        blocks[targetIdx] = b.copy(
            value = TextFieldValue(newText, TextRange(pos + display.length)),
            spans = withLink,
        )
    }

    fun insertImage(url: String, alt: String = "图片") {
        val idx = focusedIndex.coerceIn(0, (blocks.size - 1).coerceAtLeast(0))
        val insertAt = (idx + 1).coerceAtMost(blocks.size)
        blocks.add(insertAt, WysiwygBlock(type = WysiwygBlockType.Image, imageUrl = url, imageAlt = alt))
        if (insertAt == blocks.lastIndex) {
            blocks.add(WysiwygBlock(type = WysiwygBlockType.Paragraph))
        }
        focusedIndex = (insertAt + 1).coerceAtMost(blocks.lastIndex)
    }

    fun removeBlock(index: Int) {
        if (blocks.size <= 1) {
            blocks[0] = WysiwygBlock()
            focusedIndex = 0
            return
        }
        if (index in blocks.indices) {
            blocks.removeAt(index)
            focusedIndex = (index - 1).coerceIn(0, blocks.lastIndex)
        }
    }

    fun isEmpty(): Boolean = blocks.all {
        if (it.type == WysiwygBlockType.Image) it.imageUrl.isBlank() else it.value.text.isBlank()
    }

    /** 将已有 Markdown 帖子/草稿还原为所见即所得块（不在编辑区显示原始 Markdown 符号）。 */
    fun loadFromMarkdown(markdown: String) {
        blocks.clear()
        val imgRegex = Regex("""^!\[([^\]]*)\]\((https?://[^\s)]+)\)$""")
        val lines = markdown.replace("\r\n", "\n").split("\n")
        var inCode = false
        val codeBuf = StringBuilder()
        for (line in lines) {
            val trimmed = line.trim()
            if (trimmed.startsWith("```")) {
                if (inCode) {
                    blocks.add(WysiwygBlock(type = WysiwygBlockType.Code, value = TextFieldValue(codeBuf.toString().trimEnd())))
                    codeBuf.clear()
                    inCode = false
                } else {
                    inCode = true
                }
                continue
            }
            if (inCode) {
                codeBuf.append(line).append('\n')
                continue
            }
            if (trimmed.isEmpty()) continue
            val imgMatch = imgRegex.matchEntire(trimmed)
            if (imgMatch != null) {
                blocks.add(WysiwygBlock(type = WysiwygBlockType.Image, imageAlt = imgMatch.groupValues[1], imageUrl = imgMatch.groupValues[2]))
                continue
            }
            val (type, rawText) = when {
                trimmed.startsWith("# ") -> WysiwygBlockType.Heading1 to trimmed.removePrefix("# ").trim()
                trimmed.startsWith("## ") -> WysiwygBlockType.Heading2 to trimmed.removePrefix("## ").trim()
                trimmed.startsWith("### ") -> WysiwygBlockType.Heading2 to trimmed.removePrefix("### ").trim()
                trimmed.startsWith("> ") -> WysiwygBlockType.Quote to trimmed.removePrefix("> ").trim()
                trimmed.startsWith("- ") || trimmed.startsWith("* ") -> WysiwygBlockType.Bullet to trimmed.substring(2).trim()
                else -> WysiwygBlockType.Paragraph to trimmed
            }
            val (plain, spans) = parseInlineSpans(rawText)
            blocks.add(WysiwygBlock(type = type, value = TextFieldValue(plain), spans = spans))
        }
        if (inCode && codeBuf.isNotEmpty()) {
            blocks.add(WysiwygBlock(type = WysiwygBlockType.Code, value = TextFieldValue(codeBuf.toString().trimEnd())))
        }
        if (blocks.isEmpty()) {
            blocks.add(WysiwygBlock())
        }
        focusedIndex = 0
    }

    private fun parseInlineSpans(raw: String): Pair<String, List<InlineSpan>> {
        val tokenRegex = Regex("""(\*\*[^*]+\*\*|\*[^*]+\*|`[^`]+`|\[[^\]]+\]\(https?://[^\s)]+\))""")
        val sb = StringBuilder()
        val spans = mutableListOf<InlineSpan>()
        var cursor = 0
        for (m in tokenRegex.findAll(raw)) {
            if (m.range.first > cursor) sb.append(raw.substring(cursor, m.range.first))
            val tok = m.value
            val start = sb.length
            when {
                tok.startsWith("**") && tok.endsWith("**") && tok.length > 4 -> {
                    val inner = tok.substring(2, tok.length - 2)
                    sb.append(inner)
                    spans.add(InlineSpan(start, sb.length, InlineFormatKind.Bold))
                }
                tok.startsWith("*") && tok.endsWith("*") && tok.length > 2 -> {
                    val inner = tok.substring(1, tok.length - 1)
                    sb.append(inner)
                    spans.add(InlineSpan(start, sb.length, InlineFormatKind.Italic))
                }
                tok.startsWith("`") && tok.endsWith("`") && tok.length > 2 -> {
                    val inner = tok.substring(1, tok.length - 1)
                    sb.append(inner)
                    spans.add(InlineSpan(start, sb.length, InlineFormatKind.Code))
                }
                tok.startsWith("[") && tok.contains("](") && tok.endsWith(")") -> {
                    val sep = tok.indexOf("](")
                    val label = tok.substring(1, sep)
                    val url = tok.substring(sep + 2, tok.length - 1)
                    sb.append(label.ifBlank { url })
                    spans.add(InlineSpan(start, sb.length, InlineFormatKind.Link, url))
                }
                else -> sb.append(tok)
            }
            cursor = m.range.last + 1
        }
        if (cursor < raw.length) sb.append(raw.substring(cursor))
        return sb.toString() to spans
    }

    fun toMarkdown(): String {
        val parts = mutableListOf<String>()
        for (block in blocks) {
            if (block.type == WysiwygBlockType.Image) {
                if (block.imageUrl.isNotBlank()) {
                    parts.add("![${block.imageAlt.ifBlank { "图片" }}](${block.imageUrl})")
                }
                continue
            }
            val raw = block.value.text
            if (raw.isBlank()) continue
            val formatted = if (block.type == WysiwygBlockType.Code) {
                raw.trimEnd()
            } else {
                serializeInlineMarkdown(raw, block.spans)
            }
            when (block.type) {
                WysiwygBlockType.Heading1 -> parts.add("# ${formatted.trim()}")
                WysiwygBlockType.Heading2 -> parts.add("## ${formatted.trim()}")
                WysiwygBlockType.Quote -> parts.add(formatted.lines().joinToString("\n") { "> $it" })
                WysiwygBlockType.Bullet -> parts.add(formatted.lines().joinToString("\n") { "- $it" })
                WysiwygBlockType.Code -> parts.add("```\n$formatted\n```")
                WysiwygBlockType.Paragraph -> parts.add(formatted)
                WysiwygBlockType.Image -> Unit
            }
        }
        return parts.joinToString("\n\n").trim()
    }
}

private fun addOrMergeSpan(spans: List<InlineSpan>, incoming: InlineSpan): List<InlineSpan> {
    if (incoming.start >= incoming.end) return spans
    val others = spans.filterNot { it.kind == incoming.kind && it.start <= incoming.end && it.end >= incoming.start }
    val overlapping = spans.filter { it.kind == incoming.kind && it.start <= incoming.end && it.end >= incoming.start }
    val mergedStart = minOf(incoming.start, overlapping.minOfOrNull { it.start } ?: incoming.start)
    val mergedEnd = maxOf(incoming.end, overlapping.maxOfOrNull { it.end } ?: incoming.end)
    return others + incoming.copy(start = mergedStart, end = mergedEnd)
}

private fun adjustSpansForEdit(spans: List<InlineSpan>, oldText: String, newText: String): List<InlineSpan> {
    if (spans.isEmpty() || oldText == newText) return spans
    var prefix = 0
    val minLen = minOf(oldText.length, newText.length)
    while (prefix < minLen && oldText[prefix] == newText[prefix]) prefix++
    var oldSuffix = oldText.length
    var newSuffix = newText.length
    while (oldSuffix > prefix && newSuffix > prefix && oldText[oldSuffix - 1] == newText[newSuffix - 1]) {
        oldSuffix--
        newSuffix--
    }
    val delta = newText.length - oldText.length
    return spans.mapNotNull { s ->
        val ns = when {
            s.start <= prefix -> s.start
            s.start >= oldSuffix -> (s.start + delta).coerceIn(0, newText.length)
            else -> prefix
        }
        val ne = when {
            s.end <= prefix -> s.end
            s.end >= oldSuffix -> (s.end + delta).coerceIn(0, newText.length)
            else -> newSuffix
        }
        if (ns < ne) s.copy(start = ns, end = ne) else null
    }
}

private fun serializeInlineMarkdown(text: String, spans: List<InlineSpan>): String {
    if (spans.isEmpty()) return text
    // 按字符位置切分出所有边界点，避免重叠 span 破坏语法
    val points = sortedSetOf(0, text.length)
    for (s in spans) {
        val a = s.start.coerceIn(0, text.length)
        val b = s.end.coerceIn(0, text.length)
        if (a < b) {
            points.add(a)
            points.add(b)
        }
    }
    val sorted = points.toList()
    val sb = StringBuilder()
    for (i in 0 until sorted.size - 1) {
        val a = sorted[i]
        val b = sorted[i + 1]
        if (a >= b) continue
        val seg = text.substring(a, b)
        val active = spans.filter { it.start <= a && it.end >= b }
        val link = active.firstOrNull { it.kind == InlineFormatKind.Link && it.url.isNotBlank() }
        val isCode = active.any { it.kind == InlineFormatKind.Code }
        val isBold = active.any { it.kind == InlineFormatKind.Bold }
        val isItalic = active.any { it.kind == InlineFormatKind.Italic }

        var chunk = seg
        if (isCode) {
            chunk = "`$chunk`"
        } else {
            if (isItalic) chunk = "*$chunk*"
            if (isBold) chunk = "**$chunk**"
        }
        if (link != null) {
            chunk = "[$chunk](${link.url})"
        }
        sb.append(chunk)
    }
    return sb.toString()
}

private class RichInlineVisualTransformation(
    private val spans: List<InlineSpan>,
    private val linkColor: Color,
    private val codeBg: Color,
) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val raw = text.text
        val styled = buildAnnotatedString {
            append(raw)
            for (s in spans) {
                val a = s.start.coerceIn(0, raw.length)
                val b = s.end.coerceIn(0, raw.length)
                if (a >= b) continue
                when (s.kind) {
                    InlineFormatKind.Bold -> addStyle(SpanStyle(fontWeight = FontWeight.Bold), a, b)
                    InlineFormatKind.Italic -> addStyle(SpanStyle(fontStyle = FontStyle.Italic), a, b)
                    InlineFormatKind.Code -> addStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = codeBg), a, b)
                    InlineFormatKind.Link -> addStyle(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline), a, b)
                }
            }
        }
        return TransformedText(styled, OffsetMapping.Identity)
    }
}

@Composable
fun WysiwygMarkdownEditor(
    state: WysiwygEditorState,
    isAdmin: Boolean,
    uploadingImg: Boolean,
    onInsertExternalImage: () -> Unit,
    onUploadAdminImage: () -> Unit,
    onInsertLink: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val curBlock = state.currentBlock()
    val linkColor = MochiTheme.colorScheme.primary
    val codeBg = MochiTheme.colorScheme.surfaceVariant
    val bodyColor = MochiTheme.colorScheme.onSurface
    val subColor = MochiTheme.colorScheme.onSurfaceVariant

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // 排版工具栏
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            ToolbarToggleChip("H1", curBlock?.type == WysiwygBlockType.Heading1) {
                state.toggleBlockType(WysiwygBlockType.Heading1)
            }
            ToolbarToggleChip("H2", curBlock?.type == WysiwygBlockType.Heading2) {
                state.toggleBlockType(WysiwygBlockType.Heading2)
            }
            ToolbarToggleChip("加粗", state.activeBold) {
                state.toggleInlineFormat(InlineFormatKind.Bold)
            }
            ToolbarToggleChip("斜体", state.activeItalic) {
                state.toggleInlineFormat(InlineFormatKind.Italic)
            }
            ToolbarToggleChip("引用", curBlock?.type == WysiwygBlockType.Quote) {
                state.toggleBlockType(WysiwygBlockType.Quote)
            }
            ToolbarToggleChip("列表", curBlock?.type == WysiwygBlockType.Bullet) {
                state.toggleBlockType(WysiwygBlockType.Bullet)
            }
            ToolbarToggleChip("行内代码", state.activeCode) {
                state.toggleInlineFormat(InlineFormatKind.Code)
            }
            ToolbarToggleChip("代码块", curBlock?.type == WysiwygBlockType.Code) {
                state.toggleBlockType(WysiwygBlockType.Code)
            }
            ToolbarToggleChip("链接", false, onClick = onInsertLink)
            ToolbarToggleChip("外站图片", false, onClick = onInsertExternalImage)
            if (isAdmin) {
                ToolbarToggleChip(if (uploadingImg) "上传中…" else "上传图片", false, onClick = onUploadAdminImage)
            }
        }

        // 宽敞的所见即所得正文画布（不显示任何 Markdown 源代码）
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 340.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(MochiTheme.colorScheme.surface)
                .border(1.dp, subColor.copy(alpha = 0.22f), RoundedCornerShape(14.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            state.blocks.forEachIndexed { idx, block ->
                if (block.type == WysiwygBlockType.Image) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        SafeMarkdownContent(
                            markdown = "![${block.imageAlt}](${block.imageUrl})",
                            onLinkClick = {},
                        )
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(6.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.Black.copy(alpha = 0.6f))
                                .clickable { state.removeBlock(idx) }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        ) {
                            Text("移除", style = MochiTheme.textStyles.bodySmall, color = Color.White)
                        }
                    }
                } else {
                    val textStyle: TextStyle = when (block.type) {
                        WysiwygBlockType.Heading1 -> MochiTheme.textStyles.titleLarge.copy(color = bodyColor)
                        WysiwygBlockType.Heading2 -> MochiTheme.textStyles.navTitle.copy(color = bodyColor, fontWeight = FontWeight.SemiBold)
                        WysiwygBlockType.Quote -> MochiTheme.textStyles.subhead.copy(color = subColor)
                        WysiwygBlockType.Code -> MochiTheme.textStyles.bodySmall.copy(fontFamily = FontFamily.Monospace, color = bodyColor)
                        else -> MochiTheme.textStyles.body.copy(color = bodyColor)
                    }
                    val placeholderText = when (block.type) {
                        WysiwygBlockType.Heading1 -> "输入一级标题…"
                        WysiwygBlockType.Heading2 -> "输入二级标题…"
                        WysiwygBlockType.Quote -> "输入引用内容…"
                        WysiwygBlockType.Bullet -> "输入列表项…"
                        WysiwygBlockType.Code -> "输入代码…"
                        else -> if (idx == 0) "开始输入正文内容…" else "继续输入…"
                    }
                    val vt = remember(block.spans, block.type, linkColor, codeBg) {
                        if (block.type == WysiwygBlockType.Code) {
                            VisualTransformation.None
                        } else {
                            RichInlineVisualTransformation(block.spans, linkColor, codeBg)
                        }
                    }

                    val fieldModifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { if (it.isFocused) state.focusedIndex = idx }

                    val renderField: @Composable (Modifier) -> Unit = { m ->
                        BasicTextField(
                            value = block.value,
                            onValueChange = { state.updateText(idx, it) },
                            textStyle = textStyle,
                            cursorBrush = SolidColor(linkColor),
                            visualTransformation = vt,
                            modifier = m,
                            decorationBox = { inner ->
                                Box(modifier = Modifier.fillMaxWidth()) {
                                    if (block.value.text.isEmpty()) {
                                        Text(
                                            text = placeholderText,
                                            style = textStyle,
                                            color = subColor.copy(alpha = 0.55f),
                                        )
                                    }
                                    inner()
                                }
                            },
                        )
                    }

                    when (block.type) {
                        WysiwygBlockType.Quote -> {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(codeBg.copy(alpha = 0.55f))
                                    .padding(10.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(3.dp)
                                        .heightIn(min = 20.dp)
                                        .background(linkColor, RoundedCornerShape(2.dp)),
                                )
                                renderField(fieldModifier.weight(1f))
                            }
                        }

                        WysiwygBlockType.Bullet -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text("•", style = MochiTheme.textStyles.body, color = subColor)
                                renderField(fieldModifier.weight(1f))
                            }
                        }

                        WysiwygBlockType.Code -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(codeBg)
                                    .padding(10.dp),
                            ) {
                                renderField(fieldModifier.heightIn(min = 60.dp))
                            }
                        }

                        else -> {
                            renderField(
                                if (state.blocks.size == 1) fieldModifier.heightIn(min = 280.dp) else fieldModifier,
                            )
                        }
                    }
                }
            }

            // 底部点击空白区域添加新段落
            Spacer(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable {
                        val last = state.blocks.lastOrNull()
                        if (last != null && last.type != WysiwygBlockType.Image && last.value.text.isEmpty()) {
                            state.focusedIndex = state.blocks.lastIndex
                        } else {
                            state.blocks.add(WysiwygBlock())
                            state.focusedIndex = state.blocks.lastIndex
                        }
                    },
            )
        }
    }
}

@Composable
private fun ToolbarToggleChip(
    label: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    val bg = if (active) MochiTheme.colorScheme.primary else MochiTheme.colorScheme.surfaceVariant
    val fg = if (active) MochiTheme.colorScheme.onPrimary else MochiTheme.colorScheme.onSurface
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        Text(
            text = label,
            style = MochiTheme.textStyles.bodySmall.copy(fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal),
            color = fg,
        )
    }
}
