package com.pocketai.app.orchestrator

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolCallParserTest {

    @Test
    fun testParseXmlToolCall() {
        val modelOutput = "I can inspect your device battery.\n<tool_call><name>get_battery_status</name></tool_call>\nStand by."
        val parsed = ToolCallParser.parse(modelOutput)

        assertEquals(1, parsed.size)
        assertEquals("get_battery_status", parsed[0].toolName)
        assertTrue(parsed[0].arguments.isEmpty())
    }

    @Test
    fun testParseXmlToolCallWithParams() {
        val modelOutput = "<tool_call><name>adjust_volume</name><params>direction=up</params></tool_call>"
        val parsed = ToolCallParser.parse(modelOutput)

        assertEquals(1, parsed.size)
        assertEquals("adjust_volume", parsed[0].toolName)
        assertEquals("up", parsed[0].arguments["direction"])
    }

    @Test
    fun testParseJsonToolCall() {
        val modelOutput = "```json\n{\"tool\": \"trigger_haptic\", \"parameters\": {\"duration_ms\": \"200\"}}\n```"
        val parsed = ToolCallParser.parse(modelOutput)

        assertEquals(1, parsed.size)
        assertEquals("trigger_haptic", parsed[0].toolName)
        assertEquals("200", parsed[0].arguments["duration_ms"])
    }

    @Test
    fun testParseDirectBracketToolCall() {
        val modelOutput = "[TOOL_CALL: set_timer(seconds=120)]"
        val parsed = ToolCallParser.parse(modelOutput)

        assertEquals(1, parsed.size)
        assertEquals("set_timer", parsed[0].toolName)
        assertEquals("120", parsed[0].arguments["seconds"])
    }

    @Test
    fun testNoToolCallsInNormalText() {
        val modelOutput = "Hello! I am PocketAI, running 100% locally on your phone hardware. How can I help you today?"
        val parsed = ToolCallParser.parse(modelOutput)

        assertTrue(parsed.isEmpty())
    }
}
