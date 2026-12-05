package com.zafar.ichatai.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TokenEstimatorTest {
    @Test
    fun emptyIsZero() = assertEquals(0, TokenEstimator.estimate(""))

    @Test
    fun latinTextIsConservative() {
        // 35 chars -> 10 tokens at 3.5 chars/token (real tokenizers give ~8-9).
        assertEquals(10, TokenEstimator.estimate("a".repeat(35)))
    }

    @Test
    fun denseScriptsCountPerCharacter() {
        assertEquals(4, TokenEstimator.estimate("你好世界"))
        assertEquals(8, TokenEstimator.estimate("سلامدنیا"))
    }

    @Test
    fun messageAddsOverheadAndImages() {
        val base = TokenEstimator.estimate("hello")
        assertEquals(base + TokenEstimator.MESSAGE_OVERHEAD + 2 * TokenEstimator.IMAGE_TOKENS, TokenEstimator.estimateMessage("hello", 2))
    }

    @Test
    fun monotonic() {
        assertTrue(TokenEstimator.estimate("hello world, longer") > TokenEstimator.estimate("hello"))
    }
}
