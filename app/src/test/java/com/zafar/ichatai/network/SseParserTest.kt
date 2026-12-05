package com.zafar.ichatai.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SseParserTest {
    @Test
    fun parsesDataCommentsAndDone() {
        val p = SseParser()
        assertNull(p.feed(": OPENROUTER PROCESSING"))
        assertEquals(SseParser.Event.Data("""{"a":1}"""), p.feed("""data: {"a":1}"""))
        assertNull(p.feed(""))
        assertEquals(SseParser.Event.Done, p.feed("data: [DONE]"))
    }

    @Test
    fun joinsMultiLineEvents() {
        val p = SseParser()
        assertNull(p.feed("data: {\"a\":"))
        assertEquals(SseParser.Event.Data("{\"a\":\n1}"), p.feed("data: 1}"))
    }

    @Test
    fun bracesInsideStringsDoNotConfuseCompletion() {
        val p = SseParser()
        assertEquals(SseParser.Event.Data("""{"c":"}{"}"""), p.feed("""data: {"c":"}{"}"""))
    }

    @Test
    fun flushEmitsPending() {
        val p = SseParser()
        assertNull(p.feed("data: partial"))
        assertEquals(SseParser.Event.Data("partial"), p.flush())
        assertNull(p.flush())
    }
}
