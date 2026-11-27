package com.pocketai.app.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

private val DarkColorScheme = darkColorScheme(
    primary = ElectricCyan,
    onPrimary = ObsidianBg,
    primaryContainer = SurfaceLayer2,
    onPrimaryContainer = ElectricCyan,
    secondary = MutedViolet,
    onSecondary = TextPrimary,
    secondaryContainer = SurfaceLayer2,
    onSecondaryContainer = MutedVioletSoft,
    tertiary = ElectricCyan,
    background = ObsidianBg,
    onBackground = TextPrimary,
    surface = SurfaceLayer1,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceLayer2,
    onSurfaceVariant = TextSecondary,
    outline = HairlineBorder
)

@Composable
fun PocketAITheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = DarkColorScheme

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                window.statusBarColor = ObsidianBg.toArgb()
                window.navigationBarColor = ObsidianBg.toArgb()
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = false
                controller.isAppearanceLightNavigationBars = false
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
