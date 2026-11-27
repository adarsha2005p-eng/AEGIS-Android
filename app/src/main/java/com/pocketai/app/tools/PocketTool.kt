package com.pocketai.app.tools

import android.content.Context

data class ToolParameter(
    val name: String,
    val type: String, // "string", "number", "boolean"
    val description: String,
    val required: Boolean = true,
    val defaultVal: String? = null
)

sealed interface ToolResult {
    data class Success(val output: String, val structuredData: Map<String, Any>? = null) : ToolResult
    data class Error(val error: String) : ToolResult
    data class NeedsPermission(val permissions: List<String>) : ToolResult
    data class NeedsConfirmation(
        val toolName: String,
        val explanation: String,
        val params: Map<String, String>
    ) : ToolResult
}

interface PocketTool {
    val name: String
    val displayName: String
    val description: String
    val parameters: List<ToolParameter>
        get() = emptyList()
    val requiredPermissions: List<String>
    val isSensitiveAction: Boolean

    suspend fun execute(context: Context, params: Map<String, String>): ToolResult
}
