package com.pocketai.app.data.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EpisodicFactExtractorTest {

    @Test
    fun testExtractUserName() {
        val message = "Hello, my name is Adarsh Sharma and I need assistance."
        val facts = EpisodicFactExtractor.extract(message)

        assertEquals(1, facts.size)
        assertEquals("user_name", facts[0].key)
        assertEquals("User's name is Adarsh Sharma", facts[0].content)
        assertEquals("identity", facts[0].category)
    }

    @Test
    fun testExtractUserOccupation() {
        val message = "I work as a software engineer at a startup."
        val facts = EpisodicFactExtractor.extract(message)

        assertEquals(1, facts.size)
        assertEquals("user_occupation", facts[0].key)
        assertEquals("User works as a software engineer at a startup", facts[0].content)
        assertEquals("identity", facts[0].category)
    }

    @Test
    fun testExtractUserPreference() {
        val message = "When using the chat interface, I prefer dark mode."
        val facts = EpisodicFactExtractor.extract(message)

        assertEquals(1, facts.size)
        assertEquals("user_preference", facts[0].key)
        assertEquals("User prefers dark mode", facts[0].content)
        assertEquals("preference", facts[0].category)
    }

    @Test
    fun testExtractExplicitNote() {
        val message = "Please remember that my phone has 4GB of RAM."
        val facts = EpisodicFactExtractor.extract(message)

        assertEquals(1, facts.size)
        assertEquals("explicit_note", facts[0].key)
        assertEquals("my phone has 4GB of RAM", facts[0].content)
        assertEquals("user_note", facts[0].category)
    }

    @Test
    fun testIgnoresGenericConversationalMessage() {
        val message = "What is the weather outside right now?"
        val facts = EpisodicFactExtractor.extract(message)

        assertTrue(facts.isEmpty())
    }

    @Test
    fun testExtractStandaloneDeviceInfo() {
        val message = "My phone has 128GB of internal storage."
        val facts = EpisodicFactExtractor.extract(message)

        assertEquals(1, facts.size)
        assertEquals("device_info", facts[0].key)
        assertEquals("User's phone has 128GB of internal storage", facts[0].content)
        assertEquals("device", facts[0].category)
    }

    @Test
    fun testExtractBothWhenInSeparateClauses() {
        val message = "My phone has 4GB of RAM. Please remember that I prefer dark mode."
        val facts = EpisodicFactExtractor.extract(message)

        assertEquals(2, facts.size)
        val deviceFact = facts.first { it.key == "device_info" }
        val noteFact = facts.first { it.key == "explicit_note" }
        assertEquals("User's phone has 4GB of RAM", deviceFact.content)
        assertEquals("I prefer dark mode", noteFact.content)
    }

    @Test
    fun testExtractUserNameWithVariousConjunctions() {
        val message = "Hello, call me Sarah Connor because I am on a mission."
        val facts = EpisodicFactExtractor.extract(message)

        assertEquals(1, facts.size)
        assertEquals("user_name", facts[0].key)
        assertEquals("User's name is Sarah Connor", facts[0].content)
    }
}
