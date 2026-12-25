package com.kerneldroid.karchiver.text.format

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import com.kerneldroid.karchiver.text.api.TextFormat
import java.util.Locale

fun detectTextFormat(fileName: String): TextFormat {
    val ext = fileName.substringAfterLast('.', "").lowercase(Locale.US)
    return when (ext) {
        "md", "markdown", "mdx" -> TextFormat.MARKDOWN
        "tex", "latex", "sty", "cls", "bib" -> TextFormat.LATEX
        "json", "geojson" -> TextFormat.JSON
        "xml", "html", "htm", "svg", "xhtml" -> TextFormat.XML_HTML
        "yml", "yaml", "ini", "conf", "cfg", "toml", "prop", "properties", "env" -> TextFormat.YAML_INI
        "kt", "kts", "java", "rs", "py", "js", "ts", "tsx", "jsx", "c", "cpp", "h", "hpp",
        "sh", "bash", "zsh", "sql", "css", "scss", "go", "dart", "lua", "smali",
        "gradle", "json5" -> TextFormat.CODE
        else -> TextFormat.PLAIN
    }
}

class SyntaxHighlightVisualTransformation(
    private val format: TextFormat,
    private val colors: ColorScheme,
    private val searchQuery: String = "",
    private val searchCaseSensitive: Boolean = false
) : VisualTransformation {

    private var cachedRaw: String? = null
    private var cachedResult: TransformedText? = null

    override fun filter(text: AnnotatedString): TransformedText {
        val raw = text.text
        if (format == TextFormat.PLAIN && searchQuery.isEmpty()) {
            return TransformedText(text, OffsetMapping.Identity)
        }
        if (raw == cachedRaw && cachedResult != null) {
            return cachedResult!!
        }
        val highlighted = if (raw.length <= HIGHLIGHT_CHAR_LIMIT) {
            highlightText(raw, format, colors, searchQuery, searchCaseSensitive)
        } else {
            text
        }
        return TransformedText(highlighted, OffsetMapping.Identity).also {
            cachedRaw = raw
            cachedResult = it
        }
    }

    companion object {
        const val HIGHLIGHT_CHAR_LIMIT = 40_000
    }
}

fun highlightText(
    raw: String,
    format: TextFormat,
    colors: ColorScheme,
    searchQuery: String = "",
    searchCaseSensitive: Boolean = false
): AnnotatedString = buildAnnotatedString {
    append(raw)
    when (format) {
        TextFormat.MARKDOWN -> applyMarkdownSpans(this, raw, colors)
        TextFormat.LATEX -> applyLatexSpans(this, raw, colors)
        TextFormat.JSON -> applyJsonSpans(this, raw, colors)
        TextFormat.XML_HTML -> applyXmlSpans(this, raw, colors)
        TextFormat.YAML_INI -> applyYamlIniSpans(this, raw, colors)
        TextFormat.CODE -> applyCodeSpans(this, raw, colors)
        TextFormat.PLAIN -> Unit
    }
    if (searchQuery.isNotEmpty()) {
        val matchBg = colors.tertiaryContainer
        val matchFg = colors.onTertiaryContainer
        var idx = raw.indexOf(searchQuery, ignoreCase = !searchCaseSensitive)
        var count = 0
        while (idx >= 0 && count < 500) {
            addStyle(
                SpanStyle(background = matchBg, color = matchFg, fontWeight = FontWeight.Bold),
                idx,
                idx + searchQuery.length
            )
            idx = raw.indexOf(searchQuery, idx + searchQuery.length, ignoreCase = !searchCaseSensitive)
            count++
        }
    }
}

private val MD_HEADING_RE = Regex("^(#{1,6})\\s+.*$", RegexOption.MULTILINE)
private val MD_CODE_BLOCK_RE = Regex("```[\\s\\S]*?```")
private val MD_INLINE_CODE_RE = Regex("`[^`\\n]+`")
private val MD_BOLD_RE = Regex("\\*\\*[^*\\n]+\\*\\*|__[^_\\n]+__")
private val MD_ITALIC_RE = Regex("(?<!\\*)\\*[^*\\n]+\\*(?!\\*)")
private val MD_LINK_RE = Regex("\\[[^\\]\\n]+]\\([^)\\n]+\\)")
private val MD_QUOTE_RE = Regex("^>.*$", RegexOption.MULTILINE)

