package com.zafar.ichatai.network

/**
 * Minimal Server-Sent Events line parser for OpenAI-compatible streams.
 *
 * Feed it one line at a time; it returns the payload of a complete `data:` event, [DONE] for the
 * terminal `data: [DONE]`, or null for comments (`: OPENROUTER PROCESSING`), blank separators,
 * and other fields. Multi-line `data:` events are joined with '\n' as the SSE spec requires.
 */
class SseParser {
    private val buffer = StringBuilder()

    sealed interface Event {
        data class Data(val payload: String) : Event
        data object Done : Event
    }

    fun feed(line: String): Event? {
        if (line.isEmpty()) return flush()
        if (line.startsWith(":")) return null // comment / keep-alive
        if (!line.startsWith("data:")) return null // event:, id:, retry: are not used by OpenRouter
        val value = line.removePrefix("data:").let { if (it.startsWith(" ")) it.substring(1) else it }
        if (value == "[DONE]") {
            buffer.setLength(0)
            return Event.Done
        }
        if (buffer.isNotEmpty()) buffer.append('\n')
        buffer.append(value)
        // OpenRouter sends one JSON object per line; emit eagerly when the buffer looks complete so
        // streams that omit the blank separator line still work.
        val text = buffer.toString()
        return if (looksLikeCompleteJson(text)) {
            buffer.setLength(0)
            Event.Data(text)
        } else {
            null
        }
    }

    /** Call at end of stream to emit any pending event. */
    fun flush(): Event? {
        if (buffer.isEmpty()) return null
        val text = buffer.toString()
        buffer.setLength(0)
        return Event.Data(text)
    }

    private fun looksLikeCompleteJson(text: String): Boolean {
        val trimmed = text.trim()
        if (!(trimmed.startsWith("{") && trimmed.endsWith("}"))) return false
        var depth = 0
        var inString = false
        var escaped = false
        for (c in trimmed) {
            if (inString) {
                when {
                    escaped -> escaped = false
                    c == '\\' -> escaped = true
                    c == '"' -> inString = false
                }
            } else {
                when (c) {
                    '"' -> inString = true
                    '{' -> depth++
                    '}' -> depth--
                }
            }
        }
        return depth == 0 && !inString
    }
}
