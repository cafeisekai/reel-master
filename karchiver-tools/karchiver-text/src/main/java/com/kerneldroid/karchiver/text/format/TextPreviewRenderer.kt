package com.kerneldroid.karchiver.text.format

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.kerneldroid.karchiver.text.R
import com.kerneldroid.karchiver.text.api.DocumentTooLarge
import com.kerneldroid.karchiver.text.api.TextFormat
import com.kerneldroid.karchiver.text.ui.KtSmartLazyScrollbar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private sealed interface PreviewBlock {
    data class Heading(val level: Int, val text: String) : PreviewBlock
    data class CodeBlock(val lang: String, val code: String) : PreviewBlock
    data object Divider : PreviewBlock
    data class Quote(val text: String) : PreviewBlock
    data class Bullet(val text: String) : PreviewBlock
    data class Paragraph(val text: String) : PreviewBlock
    data class LatexHeading(val level: Int, val text: String) : PreviewBlock
    data class MathBlock(val expr: String) : PreviewBlock
}

@Composable
fun TextPreviewPane(
    text: String,
    format: TextFormat,
    modifier: Modifier = Modifier,
    onFormatJson: (() -> Unit)? = null,
    onMinifyJson: (() -> Unit)? = null
) {
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val openUrlSafely: (String) -> Unit = remember(uriHandler) {
        { url -> runCatching { uriHandler.openUri(url) } }
    }

    val listState = rememberLazyListState()
    Box(modifier = modifier.fillMaxSize()) {
        when (format) {
            TextFormat.MARKDOWN -> {
                val blocks = remember(text) { parseMarkdownBlocks(text) }
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 36.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                itemsIndexed(blocks, key = { idx, b -> "${idx}_${b.javaClass.simpleName}" }) { _, block ->
                    when (block) {
                        is PreviewBlock.CodeBlock -> {
                            var copied by remember(block.code) { mutableStateOf(false) }
                            LaunchedEffect(copied) {
                                if (copied) {
                                    delay(1500)
                                    copied = false
                                }
                            }
                            Surface(
                                shape = MaterialTheme.shapes.medium,
                                color = colors.surfaceContainerHigh,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = block.lang.ifEmpty { "code" },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colors.onSurfaceVariant
                                        )
                                        TextButton(
                                            onClick = {
                                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                                cm?.setPrimaryClip(ClipData.newPlainText("code", block.code))
                                                copied = true
                                            }
                                        ) {
                                            Text(
                                                text = stringResource(if (copied) R.string.kt_copied else R.string.kt_copy),
                                                style = MaterialTheme.typography.labelSmall
                                            )
                                        }
                                    }
                                    SelectionContainer {
                                        Text(
                                            text = block.code,
                                            fontFamily = FontFamily.Monospace,
                                            style = MaterialTheme.typography.bodyMedium,
                                            modifier = Modifier.horizontalScroll(rememberScrollState())
                                        )
                                    }
                                }
                            }
                        }
                        PreviewBlock.Divider -> HorizontalDivider(color = colors.outlineVariant)
                        is PreviewBlock.Heading -> {
                            val rendered = remember(block.text, colors, openUrlSafely) {
                                parseMarkdownInline(block.text, colors, openUrlSafely)
                            }
                            val style = when (block.level) {
                                1 -> MaterialTheme.typography.displayLarge
                                2 -> MaterialTheme.typography.headlineSmall
                                3 -> MaterialTheme.typography.titleLarge
                                4 -> MaterialTheme.typography.titleMedium
                                else -> MaterialTheme.typography.titleSmall
                            }
                            SelectionContainer {
                                Text(text = rendered, style = style, color = colors.onSurface)
                            }
                        }
                        is PreviewBlock.Quote -> {
                            val rendered = remember(block.text, colors, openUrlSafely) {
                                parseMarkdownInline(block.text, colors, openUrlSafely)
                            }
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = colors.surfaceContainerLow,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                SelectionContainer {
                                    Text(
                                        text = rendered,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontStyle = FontStyle.Italic),
                                        color = colors.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                    )
                                }
                            }
                        }
                        is PreviewBlock.Bullet -> {
                            val rendered = remember(block.text, colors, openUrlSafely) {
                                parseMarkdownInline(block.text, colors, openUrlSafely)
                            }
                            SelectionContainer {
                                Row(
                                    modifier = Modifier.padding(start = 6.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text("•", color = colors.primary, style = MaterialTheme.typography.bodyLarge)
                                    Text(text = rendered, style = MaterialTheme.typography.bodyLarge)
                                }
                            }
                        }
                        is PreviewBlock.Paragraph -> {
                            val rendered = remember(block.text, colors, openUrlSafely) {
                                parseMarkdownInline(block.text, colors, openUrlSafely)
                            }
                            SelectionContainer {
                                Text(text = rendered, style = MaterialTheme.typography.bodyLarge)
                            }
                        }
                        else -> Unit
                    }
                }
            }
        }
        TextFormat.LATEX -> {
            val blocks = remember(text) { parseLatexBlocks(text) }
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 36.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                itemsIndexed(blocks, key = { idx, b -> "${idx}_${b.javaClass.simpleName}" }) { _, block ->
                    when (block) {
                        is PreviewBlock.MathBlock -> SelectionContainer { MathBlockCard(block.expr) }
                        is PreviewBlock.LatexHeading -> {
                            val (style, color) = when (block.level) {
                                1 -> MaterialTheme.typography.headlineSmall to colors.primary
                                2 -> MaterialTheme.typography.titleLarge to colors.onSurface
                                else -> MaterialTheme.typography.titleMedium to colors.onSurface
                            }
                            SelectionContainer {
                                Text(block.text, style = style, color = color)
                            }
                        }
                        is PreviewBlock.Bullet -> {
                            SelectionContainer {
                                Row(
                                    modifier = Modifier.padding(start = 8.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text("•", color = colors.primary, style = MaterialTheme.typography.bodyLarge)
                                    Text(block.text, style = MaterialTheme.typography.bodyLarge)
                                }
                            }
                        }
                        is PreviewBlock.Paragraph -> {
                            SelectionContainer {
                                Text(block.text, style = MaterialTheme.typography.bodyLarge)
                            }
                        }
                        else -> Unit
                    }
                }
            }
        }
        TextFormat.JSON -> {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 36.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item(key = "json_preview") {
                    key(text) { JsonPreviewContent(text, onFormatJson, onMinifyJson) }
                }
            }
        }
        else -> {
            val paragraphs = remember(text) { text.split('\n') }
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 36.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                itemsIndexed(paragraphs, key = { idx, _ -> idx }) { _, line ->
                    SelectionContainer {
                        Text(text = line, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        }
        }
        KtSmartLazyScrollbar(
            listState = listState,
            modifier = Modifier.fillMaxSize()
        )
    }
}

