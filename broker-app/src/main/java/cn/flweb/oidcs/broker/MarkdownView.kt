package cn.flweb.oidcs.broker

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.ClickableText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import ui.feice.mochi.basic.Text
import ui.feice.mochi.theme.MochiTheme
import java.util.concurrent.TimeUnit

private val markdownImageClient = OkHttpClient.Builder()
    .connectTimeout(10, TimeUnit.SECONDS)
    .readTimeout(15, TimeUnit.SECONDS)
    .build()

private val imageBlockRegex = Regex("""^!\[([^\]]*)\]\((https?://[^\s)]+)\)$""")
private val inlineTokenRegex = Regex(
    """(\*\*[^*]+\*\*|\*[^*]+\*|`[^`]+`|\[[^\]]+\]\(https?://[^\s)]+\))""",
)

/**
 * 纯原生 Compose 安全 Markdown 渲染器：
 * - 不使用 WebView，绝不解析或执行任何 HTML 标签（所有 <script>/<iframe>/<img> 均作为纯文本显示）
 * - 图片与链接仅允许 http:// 或 https://
 * - 点击任意链接触发 onLinkClick 回调（由调用方弹窗提示安全风险后进入隔离浏览器）
 */
@Composable
fun SafeMarkdownContent(
    markdown: String,
    modifier: Modifier = Modifier,
    onLinkClick: (String) -> Unit,
) {
    val blocks = remember(markdown) { parseMarkdownBlocks(markdown) }
    val linkColor = MochiTheme.colorScheme.primary
    val codeBg = MochiTheme.colorScheme.surfaceVariant
    val bodyColor = MochiTheme.colorScheme.onSurface
    val subColor = MochiTheme.colorScheme.onSurfaceVariant

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        blocks.forEach { block ->
            when (block) {
                is MdBlock.Heading -> {
                    val style = when (block.level) {
                        1 -> MochiTheme.textStyles.titleLarge
                        2 -> MochiTheme.textStyles.navTitle
                        else -> MochiTheme.textStyles.body.copy(fontWeight = FontWeight.SemiBold)
                    }
                    InlineMarkdownText(
                        text = block.text,
                        style = style.copy(color = bodyColor),
                        linkColor = linkColor,
                        codeBg = codeBg,
                        onLinkClick = onLinkClick,
                    )
                }

                is MdBlock.Paragraph -> {
                    InlineMarkdownText(
                        text = block.text,
                        style = MochiTheme.textStyles.body.copy(color = bodyColor),
                        linkColor = linkColor,
                        codeBg = codeBg,
                        onLinkClick = onLinkClick,
                    )
                }

                is MdBlock.Quote -> {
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
                                .heightIn(min = 18.dp)
                                .background(linkColor, RoundedCornerShape(2.dp)),
                        )
                        InlineMarkdownText(
                            text = block.text,
                            style = MochiTheme.textStyles.subhead.copy(color = subColor),
                            linkColor = linkColor,
                            codeBg = codeBg,
                            onLinkClick = onLinkClick,
                        )
                    }
                }

                is MdBlock.Bullet -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = block.prefix,
                            style = MochiTheme.textStyles.body,
                            color = subColor,
                        )
                        InlineMarkdownText(
                            text = block.text,
                            style = MochiTheme.textStyles.body.copy(color = bodyColor),
                            linkColor = linkColor,
                            codeBg = codeBg,
                            onLinkClick = onLinkClick,
                        )
                    }
                }

                is MdBlock.CodeBlock -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(codeBg)
                            .border(0.5.dp, subColor.copy(alpha = 0.25f), RoundedCornerShape(8.dp))
                            .padding(10.dp),
                    ) {
                        Text(
                            text = block.code,
                            style = MochiTheme.textStyles.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            color = bodyColor,
                        )
                    }
                }

                is MdBlock.ImageBlock -> {
                    SafeMarkdownImage(url = block.url, alt = block.alt)
                }
            }
        }
    }
}

@Suppress("DEPRECATION")
@Composable
private fun InlineMarkdownText(
    text: String,
    style: TextStyle,
    linkColor: Color,
    codeBg: Color,
    onLinkClick: (String) -> Unit,
) {
    val annotated = remember(text, linkColor, codeBg) {
        buildInlineAnnotatedString(text, linkColor, codeBg)
    }
    ClickableText(
        text = annotated,
        style = style,
        onClick = { offset ->
            annotated.getStringAnnotations(tag = "URL", start = offset, end = offset)
                .firstOrNull()?.let { ann ->
                    onLinkClick(ann.item)
                }
        },
    )
}