private fun applyMarkdownSpans(b: AnnotatedString.Builder, raw: String, colors: ColorScheme) {
    val blockRanges = ArrayList<IntRange>()
    MD_CODE_BLOCK_RE.findAll(raw).forEach { m ->
        val start = m.range.first
        val end = m.range.last + 1
        blockRanges.add(start until end)
        b.addStyle(
            SpanStyle(
                color = colors.secondary,
                background = colors.surfaceContainerHigh,
                fontFamily = FontFamily.Monospace
            ),
            start,
            end
        )
    }
    val inlineRanges = ArrayList<IntRange>()
    MD_INLINE_CODE_RE.findAll(raw).forEach { m ->
        val start = m.range.first
        if (!isInsideAnyRange(start, blockRanges)) {
            val end = m.range.last + 1
            inlineRanges.add(start until end)
            b.addStyle(
                SpanStyle(
                    color = colors.secondary,
                    background = colors.surfaceContainerHighest,
                    fontFamily = FontFamily.Monospace
                ),
                start,
                end
            )
        }
    }
    val codeRanges = ArrayList<IntRange>(blockRanges.size + inlineRanges.size)
    codeRanges.addAll(blockRanges)
    codeRanges.addAll(inlineRanges)
    codeRanges.sortBy { it.first }
    MD_HEADING_RE.findAll(raw).forEach { m ->
        if (!isInsideAnyRange(m.range.first, codeRanges)) {
            b.addStyle(SpanStyle(color = colors.primary, fontWeight = FontWeight.Bold), m.range.first, m.range.last + 1)
        }
    }
    MD_QUOTE_RE.findAll(raw).forEach { m ->
        if (!isInsideAnyRange(m.range.first, codeRanges)) {
            b.addStyle(SpanStyle(color = colors.onSurfaceVariant, fontStyle = FontStyle.Italic), m.range.first, m.range.last + 1)
        }
    }
    MD_BOLD_RE.findAll(raw).forEach { m ->
        if (!isInsideAnyRange(m.range.first, codeRanges)) {
            b.addStyle(SpanStyle(fontWeight = FontWeight.Bold), m.range.first, m.range.last + 1)
        }
    }
    MD_ITALIC_RE.findAll(raw).forEach { m ->
        if (!isInsideAnyRange(m.range.first, codeRanges)) {
            b.addStyle(SpanStyle(fontStyle = FontStyle.Italic), m.range.first, m.range.last + 1)
        }
    }
    MD_LINK_RE.findAll(raw).forEach { m ->
        if (!isInsideAnyRange(m.range.first, codeRanges)) {
            b.addStyle(SpanStyle(color = colors.tertiary), m.range.first, m.range.last + 1)
        }
    }
}

private val TEX_COMMENT_RE = Regex("(?<!\\\\)%.*$", RegexOption.MULTILINE)
private val TEX_COMMAND_RE = Regex("\\\\[A-Za-z@]+\\*?")
private val TEX_DISPLAY_MATH_RE = Regex("\\$\\$[\\s\\S]*?\\$\\$")
private val TEX_INLINE_MATH_RE = Regex("(?<!\\$)\\$[^$\\n]+\\$(?!\\$)")
private val TEX_BRACE_RE = Regex("[{}]")

