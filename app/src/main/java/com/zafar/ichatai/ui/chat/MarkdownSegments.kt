package com.zafar.ichatai.ui.chat

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import com.zafar.ichatai.ui.theme.CodeComment
import com.zafar.ichatai.ui.theme.CodeKeyword
import com.zafar.ichatai.ui.theme.CodeNumber
import com.zafar.ichatai.ui.theme.CodeString
import com.zafar.ichatai.ui.theme.CodeText
import com.zafar.ichatai.ui.theme.CodeType

/** A piece of an assistant message: Markdown prose or a fenced code block. */
sealed interface MessageSegment {
    data class Prose(val markdown: String) : MessageSegment
    data class Code(val language: String, val code: String, val isClosed: Boolean) : MessageSegment
}

/**
 * Splits Markdown into prose and fenced code blocks so code can get its own component (copy button,
 * horizontal scroll, highlighting). Handles an unterminated fence (common while streaming).
 */
object MarkdownSegments {
    private val fence = Regex("^\\s{0,3}(```|~~~)\\s*([\\w#+.\\-]*)\\s*$")

    fun parse(text: String): List<MessageSegment> {
        val segments = mutableListOf<MessageSegment>()
        val prose = StringBuilder()
        val code = StringBuilder()
        var inCode = false
        var fenceToken = ""
        var language = ""

        fun flushProse() {
            val p = prose.toString().trim('\n')
            if (p.isNotBlank()) segments += MessageSegment.Prose(p)
            prose.setLength(0)
        }

        for (line in text.split('\n')) {
            val match = fence.matchEntire(line)
            if (!inCode && match != null) {
                flushProse()
                inCode = true
                fenceToken = match.groupValues[1]
                language = match.groupValues[2]
                code.setLength(0)
            } else if (inCode && line.trim() == fenceToken) {
                segments += MessageSegment.Code(language, code.toString().trimEnd('\n'), isClosed = true)
                inCode = false
            } else if (inCode) {
                code.append(line).append('\n')
            } else {
                prose.append(line).append('\n')
            }
        }
        if (inCode) segments += MessageSegment.Code(language, code.toString().trimEnd('\n'), isClosed = false)
        flushProse()
        return segments
    }
}

/**
 * Small, dependency-free highlighter covering the languages people paste most. It colours comments,
 * strings, numbers, keywords and capitalised types. Not a parser: good enough for reading, never wrong
 * in a way that hides text.
 */
object SyntaxHighlighter {
    private val keywords = setOf(
        // C-family / JVM / JS / Swift / Go / Rust
        "abstract", "as", "async", "await", "break", "case", "catch", "class", "const", "continue", "data", "def",
        "default", "do", "else", "enum", "export", "extends", "false", "final", "finally", "for", "fun", "func",
        "function", "if", "impl", "import", "in", "interface", "internal", "is", "let", "match", "mut", "new", "null",
        "nil", "None", "object", "override", "package", "private", "protected", "pub", "public", "return", "sealed",
        "static", "struct", "super", "suspend", "switch", "this", "self", "throw", "throws", "trait", "true", "True",
        "False", "try", "type", "typeof", "val", "var", "void", "when", "where", "while", "with", "yield", "lambda",
        "from", "pass", "elif", "except", "raise", "and", "or", "not", "using", "namespace", "go", "defer", "chan",
        "select", "SELECT", "FROM", "WHERE", "INSERT", "UPDATE", "DELETE", "JOIN", "ON", "GROUP", "BY", "ORDER", "INTO", "VALUES"
    )

    private val token = Regex(
        "(//[^\\n]*|#(?![{\\[])[^\\n]*|/\\*[\\s\\S]*?\\*/|--[^\\n]*)" + // 1 comments (//, #, /* */, SQL --)
            "|(\"(?:\\\\.|[^\"\\\\])*\"|'(?:\\\\.|[^'\\\\])*'|`(?:\\\\.|[^`\\\\])*`)" + // 2 strings
            "|\\b(\\d+(?:\\.\\d+)?[fFLdD]?|0x[0-9a-fA-F]+)\\b" + // 3 numbers
            "|\\b([A-Za-z_][A-Za-z0-9_]*)\\b" // 4 identifiers
    )

    fun highlight(code: String, language: String): AnnotatedString {
        if (code.length > MAX_HIGHLIGHT_CHARS || language.lowercase() in plainLanguages) {
            return AnnotatedString(code)
        }
        val hashComments = language.lowercase() in hashCommentLanguages
        return buildAnnotatedString {
            append(code)
            addStyle(SpanStyle(color = CodeText), 0, code.length)
            for (m in token.findAll(code)) {
                val range = m.range
                val style: SpanStyle? = when {
                    m.groups[1] != null ->
                        if (m.value.startsWith("#") && !hashComments) null
                        else SpanStyle(color = CodeComment, fontStyle = FontStyle.Italic)
                    m.groups[2] != null -> SpanStyle(color = CodeString)
                    m.groups[3] != null -> SpanStyle(color = CodeNumber)
                    m.value in keywords -> SpanStyle(color = CodeKeyword)
                    m.value.first().isUpperCase() -> SpanStyle(color = CodeType)
                    else -> null
                }
                if (style != null) addStyle(style, range.first, range.last + 1)
            }
        }
    }

    private val plainLanguages = setOf("text", "txt", "plain", "markdown", "md", "output", "console")
    private val hashCommentLanguages = setOf("python", "py", "bash", "sh", "shell", "zsh", "ruby", "rb", "yaml", "yml", "toml", "r", "perl", "dockerfile", "makefile", "powershell", "ps1", "")
    private const val MAX_HIGHLIGHT_CHARS = 20_000
}
