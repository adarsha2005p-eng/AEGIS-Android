package com.pocketai.app.orchestrator

import java.util.regex.Pattern

/**
 * Parsed tool invocation extracted from small local model text outputs.
 */
data class ParsedToolCall(
    val toolName: String,
    val arguments: Map<String, String>,
    val rawMatchedString: String
)

/**
 * Robust, platform-independent parser designed to extract tool invocations
 * from lightweight local models (SmolLM2, Qwen 2.5, Llama 3.2).
 *
 * Handles multiple output formats:
 * 1. JSON blocks: ```json {"tool": "name", "params": {...}} ```
 * 2. XML tags: <tool_call><name>...</name><params>...</params></tool_call>
 * 3. Direct function calls: tool:name(param1=val1, param2=val2)
 */
object ToolCallParser {

    private val XML_TOOL_PATTERN = Pattern.compile(
        "<tool_call>\\s*<name>([a-zA-Z0-9_-]+)</name>\\s*(?:<params>(.*?)</params>)?\\s*</tool_call>",
        Pattern.DOTALL
    )

    private val JSON_TOOL_PATTERN = Pattern.compile(
        "\\{\\s*\"(?:tool|function|name)\"\\s*:\\s*\"([a-zA-Z0-9_-]+)\"(?:\\s*,\\s*\"(?:parameters|params|args|arguments)\"\\s*:\\s*\\{(.*?)\\})?\\s*\\}",
        Pattern.DOTALL
    )

    private val DIRECT_CALL_PATTERN = Pattern.compile(
        "\\[TOOL_CALL:\\s*([a-zA-Z0-9_-]+)(?:\\s*\\((.*?)\\))?\\s*\\]"
    )

    fun parse(text: String): List<ParsedToolCall> {
        val results = mutableListOf<ParsedToolCall>()

        // 1. Check XML tag format
        val xmlMatcher = XML_TOOL_PATTERN.matcher(text)
        while (xmlMatcher.find()) {
            val toolName = xmlMatcher.group(1) ?: continue
            val paramsBlock = xmlMatcher.group(2) ?: ""
            val params = parseKeyValuePairs(paramsBlock)
            results.add(ParsedToolCall(toolName, params, xmlMatcher.group(0)))
        }
        if (results.isNotEmpty()) return results

        // 2. Check JSON tool call format
        val jsonMatcher = JSON_TOOL_PATTERN.matcher(text)
        while (jsonMatcher.find()) {
            val toolName = jsonMatcher.group(1) ?: continue
            val paramsBlock = jsonMatcher.group(2) ?: ""
            val params = parseJsonProperties(paramsBlock)
            results.add(ParsedToolCall(toolName, params, jsonMatcher.group(0)))
        }
        if (results.isNotEmpty()) return results

        // 3. Check bracket format [TOOL_CALL: tool_name(param=val)]
        val directMatcher = DIRECT_CALL_PATTERN.matcher(text)
        while (directMatcher.find()) {
            val toolName = directMatcher.group(1) ?: continue
            val paramsBlock = directMatcher.group(2) ?: ""
            val params = parseKeyValuePairs(paramsBlock)
            results.add(ParsedToolCall(toolName, params, directMatcher.group(0)))
        }

        return results
    }

    private fun parseKeyValuePairs(block: String): Map<String, String> {
        if (block.isBlank()) return emptyMap()
        val map = mutableMapOf<String, String>()
        // matches key=value or key: value
        val pairPattern = Pattern.compile("([a-zA-Z0-9_]+)\\s*[=:]\\s*[\"']?([^,\"'\\n\\r]+)[\"']?")
        val matcher = pairPattern.matcher(block)
        while (matcher.find()) {
            val key = matcher.group(1)
            val value = matcher.group(2)
            if (key != null && value != null) {
                map[key.trim()] = value.trim()
            }
        }
        return map
    }

    private fun parseJsonProperties(jsonBlock: String): Map<String, String> {
        if (jsonBlock.isBlank()) return emptyMap()
        val map = mutableMapOf<String, String>()
        val propPattern = Pattern.compile("\"([a-zA-Z0-9_]+)\"\\s*:\\s*(?:\"([^\"]*)\"|([0-9.]+)|(true|false))")
        val matcher = propPattern.matcher(jsonBlock)
        while (matcher.find()) {
            val key = matcher.group(1)
            val value = matcher.group(2) ?: matcher.group(3) ?: matcher.group(4)
            if (key != null && value != null) {
                map[key.trim()] = value.trim()
            }
        }
        return map
    }
}