private fun applyLatexSpans(b: AnnotatedString.Builder, raw: String, colors: ColorScheme) {
    TEX_DISPLAY_MATH_RE.findAll(raw).forEach { m ->
        b.addStyle(SpanStyle(color = colors.tertiary, background = colors.surfaceContainerHigh), m.range.first, m.range.last + 1)
    }
    TEX_INLINE_MATH_RE.findAll(raw).forEach { m ->
        b.addStyle(SpanStyle(color = colors.tertiary), m.range.first, m.range.last + 1)
    }
    TEX_COMMAND_RE.findAll(raw).forEach { m ->
        b.addStyle(SpanStyle(color = colors.primary, fontWeight = FontWeight.Medium), m.range.first, m.range.last + 1)
    }
    TEX_BRACE_RE.findAll(raw).forEach { m ->
        b.addStyle(SpanStyle(color = colors.secondary, fontWeight = FontWeight.Bold), m.range.first, m.range.last + 1)
    }
    TEX_COMMENT_RE.findAll(raw).forEach { m ->
        b.addStyle(
            SpanStyle(color = colors.onSurfaceVariant, fontStyle = FontStyle.Italic, fontWeight = FontWeight.Normal),
            m.range.first,
            m.range.last + 1
        )
    }
}

// Non-recursive string literal pattern to avoid StackOverflowError on Android ART regex engine.
private val JSON_STR_ALL_RE = Regex("\"[^\"\\\\]*(?:\\\\.[^\"\\\\]*)*\"")
private val JSON_NUM_RE = Regex("(?<=[:\\[,\\s])-?\\d+(?:\\.\\d+)?(?:[eE][+-]?\\d+)?")
private val JSON_BOOL_RE = Regex("\\b(true|false|null)\\b")

private fun applyJsonSpans(b: AnnotatedString.Builder, raw: String, colors: ColorScheme) {
    val stringRanges = ArrayList<IntRange>()
    JSON_STR_ALL_RE.findAll(raw).forEach { m ->
        val start = m.range.first
        val end = m.range.last + 1
        stringRanges.add(start until end)
        var after = end
        while (after < raw.length && raw[after].isWhitespace()) after++
        val isKey = after < raw.length && raw[after] == ':'
        if (isKey) {
            b.addStyle(SpanStyle(color = colors.primary, fontWeight = FontWeight.Medium), start, end)
        } else {
            b.addStyle(SpanStyle(color = colors.tertiary), start, end)
        }
    }
    JSON_NUM_RE.findAll(raw).forEach { m ->
        if (!isInsideAnyRange(m.range.first, stringRanges)) {
            b.addStyle(SpanStyle(color = colors.secondary), m.range.first, m.range.last + 1)
        }
    }
    JSON_BOOL_RE.findAll(raw).forEach { m ->
        if (!isInsideAnyRange(m.range.first, stringRanges)) {
            b.addStyle(SpanStyle(color = colors.error, fontWeight = FontWeight.Medium), m.range.first, m.range.last + 1)
        }
    }
}

private val XML_COMMENT_RE = Regex("<!--[\\s\\S]*?-->")
private val XML_TAG_RE = Regex("</?[A-Za-z0-9:_-]+|/?>")
private val XML_ATTR_RE = Regex("\\b[A-Za-z0-9:_-]+(?==)")
private val XML_STR_RE = Regex("\"[^\"]*\"")

private fun applyXmlSpans(b: AnnotatedString.Builder, raw: String, colors: ColorScheme) {
    XML_TAG_RE.findAll(raw).forEach { m ->
        b.addStyle(SpanStyle(color = colors.primary, fontWeight = FontWeight.Medium), m.range.first, m.range.last + 1)
    }
    XML_ATTR_RE.findAll(raw).forEach { m ->
        b.addStyle(SpanStyle(color = colors.secondary), m.range.first, m.range.last + 1)
    }
    XML_STR_RE.findAll(raw).forEach { m ->
        b.addStyle(SpanStyle(color = colors.tertiary), m.range.first, m.range.last + 1)
    }
    XML_COMMENT_RE.findAll(raw).forEach { m ->
        b.addStyle(
            SpanStyle(color = colors.onSurfaceVariant, fontStyle = FontStyle.Italic, fontWeight = FontWeight.Normal),
            m.range.first,
            m.range.last + 1
        )
    }
}

