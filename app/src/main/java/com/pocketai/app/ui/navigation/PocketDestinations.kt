package com.pocketai.app.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Tune
import androidx.compose.ui.graphics.vector.ImageVector

enum class PocketDestinations(
    val route: String,
    val title: String,
    val icon: ImageVector
) {
    CHAT("chat", "Chat", Icons.Default.AutoAwesome),
    MODELS("models", "Models", Icons.Default.Memory),
    MEMORY("memory", "Memory", Icons.Default.Psychology),
    SETTINGS("settings", "Settings", Icons.Default.Tune)
}
