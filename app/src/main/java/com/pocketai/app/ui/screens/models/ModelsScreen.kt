package com.pocketai.app.ui.screens.models

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pocketai.app.data.repository.LocalGgufModel
import com.pocketai.app.device.DeviceCapabilityManager
import com.pocketai.app.device.DeviceMetrics
import com.pocketai.app.device.ModelCompatibilityStatus
import com.pocketai.app.inference.GgufParser
import com.pocketai.app.inference.InferenceStatus
import com.pocketai.app.inference.LlamaNativeBridge
import com.pocketai.app.ui.components.PocketBadge
import com.pocketai.app.ui.components.PocketPrimaryButton
import com.pocketai.app.ui.components.PocketSecondaryButton
import com.pocketai.app.ui.components.PocketSectionTitle
import com.pocketai.app.ui.components.PocketSurface
import com.pocketai.app.ui.theme.ElectricCyan
import com.pocketai.app.ui.theme.HairlineBorder
import com.pocketai.app.ui.theme.HairlineSubtle
import com.pocketai.app.ui.theme.ObsidianBg
import com.pocketai.app.ui.theme.StatusCritical
import com.pocketai.app.ui.theme.StatusOffline
import com.pocketai.app.ui.theme.StatusWarning
import com.pocketai.app.ui.theme.SurfaceLayer1
import com.pocketai.app.ui.theme.SurfaceLayer2
import com.pocketai.app.ui.theme.TextPrimary
import com.pocketai.app.ui.theme.TextSecondary
import com.pocketai.app.ui.theme.TextTertiary
import java.io.File

@Composable
fun ModelsScreen(
    viewModel: ModelsViewModel,
    modifier: Modifier = Modifier
) {
    val models by viewModel.models.collectAsState()
    val metrics by viewModel.metrics.collectAsState()
    val selectedModelId by viewModel.selectedModelId.collectAsState()
    val inferenceStatus by viewModel.inferenceStatus.collectAsState()
    val importState by viewModel.importState.collectAsState()

    val context = LocalContext.current

    var inspectingModel by remember { mutableStateOf<LocalGgufModel?>(null) }
    var pendingDeleteModel by remember { mutableStateOf<LocalGgufModel?>(null) }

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
                    text = "Intelligence Engine",
                    style = MaterialTheme.typography.headlineMedium.copy(
                        color = TextPrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                )
                Text(
                    text = "AEGIS Core on-device GGUF weights and native memory allocation.",
                    style = MaterialTheme.typography.bodyMedium.copy(color = TextSecondary)
                )
            }
        }

        // Combined Hardware & Engine Status Surface
        item {
            SystemOverviewCard(metrics = metrics, status = inferenceStatus)
        }

        // Built-in core installation / recovery banner (only shown if missing or active)
        val coreInstalled = models.firstOrNull()?.isInstalled == true
        if (!coreInstalled || importState !is ImportState.Idle) {
            item {
                BuiltInCoreStatusRow(
                    importState = importState,
                    coreInstalled = coreInstalled,
                    onRepair = { viewModel.reinstallCore() },
                    onDismissStatus = { viewModel.resetImportState() }
                )
            }
        }

        item {
            PocketSectionTitle(
                title = "AEGIS Core",
                subtitle = "Built-in on-device intelligence engine"
            )
        }

        items(models, key = { it.id }) { model ->
            val isLoaded = inferenceStatus is InferenceStatus.Ready &&
                (inferenceStatus as InferenceStatus.Ready).modelName.equals(model.fileName, ignoreCase = true)
            val isLoading = inferenceStatus is InferenceStatus.Loading && selectedModelId == model.id

            ModelLibraryItem(
                model = model,
                compatibility = DeviceCapabilityManager.assessModelCompatibility(
                    modelRamMb = model.ramRequirementMb,
                    availableRamMb = metrics.availableRamMb,
                    totalRamMb = metrics.totalRamMb,
                    isArm64Device = metrics.isArm64Device
                ),
                isLoaded = isLoaded,
                isLoading = isLoading,
                onLoad = { viewModel.selectModel(model) },
                onUnload = { viewModel.unloadModel() },
                onInspect = { inspectingModel = model },
                onRemove = { pendingDeleteModel = model }
            )
        }
    }

    inspectingModel?.let { model ->
        GgufMetadataDialog(
            model = model,
            onDismiss = { inspectingModel = null }
        )
    }

    pendingDeleteModel?.let { model ->
        AlertDialog(
            onDismissRequest = { pendingDeleteModel = null },
            containerColor = SurfaceLayer1,
            title = {
                Text(
                    text = "Remove Model?",
                    color = TextPrimary,
                    fontWeight = FontWeight.SemiBold
                )
            },
            text = {
                Text(
                    text = "Delete ${model.name} (${model.fileName}) from local app storage?",
                    color = TextSecondary
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.removeModel(model)
                    pendingDeleteModel = null
                }) {
                    Text("Remove", color = StatusCritical, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteModel = null }) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun SystemOverviewCard(
    metrics: DeviceMetrics,
    status: InferenceStatus
) {
    val (engineTitle, engineDetail, badgeLabel, badgeColor) = when (status) {
        is InferenceStatus.Ready -> listOf(
            status.modelName,
            "ctx ${status.contextLength} · mmap ${if (status.mmapEnabled) "on" else "off"} · ~${status.memoryFootprintMb} MB",
            "READY",
            StatusOffline
        )
        is InferenceStatus.Inferring -> listOf(
            "Inference Active",
            "Generating tokens locally on CPU",
            "ACTIVE",
            ElectricCyan
        )
        is InferenceStatus.Loading -> listOf(
            "Loading GGUF Weights...",
            status.detail.ifBlank { "Mapping tensors into memory..." },
            "LOADING",
            StatusWarning
        )
        is InferenceStatus.Error -> listOf(
            "Engine Error",
            status.message,
            "ERROR",
            StatusCritical
        )
        is InferenceStatus.Unloaded, is InferenceStatus.NoModelLoaded -> listOf(
            "No Model Loaded",
            "Select an imported GGUF model below to load it into RAM.",
            "IDLE",
            TextTertiary
        )
    }

    PocketSurface(backgroundColor = SurfaceLayer1, borderColor = HairlineSubtle) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = engineTitle as String,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleMedium.copy(
                            color = TextPrimary,
                            fontWeight = FontWeight.SemiBold
                        )
                    )
                    Text(
                        text = engineDetail as String,
                        style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary)
                    )
                }
                PocketBadge(
                    label = badgeLabel as String,
                    color = badgeColor as androidx.compose.ui.graphics.Color
                )
            }

            HorizontalDivider(thickness = 0.5.dp, color = HairlineSubtle)

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Hardware Memory Budget",
                        style = MaterialTheme.typography.labelMedium.copy(color = TextSecondary)
                    )
                    Text(
                        text = "${metrics.availableRamMb} MB free / ${metrics.totalRamMb} MB",
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = if (metrics.isLowMemory) StatusCritical else TextPrimary,
                            fontFamily = FontFamily.Monospace
                        )
                    )
                }

                val usedFraction = if (metrics.totalRamMb > 0) {
                    ((metrics.totalRamMb - metrics.availableRamMb).toFloat() / metrics.totalRamMb.toFloat()).coerceIn(0f, 1f)
                } else 0f

                LinearProgressIndicator(
                    progress = { usedFraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(50)),
                    color = if (metrics.ramUsagePercent > 85) StatusWarning else ElectricCyan,
                    trackColor = SurfaceLayer2
                )

                Text(
                    text = if (metrics.isArm64Device) {
                        "${metrics.cpuCores} cores · ${metrics.arm64Profile.label} (${metrics.cpuFeatures.toSummaryString()}) · ${metrics.availableStorageMb} MB storage free"
                    } else {
                        "Unsupported CPU ABI: native llama.cpp requires 64-bit arm64-v8a"
                    },
                    style = MaterialTheme.typography.labelSmall.copy(
                        color = if (metrics.isArm64Device) TextTertiary else StatusCritical
                    )
                )
            }
        }
    }
}

