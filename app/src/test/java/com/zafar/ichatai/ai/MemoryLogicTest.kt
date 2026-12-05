package com.zafar.ichatai.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryLogicTest {

    @Test
    fun explicitRequestIsDetected() {
        assertEquals("I prefer Kotlin over Java", MemoryExtractor.explicitRequest("Remember that I prefer Kotlin over Java."))
        assertEquals("my project is called Orbit", MemoryExtractor.explicitRequest("please remember: my project is called Orbit"))
        assertNull(MemoryExtractor.explicitRequest("Do you remember the 90s?"))
        assertNull(MemoryExtractor.explicitRequest("How do I make the app remember login?"))
    }

    @Test
    fun sensitiveContentIsNeverStored() {
        assertNull(MemoryExtractor.explicitRequest("Remember that my password is hunter22"))
        assertTrue(MemoryExtractor.isSensitive("My card number is 4111 1111 1111 1111"))
        assertTrue(MemoryExtractor.isSensitive("email me at someone@example.com"))
        assertTrue(MemoryExtractor.isSensitive("I was diagnosed with diabetes"))
    }

    @Test
    fun sensitiveTermsMatchWholeWordStartsOnly() {
        assertFalse(MemoryExtractor.isSensitive("I archive my notes every Friday"))
        assertFalse(MemoryExtractor.isSensitive("My favourite dish is hotpot"))
        assertTrue(MemoryExtractor.isSensitive("My OTP is late"))
    }

    @Test
    fun duplicatesAreRejected() {
        assertTrue(MemoryExtractor.isDuplicate("Prefers Kotlin code examples", "prefers kotlin code examples"))
        assertFalse(MemoryExtractor.isDuplicate("Prefers Kotlin code examples", "Works at a bakery in Lahore"))
        val filtered = MemoryExtractor.filterCandidates(
            listOf(
                MemoryCandidate("Prefers Kotlin code examples", "preference", 4),
                MemoryCandidate("Is building an app called Orbit", "PROJECT", 9),
                MemoryCandidate("short", "fact", 3)
            ),
            existing = listOf("prefers kotlin code examples")
        )
        assertEquals(1, filtered.size)
        assertEquals("project", filtered[0].category)
        assertEquals(5, filtered[0].importance)
    }

    @Test
    fun retrievalPrefersRelevantMemories() {
        val now = 1_000_000_000_000L
        val memories = listOf(
            MemoryItem(1, "Is building an Android app called Orbit with Jetpack Compose", MemoryCategory.PROJECT, 3, now),
            MemoryItem(2, "Has a dog named Biscuit", MemoryCategory.FACT, 3, now),
            MemoryItem(3, "Always answer in British English", MemoryCategory.INSTRUCTION, 5, now)
        )
        val ranked = MemoryRetriever.rank(memories, "How do I add navigation to my Compose app?", now = now)
        assertEquals(3L, ranked.first().id) // standing instruction is always included
        assertTrue(ranked.any { it.id == 1L })
        assertFalse(ranked.any { it.id == 2L })
    }

    @Test
    fun retrievalOfIrrelevantQueryReturnsOnlyStandingInstructions() {
        val memories = listOf(MemoryItem(2, "Has a dog named Biscuit", MemoryCategory.FACT, 3, 0))
        assertTrue(MemoryRetriever.rank(memories, "Explain quantum tunnelling").isEmpty())
    }
}