private fun parseMarkdownBlocks(raw: String): List<PreviewBlock> {
    val lines = raw.lines()
    val out = ArrayList<PreviewBlock>(lines.size)
    var i = 0
    while (i < lines.size) {
        val line = lines[i]
        val trimmed = line.trim()
        when {
            trimmed.startsWith("```") -> {
                val lang = trimmed.removePrefix("```").trim()
                val codeLines = mutableListOf<String>()
                i++
                while (i < lines.size && !lines[i].trim().startsWith("```")) {
                    codeLines += lines[i]
                    i++
                }
                out += PreviewBlock.CodeBlock(lang, codeLines.joinToString("\n"))
            }
            trimmed == "---" || trimmed == "***" || trimmed == "___" -> out += PreviewBlock.Divider
            trimmed.startsWith("#") -> {
                val level = trimmed.takeWhile { it == '#' }.length.coerceIn(1, 6)
                out += PreviewBlock.Heading(level, trimmed.drop(level).trim())
            }
            trimmed.startsWith(">") -> out += PreviewBlock.Quote(trimmed.removePrefix(">").trim())
            trimmed.startsWith("- ") || trimmed.startsWith("* ") -> out += PreviewBlock.Bullet(trimmed.drop(2))
            trimmed.isNotEmpty() -> out += PreviewBlock.Paragraph(line)
        }
        i++
    }
    return out
}

private fun parseLatexBlocks(raw: String): List<PreviewBlock> {
    val out = ArrayList<PreviewBlock>()
    val cleaned = raw.lines().filterNot { it.trimStart().startsWith("%") }
    var inMathBlock = false
    val mathBuf = StringBuilder()

    for (line in cleaned) {
        val trimmed = line.trim()
        if (trimmed == "$$" || trimmed.startsWith("\\[") || trimmed.startsWith("\\begin{equation") || trimmed.startsWith("\\begin{align")) {
            if (!inMathBlock) {
                inMathBlock = true
                mathBuf.clear()
                continue
            } else {
                inMathBlock = false
                out += PreviewBlock.MathBlock(renderLatexMath(mathBuf.toString()))
                continue
            }
        }
        if (trimmed == "\\]" || trimmed.startsWith("\\end{equation") || trimmed.startsWith("\\end{align")) {
            inMathBlock = false
            out += PreviewBlock.MathBlock(renderLatexMath(mathBuf.toString()))
            continue
        }
        if (inMathBlock) {
            if (mathBuf.isNotEmpty()) mathBuf.append('\n')
            mathBuf.append(trimmed)
            continue
        }
        if (trimmed.startsWith("$$") && trimmed.endsWith("$$") && trimmed.length > 4) {
            out += PreviewBlock.MathBlock(renderLatexMath(trimmed.removeSurrounding("$$")))
            continue
        }
        when {
            trimmed.startsWith("\\section{") || trimmed.startsWith("\\section*{") ->
                out += PreviewBlock.LatexHeading(1, extractBraceArg(trimmed))
            trimmed.startsWith("\\subsection{") || trimmed.startsWith("\\subsection*{") ->
                out += PreviewBlock.LatexHeading(2, extractBraceArg(trimmed))
            trimmed.startsWith("\\subsubsection{") ->
                out += PreviewBlock.LatexHeading(3, extractBraceArg(trimmed))
            trimmed.startsWith("\\item") ->
                out += PreviewBlock.Bullet(renderLatexInline(trimmed.removePrefix("\\item").trim()))
            trimmed.startsWith("\\begin{") || trimmed.startsWith("\\end{") ||
                trimmed.startsWith("\\documentclass") || trimmed.startsWith("\\usepackage") -> Unit
            trimmed.isNotEmpty() ->
                out += PreviewBlock.Paragraph(renderLatexInline(trimmed))
        }
    }
    return out
}

