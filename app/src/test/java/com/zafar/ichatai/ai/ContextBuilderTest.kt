package com.zafar.ichatai.ai

import com.zafar.ichatai.network.ApiRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ContextBuilderTest {

    private fun turn(id: Long, user: String, reply: String) = listOf(
        HistoryMessage(id, ApiRole.USER, user),
        HistoryMessage(id + 1, ApiRole.ASSISTANT, reply)
    )

    private fun input(
        history: List<HistoryMessage>,
        current: String = "And the follow-up?",
        summary: String? = null,
        memories: List<String> = emptyList(),
        contextLength: Int = 8_192,
        maxOutput: Int = 1_024
    ) = ContextInput(
        systemPrompt = "You are iChatAI.",
        summary = summary,
        memories = memories,
        history = history,
        currentText = current,
        contextLength = contextLength,
        maxOutputTokens = maxOutput
    )

    @Test
    fun followUpIncludesPreviousTurnInOrder() {
        val history = turn(1, "My name is Sam and I build Android apps.", "Nice to meet you, Sam!")
        val built = ContextBuilder.build(input(history, current = "What is my name?"))

        val roles = built.messages.map { it.role }
        assertEquals(listOf(ApiRole.SYSTEM, ApiRole.USER, ApiRole.ASSISTANT, ApiRole.USER), roles)
        assertEquals("My name is Sam and I build Android apps.", built.messages[1].textContent)
        assertEquals("What is my name?", built.messages.last().textContent)
        assertEquals(2, built.includedHistoryCount)
        assertEquals(0, built.droppedHistoryCount)
        assertNull(built.newestDroppedId)
    }

    @Test
    fun systemPromptIsAlwaysFirstAndContainsSummaryAndMemories() {
        val built = ContextBuilder.build(
            input(
                history = emptyList(),
                summary = "- Goals: ship v2",
                memories = listOf("Prefers Kotlin examples")
            )
        )
        val system = built.messages.first()
        assertEquals(ApiRole.SYSTEM, system.role)
        assertTrue(system.textContent.contains("You are iChatAI."))
        assertTrue(system.textContent.contains("ship v2"))
        assertTrue(system.textContent.contains("Prefers Kotlin examples"))
        assertTrue(built.usedSummary)
        assertEquals(1, built.usedMemoryCount)
    }

    @Test
    fun oldestTurnsAreDroppedFirstWhenOverBudget() {
        val long = "word ".repeat(400) // ~570 tokens
        val history = (0 until 20).flatMap { i -> turn(i * 2L + 1, "Q$i $long", "A$i $long") }
        val built = ContextBuilder.build(input(history, contextLength = 8_192, maxOutput = 1_024))

        assertTrue(built.droppedHistoryCount > 0)
        assertTrue(built.estimatedPromptTokens <= built.inputBudget)
        // The newest turn is always kept, the oldest is gone.
        assertTrue(built.messages[built.messages.size - 2].textContent.startsWith("A19"))
        assertFalse(built.messages.any { it.textContent.startsWith("Q0 ") })
        // Whole turns only: history starts with a user message.
        assertEquals(ApiRole.USER, built.messages[1].role)
        assertEquals(built.includedHistoryCount % 2, 0)
    }

    @Test
    fun failedTurnWithoutReplyIsNotSent() {
        val history = turn(1, "first", "reply") + HistoryMessage(3, ApiRole.USER, "failed question")
        val built = ContextBuilder.build(input(history))
        assertFalse(built.messages.any { it.textContent == "failed question" })
        assertEquals(2, built.includedHistoryCount)
    }

    @Test
    fun regeneratedDuplicatesKeepOnlyLastReply() {
        val history = listOf(
            HistoryMessage(1, ApiRole.USER, "q"),
            HistoryMessage(2, ApiRole.ASSISTANT, "old answer"),
            HistoryMessage(3, ApiRole.ASSISTANT, "new answer")
        )
        val turns = ContextBuilder.groupIntoTurns(history)
        assertEquals(1, turns.size)
        assertEquals("new answer", turns[0][1].content)
    }

    @Test
    fun summaryIsCappedToItsShareOfTheBudget() {
        val huge = "fact ".repeat(20_000)
        val built = ContextBuilder.build(input(emptyList(), summary = huge, contextLength = 8_192))
        val budget = ContextBuilder.inputBudget(8_192, 1_024)
        val systemTokens = TokenEstimator.estimate(built.messages.first().textContent)
        assertTrue(systemTokens <= (budget * AiConfig.SUMMARY_BUDGET_FRACTION).toInt() + 50)
    }

    @Test
    fun inputBudgetReservesOutputAndMargin() {
        assertEquals(8_192 - 1_024 - 819, ContextBuilder.inputBudget(8_192, 1_024))
        assertEquals(512, ContextBuilder.inputBudget(1_000, 2_048)) // floor
    }

    @Test
    fun truncateKeepsStart() {
        val text = "alpha beta gamma delta ".repeat(100)
        val cut = ContextBuilder.truncateToTokens(text, 20)
        assertTrue(cut.startsWith("alpha beta"))
        assertTrue(TokenEstimator.estimate(cut) <= 20)
    }

    @Test
    fun pastImagesAreReferencedAsText() {
        val history = listOf(
            HistoryMessage(1, ApiRole.USER, "what is this?", imageCount = 2),
            HistoryMessage(2, ApiRole.ASSISTANT, "A cat.")
        )
        val built = ContextBuilder.build(input(history))
        assertTrue(built.messages[1].textContent.contains("2 images attached earlier"))
        assertEquals(0, built.messages[1].imageCount)
    }

    @Test
    fun aLongTextFileIsCutAndTheModelIsTold() {
        val file = Attachment.Text("log.txt", "START " + "line of a very long log. ".repeat(20_000))
        val built = ContextBuilder.build(input(emptyList(), current = "What failed?").copy(currentAttachments = listOf(file)))
        val text = built.messages.last().textContent
        assertTrue(text.startsWith("<file name=\"log.txt\">\nSTART"))
        assertTrue(text.contains("the rest was not sent"))
        assertTrue(text.endsWith("What failed?"))
        assertTrue(built.estimatedPromptTokens <= built.inputBudget)
    }

    @Test
    fun aTurnTooBigWithItsAttachmentsKeepsItsWords() {
        val history = listOf(
            HistoryMessage(1, ApiRole.USER, "Read this.", fileNames = listOf("book.pdf"), attachments = listOf(Attachment.Pdf("book.pdf", "data:", pages = 500))),
            HistoryMessage(2, ApiRole.ASSISTANT, "Done.")
        )
        val message = ContextBuilder.build(input(history)).messages[1]
        assertEquals("[attached earlier: book.pdf]\nRead this.", message.content)
    }
}