private val CFG_COMMENT_RE = Regex("^\\s*[#;].*$", RegexOption.MULTILINE)
private val CFG_SECTION_RE = Regex("^\\s*\\[[^\\]]+\\]\\s*$", RegexOption.MULTILINE)
private val CFG_KEY_RE = Regex("^\\s*([A-Za-z0-9_.-]+)(?=\\s*[:=])", RegexOption.MULTILINE)

private fun applyYamlIniSpans(b: AnnotatedString.Builder, raw: String, colors: ColorScheme) {
    CFG_SECTION_RE.findAll(raw).forEach { m ->
        b.addStyle(SpanStyle(color = colors.secondary, fontWeight = FontWeight.Bold), m.range.first, m.range.last + 1)
    }
    CFG_KEY_RE.findAll(raw).forEach { m ->
        val g = m.groups[1] ?: return@forEach
        b.addStyle(SpanStyle(color = colors.primary, fontWeight = FontWeight.Medium), g.range.first, g.range.last + 1)
    }
    CFG_COMMENT_RE.findAll(raw).forEach { m ->
        b.addStyle(
            SpanStyle(color = colors.onSurfaceVariant, fontStyle = FontStyle.Italic, fontWeight = FontWeight.Normal),
            m.range.first,
            m.range.last + 1
        )
    }
}

private val CODE_KW_RE = Regex("\\b(fun|val|var|class|object|interface|return|if|else|when|for|while|import|package|fn|let|mut|pub|struct|enum|impl|def|const|async|await|try|catch|true|false|null)\\b")
private val CODE_STR_RE = Regex("\"[^\"\\\\]*(?:\\\\.[^\"\\\\]*)*\"")
private val CODE_SLASH_COMMENT_RE = Regex("//.*$", RegexOption.MULTILINE)
private val CODE_HASH_COMMENT_RE = Regex("^\\s*#(?!include\\b|define\\b|ifdef\\b|ifndef\\b|endif\\b|pragma\\b|if\\b|else\\b|elif\\b).*$", RegexOption.MULTILINE)

private fun applyCodeSpans(b: AnnotatedString.Builder, raw: String, colors: ColorScheme) {
    val stringRanges = ArrayList<IntRange>()
    CODE_STR_RE.findAll(raw).forEach { m ->
        val start = m.range.first
        val end = m.range.last + 1
        stringRanges.add(start until end)
        b.addStyle(SpanStyle(color = colors.tertiary), start, end)
    }
    val commentRanges = ArrayList<IntRange>()
    CODE_SLASH_COMMENT_RE.findAll(raw).forEach { m ->
        if (!isInsideAnyRange(m.range.first, stringRanges)) {
            val start = m.range.first
            val end = m.range.last + 1
            commentRanges.add(start until end)
            b.addStyle(
                SpanStyle(color = colors.onSurfaceVariant, fontStyle = FontStyle.Italic, fontWeight = FontWeight.Normal),
                start,
                end
            )
        }
    }
    CODE_HASH_COMMENT_RE.findAll(raw).forEach { m ->
        if (!isInsideAnyRange(m.range.first, stringRanges)) {
            val start = m.range.first
            val end = m.range.last + 1
            commentRanges.add(start until end)
            b.addStyle(
                SpanStyle(color = colors.onSurfaceVariant, fontStyle = FontStyle.Italic, fontWeight = FontWeight.Normal),
                start,
                end
            )
        }
    }
    commentRanges.sortBy { it.first }
    CODE_KW_RE.findAll(raw).forEach { m ->
        val pos = m.range.first
        if (!isInsideAnyRange(pos, stringRanges) && !isInsideAnyRange(pos, commentRanges)) {
            b.addStyle(SpanStyle(color = colors.primary, fontWeight = FontWeight.Medium), pos, m.range.last + 1)
        }
    }
}

private fun isInsideAnyRange(pos: Int, ranges: List<IntRange>): Boolean {
    var lo = 0
    var hi = ranges.lastIndex
    while (lo <= hi) {
        val mid = (lo + hi) ushr 1
        val r = ranges[mid]
        when {
            pos < r.first -> hi = mid - 1
            pos > r.last -> lo = mid + 1
            else -> return true
        }
    }
    return false
}