private fun parseMarkdownInline(
    input: String,
    colors: androidx.compose.material3.ColorScheme,
    onOpenUrl: (String) -> Unit
): AnnotatedString = buildAnnotatedString {
    var i = 0
    while (i < input.length) {
        when {
            input.startsWith("**", i) -> {
                val end = input.indexOf("**", i + 2)
                if (end > i + 2) {
                    pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
                    append(input.substring(i + 2, end))
                    pop()
                    i = end + 2
                } else {
                    append(input[i]); i++
                }
            }
            input.startsWith("__", i) -> {
                val end = input.indexOf("__", i + 2)
                if (end > i + 2) {
                    pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
                    append(input.substring(i + 2, end))
                    pop()
                    i = end + 2
                } else {
                    append(input[i]); i++
                }
            }
            input.startsWith("~~", i) -> {
                val end = input.indexOf("~~", i + 2)
                if (end > i + 2) {
                    pushStyle(SpanStyle(textDecoration = TextDecoration.LineThrough))
                    append(input.substring(i + 2, end))
                    pop()
                    i = end + 2
                } else {
                    append(input[i]); i++
                }
            }
            input[i] == '[' -> {
                val closeBracket = input.indexOf(']', i + 1)
                if (closeBracket > i + 1 && closeBracket + 1 < input.length && input[closeBracket + 1] == '(') {
                    val closeParen = input.indexOf(')', closeBracket + 2)
                    if (closeParen > closeBracket + 2) {
                        val label = input.substring(i + 1, closeBracket)
                        val url = input.substring(closeBracket + 2, closeParen).trim()
                        val isWebUrl = url.startsWith("https://", ignoreCase = true) ||
                            url.startsWith("http://", ignoreCase = true)
                        if (isWebUrl) {
                            pushLink(
                                LinkAnnotation.Url(
                                    url = url,
                                    styles = TextLinkStyles(
                                        style = SpanStyle(
                                            color = colors.primary,
                                            textDecoration = TextDecoration.Underline
                                        )
                                    ),
                                    linkInteractionListener = { onOpenUrl(url) }
                                )
                            )
                            append(label)
                            pop()
                        } else {
                            pushStyle(SpanStyle(color = colors.primary, textDecoration = TextDecoration.Underline))
                            append(label)
                            pop()
                        }
                        i = closeParen + 1
                        continue
                    }
                }
                append(input[i]); i++
            }
            input[i] == '`' -> {
                val end = input.indexOf('`', i + 1)
                if (end > i + 1) {
                    pushStyle(
                        SpanStyle(
                            fontFamily = FontFamily.Monospace,
                            background = colors.surfaceContainerHighest,
                            color = colors.secondary
                        )
                    )
                    append(input.substring(i + 1, end))
                    pop()
                    i = end + 1
                } else {
                    append(input[i]); i++
                }
            }
            input[i] == '*' -> {
                val end = input.indexOf('*', i + 1)
                if (end > i + 1) {
                    pushStyle(SpanStyle(fontStyle = FontStyle.Italic))
                    append(input.substring(i + 1, end))
                    pop()
                    i = end + 1
                } else {
                    append(input[i]); i++
                }
            }
            else -> {
                append(input[i]); i++
            }
        }
    }
}

@Composable
private fun MathBlockCard(rendered: String) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = rendered,
            fontFamily = FontFamily.Monospace,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.tertiary,
            modifier = Modifier
                .padding(horizontal = 14.dp, vertical = 12.dp)
                .horizontalScroll(rememberScrollState())
        )
    }
}

