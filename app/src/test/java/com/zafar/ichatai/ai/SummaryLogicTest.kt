package com.zafar.ichatai.ai

import com.zafar.ichatai.network.ApiRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SummaryLogicTest {

    private fun history(turns: Int, words: Int = 200): List<HistoryMessage> = (0 until turns).flatMap { i ->
        listOf(
            HistoryMessage(i * 2L + 1, ApiRole.USER, "question $i " + "w ".repeat(words)),
            HistoryMessage(i * 2L + 2, ApiRole.ASSISTANT, "answer $i " + "w ".repeat(words))
        )
    }

    @Test
    fun shortConversationIsNotSummarized() {
        assertNull(SummaryLogic.plan(history(3), 0, 8_192, contextWasTruncated = false))
    }

    @Test
    fun longConversationKeepsRecentMessagesOut() {
        val h = history(20, words = 300)
        val plan = assertNotNullPlan(SummaryLogic.plan(h, 0, 8_192, contextWasTruncated = false))
        val recentIds = h.takeLast(AiConfig.KEEP_RECENT_MESSAGES).map { it.id }.toSet()
        assertTrue(plan.messages.none { it.id in recentIds })
        assertEquals(ApiRole.ASSISTANT, plan.messages.last().role) // never splits a turn
        assertEquals(plan.messages.last().id, plan.coversUpToId)
    }

    @Test
    fun alreadySummarizedMessagesAreNotResent() {
        val h = history(20, words = 300)
        val first = assertNotNullPlan(SummaryLogic.plan(h, 0, 8_192, contextWasTruncated = true))
        val second = SummaryLogic.plan(h, first.coversUpToId, 8_192, contextWasTruncated = true)
        if (second != null) assertTrue(second.messages.all { it.id > first.coversUpToId })
    }

    @Test
    fun parsesJsonWithFencesAndMemories() {
        val reply = """
            Here you go:
            ```json
            {"title": "Orbit app planning", "summary": "- Goals: ship Orbit", "memories": [{"content": "Is building an app called Orbit", "category": "project", "importance": 4}]}
            ```
        """.trimIndent()
        val result = SummaryLogic.parse(reply)!!
        assertEquals("- Goals: ship Orbit", result.summary)
        assertEquals("Orbit app planning", result.title)
        assertEquals(1, result.memories.size)
        assertEquals(MemoryCategory.PROJECT, result.memories[0].category)
    }

    @Test
    fun objectSummaryIsAccepted() {
        val result = SummaryLogic.parse("""{"title":"T","summary":{"Goals":["a"]}}""")
        assertNotNull(result)
        assertTrue(result!!.summary.contains("Goals"))
    }

    @Test
    fun garbageIsRejected() {
        assertNull(SummaryLogic.parse(""))
        assertNull(SummaryLogic.parse("{not json"))
        assertNull(SummaryLogic.parse("ok"))
    }

    @Test
    fun promptIncludesPreviousSummary() {
        val plan = SummaryPlan(history(1), 2)
        val prompt = SummaryLogic.buildPrompt("- old fact", plan, memoryEnabled = false)
        assertEquals(2, prompt.size)
        assertTrue(prompt[1].textContent.contains("- old fact"))
        assertTrue(!prompt[0].textContent.contains("memories"))
    }

    private fun assertNotNullPlan(plan: SummaryPlan?): SummaryPlan {
        assertNotNull(plan)
        return plan!!
    }
}