@Composable
private fun BuiltInCoreStatusRow(
    importState: ImportState,
    coreInstalled: Boolean,
    onRepair: () -> Unit,
    onDismissStatus: () -> Unit
) {
    PocketSurface(backgroundColor = SurfaceLayer1, borderColor = HairlineSubtle) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Info,
                        contentDescription = null,
                        tint = ElectricCyan,
                        modifier = Modifier.size(20.dp)
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = if (coreInstalled) "AEGIS Core" else "AEGIS Core Unavailable",
                            style = MaterialTheme.typography.titleSmall.copy(
                                color = TextPrimary,
                                fontWeight = FontWeight.SemiBold
                            )
                        )
                        Text(
                            text = if (coreInstalled) "Built-in local engine" else "Reinstall from built-in application assets",
                            style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary)
                        )
                    }
                }

                if (!coreInstalled) {
                    PocketPrimaryButton(
                        text = if (importState is ImportState.Importing) "Installing..." else "Install AEGIS Core",
                        onClick = onRepair,
                        enabled = importState !is ImportState.Importing
                    )
                }
            }

            when (importState) {
                is ImportState.Importing -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 1.8.dp,
                            color = ElectricCyan
                        )
                        Text(
                            text = "Installing built-in AEGIS Core (${(importState.progress * 100).toInt()}%)...",
                            style = MaterialTheme.typography.bodySmall.copy(color = ElectricCyan)
                        )
                    }
                }
                is ImportState.Success -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${importState.modelName} installed.",
                            style = MaterialTheme.typography.bodySmall.copy(color = StatusOffline),
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = onDismissStatus) {
                            Text("OK", color = ElectricCyan)
                        }
                    }
                }
                is ImportState.Error -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = importState.message,
                            style = MaterialTheme.typography.bodySmall.copy(color = StatusCritical),
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = onDismissStatus) {
                            Text("Dismiss", color = ElectricCyan)
                        }
                    }
                }
                ImportState.Idle -> {}
            }
        }
    }
}

