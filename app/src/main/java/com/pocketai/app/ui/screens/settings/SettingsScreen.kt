package com.pocketai.app.ui.screens.settings

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pocketai.app.inference.LlamaNativeBridge
import com.pocketai.app.inference.ResponseLengthProfile
import com.pocketai.app.ui.components.PocketBadge
import com.pocketai.app.ui.components.PocketSectionTitle
import com.pocketai.app.ui.components.PocketSegmentedControl
import com.pocketai.app.ui.components.PocketSurface
import com.pocketai.app.ui.theme.ElectricCyan
import com.pocketai.app.ui.theme.HairlineBorder
import com.pocketai.app.ui.theme.HairlineSubtle
import com.pocketai.app.ui.theme.ObsidianBg
import com.pocketai.app.ui.theme.StatusOffline
import com.pocketai.app.ui.theme.SurfaceLayer1
import com.pocketai.app.ui.theme.SurfaceLayer2
import com.pocketai.app.ui.theme.TextPrimary
import com.pocketai.app.ui.theme.TextSecondary
import com.pocketai.app.ui.theme.TextTertiary

@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    modifier: Modifier = Modifier
) {
    val prefs by viewModel.userPreferences.collectAsState()
    val metrics by viewModel.metrics.collectAsState()

    val profiles = ResponseLengthProfile.entries
    val selectedProfileIdx = profiles.indexOf(prefs.responseLengthProfile).coerceAtLeast(0)
    val contextOptions = listOf(1024, 2048, 4096)
    val selectedCtxIdx = contextOptions.indexOf(prefs.contextLength).coerceAtLeast(1)

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBg),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "System & Settings",
                    style = MaterialTheme.typography.headlineMedium.copy(
                        color = TextPrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                )
                Text(
                    text = "Configure inference behavior, hardware limits, and offline privacy.",
                    style = MaterialTheme.typography.bodyMedium.copy(color = TextSecondary)
                )
            }
        }

        // Response Length
        item {
            PocketSectionTitle(
                title = "Response Length",
                subtitle = "Token generation ceiling with natural EOS stopping"
            )
        }

        item {
            PocketSurface(backgroundColor = SurfaceLayer1, borderColor = HairlineSubtle) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Output Profile",
                            style = MaterialTheme.typography.titleSmall.copy(
                                color = TextPrimary,
                                fontWeight = FontWeight.Medium
                            )
                        )
                        PocketBadge(
                            label = "${prefs.responseLengthProfile.label.uppercase()} (${prefs.responseLengthProfile.maxTokens})",
                            color = ElectricCyan
                        )
                    }

                    Text(
                        text = prefs.responseLengthProfile.description,
                        style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary)
                    )

                    Text(
                        text = "Active profile is controlled from the Chat screen.",
                        style = MaterialTheme.typography.labelSmall.copy(color = TextTertiary)
                    )
                }
            }
        }

        // Inference & Hardware
        item {
            PocketSectionTitle(
                title = "Inference & Hardware",
                subtitle = "CPU threads, context window, and RAM conservation"
            )
        }

        item {
            PocketSurface(backgroundColor = SurfaceLayer1, borderColor = HairlineSubtle) {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "CPU Worker Threads",
                                style = MaterialTheme.typography.titleSmall.copy(color = TextPrimary)
                            )
                            Text(
                                text = "${prefs.inferenceThreads} / ${metrics.cpuCores} Cores",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                    color = ElectricCyan
                                )
                            )
                        }

                        Slider(
                            value = prefs.inferenceThreads.toFloat(),
                            onValueChange = { viewModel.setInferenceThreads(it.toInt()) },
                            valueRange = 1f..metrics.cpuCores.toFloat().coerceAtLeast(1f),
                            steps = (metrics.cpuCores - 2).coerceAtLeast(0),
                            colors = SliderDefaults.colors(
                                thumbColor = ElectricCyan,
                                activeTrackColor = ElectricCyan,
                                inactiveTrackColor = SurfaceLayer2
                            )
                        )
                        Text(
                            text = "Recommended: 3–4 threads on mid-range Snapdragon SoCs for optimal speed/thermals.",
                            style = MaterialTheme.typography.labelSmall.copy(color = TextTertiary)
                        )
                    }

                    HorizontalDivider(thickness = 0.5.dp, color = HairlineSubtle)

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Context Window",
                                style = MaterialTheme.typography.titleSmall.copy(color = TextPrimary)
                            )
                            Text(
                                text = "${prefs.contextLength} Tokens",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                    color = TextSecondary
                                )
                            )
                        }

                        PocketSegmentedControl(
                            options = contextOptions.map { "$it" },
                            selectedIndex = selectedCtxIdx,
                            onSelect = { idx -> viewModel.setContextLength(contextOptions[idx]) }
                        )
                    }

                    HorizontalDivider(thickness = 0.5.dp, color = HairlineSubtle)

                    SettingToggleRow(
                        title = "Low-RAM Mode Guard",
                        subtitle = "Caps context at 2048 tokens and trims history to prevent Android LMK kills.",
                        isChecked = prefs.lowRamMode,
                        onCheckedChange = { viewModel.setLowRamMode(it) }
                    )

                    HorizontalDivider(thickness = 0.5.dp, color = HairlineSubtle)

                    SettingToggleRow(
                        title = "Battery & Thermal Guard",
                        subtitle = "Reduces sustained CPU load on battery.",
                        isChecked = prefs.batterySaverMode,
                        onCheckedChange = { viewModel.setBatterySaver(it) }
                    )
                }
            }
        }

        // Privacy & Security
        item {
            PocketSectionTitle(title = "Privacy & Security")
        }

        item {
            PocketSurface(backgroundColor = SurfaceLayer1, borderColor = HairlineSubtle) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Offline-First Architecture",
                            style = MaterialTheme.typography.titleSmall.copy(
                                color = TextPrimary,
                                fontWeight = FontWeight.Medium
                            )
                        )
                        PocketBadge(label = "ZERO CLOUD", color = StatusOffline)
                    }

                    HorizontalDivider(thickness = 0.5.dp, color = HairlineSubtle)

                    SettingToggleRow(
                        title = "Confirm Sensitive Device Actions",
                        subtitle = "Require confirmation before executing tools that modify device state.",
                        isChecked = prefs.confirmSensitiveTools,
                        onCheckedChange = { viewModel.setConfirmSensitiveTools(it) }
                    )
                }
            }
        }

        // Device & Engine Info
        item {
            PocketSectionTitle(title = "Device & Engine")
        }

        item {
            PocketSurface(backgroundColor = SurfaceLayer1, borderColor = HairlineSubtle) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    InfoRow("Application", "AEGIS")
                    HorizontalDivider(thickness = 0.5.dp, color = HairlineSubtle)
                    InfoRow("Device", "${Build.MANUFACTURER} ${Build.MODEL} (Android ${metrics.androidVersion})")
                    HorizontalDivider(thickness = 0.5.dp, color = HairlineSubtle)
                    InfoRow("CPU Profile", "${metrics.arm64Profile.label} · ${metrics.cpuFeatures.toSummaryString()}")
                    HorizontalDivider(thickness = 0.5.dp, color = HairlineSubtle)
                    InfoRow("Memory", "${metrics.availableRamMb} MB free / ${metrics.totalRamMb} MB total")
                    HorizontalDivider(thickness = 0.5.dp, color = HairlineSubtle)
                    InfoRow("Runtime", if (LlamaNativeBridge.isNativeLoaded) "llama.cpp b3800" else "Not loaded")
                    HorizontalDivider(thickness = 0.5.dp, color = HairlineSubtle)
                    InfoRow("Model ID", prefs.selectedModelId)
                }
            }
        }
    }
}

@Composable
private fun SettingToggleRow(
    title: String,
    subtitle: String,
    isChecked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(color = TextPrimary)
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary)
            )
        }
        Switch(
            checked = isChecked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = ObsidianBg,
                checkedTrackColor = ElectricCyan,
                uncheckedThumbColor = TextSecondary,
                uncheckedTrackColor = HairlineBorder
            )
        )
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.copy(
                color = TextPrimary,
                fontFamily = FontFamily.Monospace
            )
        )
    }
}