private val LATEX_TEXTBF_RE = Regex("\\\\textbf\\{([^}]*)\\}")
private val LATEX_TEXTIT_RE = Regex("\\\\textit\\{([^}]*)\\}")
private val LATEX_TEXTTT_RE = Regex("\\\\texttt\\{([^}]*)\\}")
private val LATEX_INLINE_DOLLAR_RE = Regex("\\$([^$]+)\\$")
private val LATEX_FRAC_RE = Regex("\\\\frac\\{([^}]*)\\}\\{([^}]*)\\}")
private val LATEX_SQRT_RE = Regex("\\\\sqrt\\{([^}]*)\\}")
private val LATEX_CMD_TOKEN_RE = Regex("\\\\([A-Za-z]+)")

private val LATEX_SYMBOL_MAP = mapOf(
    "alpha" to "α", "beta" to "β", "gamma" to "γ", "delta" to "δ",
    "epsilon" to "ε", "theta" to "θ", "lambda" to "λ", "mu" to "μ",
    "pi" to "π", "sigma" to "σ", "phi" to "φ", "omega" to "ω",
    "Sigma" to "Σ", "Omega" to "Ω", "Delta" to "Δ",
    "sum" to "∑", "prod" to "∏", "int" to "∫", "infty" to "∞",
    "leq" to "≤", "geq" to "≥", "neq" to "≠", "approx" to "≈",
    "times" to "×", "cdot" to "·", "pm" to "±", "div" to "÷",
    "rightarrow" to "→", "to" to "→", "leftarrow" to "←", "Rightarrow" to "⇒",
    "forall" to "∀", "exists" to "∃", "in" to "∈", "notin" to "∉",
    "partial" to "∂", "nabla" to "∇"
)

internal fun extractBraceArg(line: String): String {
    val start = line.indexOf('{')
    if (start < 0) return line
    var depth = 0
    var end = -1
    for (idx in start until line.length) {
        when (line[idx]) {
            '{' -> depth++
            '}' -> {
                depth--
                if (depth == 0) {
                    end = idx
                    break
                }
            }
        }
    }
    return if (end > start) renderLatexInline(line.substring(start + 1, end)) else line
}

private fun renderLatexInline(input: String): String {
    val out = input
        .replace(LATEX_TEXTBF_RE, "$1")
        .replace(LATEX_TEXTIT_RE, "$1")
        .replace(LATEX_TEXTTT_RE, "`$1`")
        .replace(LATEX_INLINE_DOLLAR_RE) { renderLatexMath(it.groupValues[1]) }
    return renderLatexMath(out)
}

private fun renderLatexMath(expr: String): String {
    var s = expr.trim()
    s = s.replace(LATEX_FRAC_RE, "($1)/($2)")
    s = s.replace(LATEX_SQRT_RE, "√($1)")
    return LATEX_CMD_TOKEN_RE.replace(s) { m ->
        LATEX_SYMBOL_MAP[m.groupValues[1]] ?: m.value
    }
}

@Composable
private fun JsonPreviewContent(
    raw: String,
    onFormatJson: (() -> Unit)?,
    onMinifyJson: (() -> Unit)?
) {
    val colors = MaterialTheme.colorScheme
    val formatted by produceState<Result<String>?>(null, raw) {
        value = withContext(Dispatchers.Default) { JsonTools.format(raw) }
    }
    val result = formatted
    if (result == null) {
        CircularProgressIndicator()
        return
    }
    val tooLarge = result.exceptionOrNull() is DocumentTooLarge
    val validationError = result.exceptionOrNull()?.let { it.message ?: "Invalid JSON" }
    val pretty = result.getOrNull() ?: raw
    val highlighted = remember(pretty, colors) {
        if (pretty.length <= SyntaxHighlightVisualTransformation.HIGHLIGHT_CHAR_LIMIT) {
            highlightText(pretty, TextFormat.JSON, colors)
        } else {
            AnnotatedString(pretty)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = if (validationError == null) colors.secondaryContainer else colors.errorContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = when {
                        tooLarge -> stringResource(R.string.kt_preview_limit)
                        validationError == null -> stringResource(R.string.kt_json_valid)
                        else -> stringResource(R.string.kt_json_invalid, validationError)
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = if (validationError == null) colors.onSecondaryContainer else colors.onErrorContainer,
                    modifier = Modifier.weight(1f)
                )
                if (validationError == null || tooLarge) {
                    Row {
                        if (onFormatJson != null && !tooLarge) {
                            TextButton(onClick = onFormatJson) {
                                Text(stringResource(R.string.kt_json_format))
                            }
                        }
                        if (onMinifyJson != null) {
                            TextButton(onClick = onMinifyJson) {
                                Text(stringResource(R.string.kt_json_minify))
                            }
                        }
                    }
                }
            }
        }

        SelectionContainer {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = colors.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = highlighted,
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier
                        .padding(12.dp)
                        .horizontalScroll(rememberScrollState())
                )
            }
        }
    }
}