@Composable
private fun ModelLibraryItem(
    model: LocalGgufModel,
    compatibility: ModelCompatibilityStatus,
    isLoaded: Boolean,
    isLoading: Boolean,
    onLoad: () -> Unit,
    onUnload: () -> Unit,
    onInspect: () -> Unit,
    onRemove: () -> Unit
) {
    PocketSurface(
        backgroundColor = SurfaceLayer1,
        borderColor = if (isLoaded) StatusOffline.copy(alpha = 0.45f) else HairlineSubtle
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = model.name,
                        style = MaterialTheme.typography.titleMedium.copy(
                            color = TextPrimary,
                            fontWeight = FontWeight.SemiBold
                        )
                    )
                    Text(
                        text = "${model.originalModelName} · ${model.quantization}",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = TextSecondary,
                            fontFamily = FontFamily.Monospace
                        )
                    )
                }

                when {
                    isLoaded -> PocketBadge(label = "LOADED", color = StatusOffline)
                    isLoading -> PocketBadge(label = "LOADING", color = StatusWarning)
                    model.isInstalled -> PocketBadge(label = "INSTALLED", color = ElectricCyan)
                    else -> PocketBadge(label = "NOT INSTALLED", color = TextTertiary)
                }
            }

            Text(
                text = "${model.fileSizeMb} MB · ${model.quantization} · ${model.parameterSize} · ~${model.ramRequirementMb} MB RAM",
                style = MaterialTheme.typography.labelSmall.copy(
                    color = TextSecondary,
                    fontFamily = FontFamily.Monospace
                )
            )

            val compatNote = when (compatibility) {
                ModelCompatibilityStatus.RECOMMENDED -> "Recommended for your device's available RAM" to StatusOffline
                ModelCompatibilityStatus.TIGHT_RAM -> "Tight free RAM — close background apps before loading" to StatusWarning
                ModelCompatibilityStatus.INSUFFICIENT_RAM -> "Insufficient free RAM (${model.ramRequirementMb} MB est. needed)" to StatusCritical
                ModelCompatibilityStatus.UNSUPPORTED_ABI -> "Requires 64-bit arm64-v8a device" to StatusCritical
                ModelCompatibilityStatus.COMPATIBLE -> null
            }
            if (compatNote != null) {
                Text(
                    text = compatNote.first,
                    style = MaterialTheme.typography.labelSmall.copy(color = compatNote.second)
                )
            }

            Text(
                text = model.description,
                style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary)
            )

            if (model.isInstalled) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isLoaded) {
                        PocketSecondaryButton(
                            text = "Unload Model",
                            onClick = onUnload,
                            textColor = StatusWarning,
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        PocketPrimaryButton(
                            text = if (isLoading) "Loading..." else "Load Model",
                            onClick = onLoad,
                            enabled = !isLoading,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(SurfaceLayer2)
                            .border(0.75.dp, HairlineBorder, RoundedCornerShape(10.dp))
                            .clickable(onClick = onInspect)
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Info,
                            contentDescription = "Inspect GGUF",
                            tint = TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(SurfaceLayer2)
                            .border(0.75.dp, HairlineBorder, RoundedCornerShape(10.dp))
                            .clickable(onClick = onRemove)
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.DeleteOutline,
                            contentDescription = "Remove model",
                            tint = StatusCritical,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            } else {
                Text(
                    text = "GGUF file not installed. Tap 'Select .gguf Model' above and select ${model.fileName}.",
                    style = MaterialTheme.typography.bodySmall.copy(color = StatusWarning)
                )
            }
        }
    }
}

@Composable
private fun GgufMetadataDialog(
    model: LocalGgufModel,
    onDismiss: () -> Unit
) {
    val metadata = remember(model.localPath) {
        model.localPath?.let { GgufParser.parseHeader(File(it)).getOrNull() }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceLayer1,
        icon = {
            Icon(
                imageVector = Icons.Default.CheckCircle,
                contentDescription = null,
                tint = ElectricCyan
            )
        },
        title = {
            Text(
                text = model.name,
                style = MaterialTheme.typography.titleMedium.copy(
                    color = TextPrimary,
                    fontWeight = FontWeight.SemiBold
                )
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("File: ${model.fileName}", color = TextSecondary, fontSize = 13.sp)
                Text("Size: ${model.fileSizeMb} MB", color = TextSecondary, fontSize = 13.sp)
                if (metadata != null) {
                    Text("GGUF Version: v${metadata.version}", color = ElectricCyan, fontSize = 13.sp)
                    Text("Architecture: ${metadata.architecture}", color = TextPrimary, fontSize = 13.sp)
                    Text("Tensors: ${metadata.tensorCount}", color = TextSecondary, fontSize = 13.sp)
                    Text("Context Length: ${metadata.contextLength}", color = TextSecondary, fontSize = 13.sp)
                } else {
                    Text("Header metadata unavailable.", color = TextTertiary, fontSize = 13.sp)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = ElectricCyan)
            }
        }
    )
}
