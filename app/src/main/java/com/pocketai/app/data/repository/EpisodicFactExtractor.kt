package com.pocketai.app.data.repository

import java.util.regex.Pattern

data class ExtractedFactCandidate(
    val key: String,
    val content: String,
    val category: String,
    val confidence: Float
)

/**
 * Deterministic on-device rule engine that extracts facts and user preferences
 * from conversational turns without cloud APIs or token overhead.
 */
object EpisodicFactExtractor {

    private val EXTRACTION_RULES = listOf(
        // Name / Identity: captures full names or single names, stopping before conjunctions or punctuation
        Rule(
            pattern = Pattern.compile(
                "(?:my name is|call me|i am called)\\s+([A-Za-z0-9_'. -]+?)(?=\\s+(?:and|but|so|because|who|which|where|when|that|with|for|i|please|thanks)\\b|[.,;!?\\n]|$)",
                Pattern.CASE_INSENSITIVE
            ),
            key = "user_name",
            category = "identity",
            format = { "User's name is $it" }
        ),
        // Occupation / Role
        Rule(
            pattern = Pattern.compile("(?:i work as an?|my profession is|my job is)\\s+([A-Za-z0-9_ -]+?)(?:[.,!\\n]|$)", Pattern.CASE_INSENSITIVE),
            key = "user_occupation",
            category = "identity",
            format = { "User works as a $it" }
        ),
        // Location / Residence
        Rule(
            pattern = Pattern.compile("(?:i live in|i am from|i reside in)\\s+([A-Za-z0-9_ -]+?)(?:[.,!\\n]|$)", Pattern.CASE_INSENSITIVE),
            key = "user_location",
            category = "identity",
            format = { "User lives in $it" }
        ),
        // Preferences
        Rule(
            pattern = Pattern.compile("i prefer\\s+([^.,!\\n]+)", Pattern.CASE_INSENSITIVE),
            key = "user_preference",
            category = "preference",
            format = { "User prefers $it" }
        ),
        Rule(
            pattern = Pattern.compile("i like\\s+([^.,!\\n]+)", Pattern.CASE_INSENSITIVE),
            key = "user_interest",
            category = "preference",
            format = { "User likes $it" }
        ),
        // Explicit remember instruction
        Rule(
            pattern = Pattern.compile("(?:remember that|note that)\\s+([^.\\n]+)", Pattern.CASE_INSENSITIVE),
            key = "explicit_note",
            category = "user_note",
            format = { it.trim() }
        ),
        // Hardware / Device
        Rule(
            pattern = Pattern.compile("(?:my phone has|my device has)\\s+([^.\\n]+)", Pattern.CASE_INSENSITIVE),
            key = "device_info",
            category = "device",
            format = { "User's phone has $it" }
        )
    )

    private class Rule(
        val pattern: Pattern,
        val key: String,
        val category: String,
        val format: (String) -> String
    )

    private data class MatchedCandidate(
        val candidate: ExtractedFactCandidate,
        val matchStart: Int,
        val matchEnd: Int
    )

    fun extract(userMessage: String): List<ExtractedFactCandidate> {
        val matched = mutableListOf<MatchedCandidate>()

        for (rule in EXTRACTION_RULES) {
            val matcher = rule.pattern.matcher(userMessage)
            while (matcher.find()) {
                val captured = matcher.group(1)?.trim()
                if (!captured.isNullOrBlank() && captured.length <= 120) {
                    matched.add(
                        MatchedCandidate(
                            candidate = ExtractedFactCandidate(
                                key = rule.key,
                                content = rule.format(captured),
                                category = rule.category,
                                confidence = 0.95f
                            ),
                            matchStart = matcher.start(),
                            matchEnd = matcher.end()
                        )
                    )
                }
            }
        }

        // When an explicit note instruction (e.g. "remember that...") encapsulates another fact
        // (e.g. "my phone has 4GB of RAM"), prioritize the explicit note and deduplicate nested matches.
        val explicitSpans = matched.filter { it.candidate.key == "explicit_note" }
        val deduplicated = if (explicitSpans.isEmpty()) {
            matched
        } else {
            matched.filter { m ->
                if (m.candidate.key == "explicit_note") {
                    true
                } else {
                    explicitSpans.none { exp ->
                        exp.matchStart <= m.matchStart && exp.matchEnd >= m.matchEnd
                    }
                }
            }
        }

        return deduplicated.map { it.candidate }
    }
}