private fun buildInlineAnnotatedString(
    raw: String,
    linkColor: Color,
    codeBg: Color,
): AnnotatedString = buildAnnotatedString {
    var cursor = 0
    for (m in inlineTokenRegex.findAll(raw)) {
        if (m.range.first > cursor) {
            append(raw.substring(cursor, m.range.first))
        }
        val token = m.value
        when {
            token.startsWith("**") && token.endsWith("**") && token.length > 4 -> {
                pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
                append(token.substring(2, token.length - 2))
                pop()
            }
            token.startsWith("*") && token.endsWith("*") && token.length > 2 -> {
                pushStyle(SpanStyle(fontStyle = FontStyle.Italic))
                append(token.substring(1, token.length - 1))
                pop()
            }
            token.startsWith("`") && token.endsWith("`") && token.length > 2 -> {
                pushStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = codeBg))
                append(token.substring(1, token.length - 1))
                pop()
            }
            token.startsWith("[") && token.contains("](") && token.endsWith(")") -> {
                val sep = token.indexOf("](")
                val label = token.substring(1, sep)
                val url = token.substring(sep + 2, token.length - 1)
                if (url.startsWith("http://") || url.startsWith("https://")) {
                    pushStringAnnotation(tag = "URL", annotation = url)
                    pushStyle(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline))
                    append(label.ifBlank { url })
                    pop()
                    pop()
                } else {
                    append(token)
                }
            }
            else -> append(token)
        }
        cursor = m.range.last + 1
    }
    if (cursor < raw.length) {
        append(raw.substring(cursor))
    }
}

@Composable
private fun SafeMarkdownImage(url: String, alt: String) {
    var bitmap by remember(url) { mutableStateOf<ImageBitmap?>(null) }
    var failed by remember(url) { mutableStateOf(false) }

    LaunchedEffect(url) {
        failed = false
        bitmap = withContext(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder().url(url).get().build()
                markdownImageClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val bytes = resp.body?.bytes() ?: return@use null
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                }
            }.getOrNull()
        }
        if (bitmap == null) failed = true
    }

    val bmp = bitmap
    if (bmp != null) {
        Image(
            bitmap = bmp,
            contentDescription = alt.ifBlank { "图片" },
            contentScale = ContentScale.FillWidth,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 360.dp)
                .clip(RoundedCornerShape(10.dp)),
        )
    } else if (failed) {
        Text(
            text = "[图片加载失败：${alt.ifBlank { url }}]",
            style = MochiTheme.textStyles.bodySmall,
            color = MochiTheme.colorScheme.onSurfaceVariant,
        )
    } else {
        Text(
            text = "正在加载图片…",
            style = MochiTheme.textStyles.bodySmall,
            color = MochiTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private sealed class MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock()
    data class Paragraph(val text: String) : MdBlock()
    data class Quote(val text: String) : MdBlock()
    data class Bullet(val prefix: String, val text: String) : MdBlock()
    data class CodeBlock(val code: String) : MdBlock()
    data class ImageBlock(val alt: String, val url: String) : MdBlock()
}

private fun parseMarkdownBlocks(raw: String): List<MdBlock> {
    val lines = raw.replace("\r\n", "\n").split("\n")
    val out = mutableListOf<MdBlock>()
    var inCode = false
    val codeBuf = StringBuilder()

    for (line in lines) {
        val trimmed = line.trim()
        if (trimmed.startsWith("```")) {
            if (inCode) {
                out.add(MdBlock.CodeBlock(codeBuf.toString().trimEnd()))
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

        val imgMatch = imageBlockRegex.matchEntire(trimmed)
        if (imgMatch != null) {
            out.add(MdBlock.ImageBlock(imgMatch.groupValues[1], imgMatch.groupValues[2]))
            continue
        }
        when {
            trimmed.startsWith("### ") -> out.add(MdBlock.Heading(3, trimmed.removePrefix("### ").trim()))
            trimmed.startsWith("## ") -> out.add(MdBlock.Heading(2, trimmed.removePrefix("## ").trim()))
            trimmed.startsWith("# ") -> out.add(MdBlock.Heading(1, trimmed.removePrefix("# ").trim()))
            trimmed.startsWith("> ") -> out.add(MdBlock.Quote(trimmed.removePrefix("> ").trim()))
            trimmed.startsWith("- ") || trimmed.startsWith("* ") ->
                out.add(MdBlock.Bullet("•", trimmed.substring(2).trim()))
            Regex("""^\d+\.\s+.*""").matches(trimmed) -> {
                val dot = trimmed.indexOf('.')
                out.add(MdBlock.Bullet(trimmed.substring(0, dot + 1), trimmed.substring(dot + 1).trim()))
            }
            else -> out.add(MdBlock.Paragraph(trimmed))
        }
    }
    if (inCode && codeBuf.isNotEmpty()) {
        out.add(MdBlock.CodeBlock(codeBuf.toString().trimEnd()))
    }
    return out
}
