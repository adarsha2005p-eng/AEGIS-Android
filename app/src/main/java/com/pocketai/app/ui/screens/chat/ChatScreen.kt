package com.pocketai.app.ui.screens.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pocketai.app.data.database.entities.ChatMessageEntity
import com.pocketai.app.data.database.entities.MessageRole
import com.pocketai.app.inference.InferenceStatus
import com.pocketai.app.inference.ResponseLengthProfile
import com.pocketai.app.orchestrator.AgentState
import com.pocketai.app.ui.components.MarkdownText
import com.pocketai.app.ui.components.PocketActionChip
import com.pocketai.app.ui.components.PocketBadge
import com.pocketai.app.ui.components.PocketLogoMark
import com.pocketai.app.ui.components.PocketSegmentedControl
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ChatScreen(
    viewModel: ChatViewModel,
    modifier: Modifier = Modifier
) {
    val messages by viewModel.messages.collectAsState()
    val agentState by viewModel.agentState.collectAsState()
    val models by viewModel.models.collectAsState()
    val selectedProfile by viewModel.responseLengthProfile.collectAsState()
    val inferenceStatusState = viewModel.inferenceStatus?.collectAsState()
    val inferenceStatus = inferenceStatusState?.value ?: InferenceStatus.Unloaded

    var inputText by remember { mutableStateOf("") }
    var showClearDialog by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    val isBusy = agentState is AgentState.Thinking ||
        agentState is AgentState.Generating ||
        agentState is AgentState.ExecutingTool

    LaunchedEffect(messages.size, agentState) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.size - 1)
        }
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            containerColor = SurfaceLayer1,
            title = {
                Text(
                    text = "Clear conversation?",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary
                )
            },
            text = {
                Text(
                    text = "This removes all messages from your local Room conversation history.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.clearChat()
                    showClearDialog = false
                }) {
                    Text("Clear", color = StatusCritical, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
    }

    val confirmationState = agentState as? AgentState.RequiresConfirmation
    if (confirmationState != null) {
        AlertDialog(
            onDismissRequest = { viewModel.dismissToolConfirmation() },
            containerColor = SurfaceLayer1,
            icon = {
                Icon(
                    imageVector = Icons.Default.Warning,
                    contentDescription = null,
                    tint = StatusWarning,
                    modifier = Modifier.size(28.dp)
                )
            },
            title = {
                Text(
                    text = "Confirm device action",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary
                )
            },
            text = {
                Text(
                    text = confirmationState.explanation,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.confirmSensitiveTool(confirmationState.tool, confirmationState.params)
                }) {
                    Text("Allow", color = ElectricCyan, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissToolConfirmation() }) {
                    Text("Cancel", color = TextTertiary)
                }
            }
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBg)
            .imePadding()
    ) {
        AegisCoreStaticHeader(
            isCoreInstalled = models.firstOrNull()?.isInstalled ?: true,
            inferenceStatus = inferenceStatus,
            isBusy = isBusy
        )

        OutputProfileSelectorBar(
            selectedProfile = selectedProfile,
            onSelectProfile = { viewModel.setResponseLengthProfile(it) }
        )

        QuickActionsBar(
            hasMessages = messages.isNotEmpty(),
            isBusy = isBusy,
            onActionClick = { if (!isBusy) viewModel.sendMessage(it) },
            onClearClick = { showClearDialog = true }
        )

        Box(modifier = Modifier.weight(1f)) {
            if (messages.isEmpty() && !isBusy) {
                WelcomeEmptyState(
                    onPromptClick = { prompt -> viewModel.sendMessage(prompt) }
                )
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    items(messages, key = { it.id }) { msg ->
                        ChatMessageItem(
                            message = msg,
                            isLastAssistant = msg.id == messages.lastOrNull { it.role == MessageRole.ASSISTANT }?.id,
                            canRegenerate = !isBusy,
                            onRegenerate = { viewModel.regenerateLastResponse() }
                        )
                    }

                    if (isBusy) {
                        item(key = "streaming_indicator") {
                            StreamingStatusRow(agentState = agentState)
                        }
                    }
                }
            }
        }

        val errState = agentState as? AgentState.Error
        AnimatedVisibility(visible = errState != null, enter = fadeIn(), exit = fadeOut()) {
            if (errState != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(StatusCritical.copy(alpha = 0.12f))
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = errState.message,
                        style = MaterialTheme.typography.bodySmall.copy(color = StatusCritical)
                    )
                }
            }
        }

        ChatInputDock(
            value = inputText,
            onValueChange = { inputText = it },
            isBusy = isBusy,
            onSend = {
                val trimmed = inputText.trim()
                if (trimmed.isNotEmpty() && !isBusy) {
                    viewModel.sendMessage(trimmed)
                    inputText = ""
                }
            },
            onStop = { viewModel.stopGeneration() }
        )
    }
}

@Composable
private fun AegisCoreStaticHeader(
    isCoreInstalled: Boolean,
    inferenceStatus: InferenceStatus,
    isBusy: Boolean
) {
    val (statusLabel, statusColor) = when {
        !isCoreInstalled -> "Model unavailable" to StatusCritical
        isBusy || inferenceStatus is InferenceStatus.Inferring -> "Generating" to ElectricCyan
        inferenceStatus is InferenceStatus.Loading -> "Loading" to StatusWarning
        inferenceStatus is InferenceStatus.Ready -> "Ready" to StatusOffline
        inferenceStatus is InferenceStatus.Error -> "Model unavailable" to StatusCritical
        else -> "Model unavailable" to TextTertiary
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                text = "AEGIS Core",
                style = MaterialTheme.typography.titleSmall.copy(
                    color = TextPrimary,
                    fontWeight = FontWeight.SemiBold
                )
            )
            Text(
                text = "Your personal intelligence engine",
                style = MaterialTheme.typography.labelSmall.copy(
                    color = TextSecondary,
                    fontSize = 11.sp
                )
            )
        }

        PocketBadge(label = statusLabel, color = statusColor)
    }
}

@Composable
private fun OutputProfileSelectorBar(
    selectedProfile: ResponseLengthProfile,
    onSelectProfile: (ResponseLengthProfile) -> Unit
) {
    val profiles = ResponseLengthProfile.entries
    val selectedIdx = profiles.indexOf(selectedProfile).coerceAtLeast(0)

    PocketSegmentedControl(
        options = profiles.map { it.label.uppercase() },
        selectedIndex = selectedIdx,
        onSelect = { idx -> onSelectProfile(profiles[idx]) },
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp)
    )
}

@Composable
private fun QuickActionsBar(
    hasMessages: Boolean,
    isBusy: Boolean,
    onActionClick: (String) -> Unit,
    onClearClick: () -> Unit
) {
    val quickActions = remember {
        listOf(
            "Battery" to "Check battery status",
            "Storage" to "Check storage space",
            "Network" to "Check network status",
            "Haptic" to "Trigger haptic pulse"
        )
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            LazyRow(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(quickActions) { (label, prompt) ->
                    PocketActionChip(
                        label = label,
                        onClick = { if (!isBusy) onActionClick(prompt) },
                        accentColor = ElectricCyan
                    )
                }
            }

            if (hasMessages) {
                IconButton(
                    onClick = onClearClick,
                    enabled = !isBusy,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteOutline,
                        contentDescription = "Clear chat",
                        tint = if (isBusy) TextTertiary else TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
        HorizontalDivider(thickness = 0.5.dp, color = HairlineSubtle)
    }
}

@Composable
private fun WelcomeEmptyState(onPromptClick: (String) -> Unit) {
    val suggestions = remember {
        listOf(
            "Explain artificial intelligence in simple words.",
            "Give five real-world applications of AI.",
            "Explain binary search with an example.",
            "Check battery status"
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        PocketLogoMark(size = 44.dp)

        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = "What can I help with?",
            style = MaterialTheme.typography.headlineMedium.copy(
                color = TextPrimary,
                fontWeight = FontWeight.SemiBold
            ),
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "100% private on-device inference via llama.cpp",
            style = MaterialTheme.typography.bodyMedium.copy(color = TextSecondary),
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(28.dp))

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            suggestions.forEach { prompt ->
                PocketSurface(
                    modifier = Modifier.clickable { onPromptClick(prompt) },
                    backgroundColor = SurfaceLayer1,
                    borderColor = HairlineSubtle,
                    shape = RoundedCornerShape(12.dp),
                    padding = 14.dp
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = prompt,
                            style = MaterialTheme.typography.bodyMedium.copy(color = TextPrimary),
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 8.dp)
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = null,
                            tint = TextTertiary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatMessageItem(
    message: ChatMessageEntity,
    isLastAssistant: Boolean,
    canRegenerate: Boolean,
    onRegenerate: () -> Unit
) {
    val timeText = remember(message.timestamp) {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(message.timestamp))
    }

    when (message.role) {
        MessageRole.USER -> {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                Box(
                    modifier = Modifier
                        .widthIn(max = 300.dp)
                        .clip(RoundedCornerShape(18.dp, 18.dp, 4.dp, 18.dp))
                        .background(SurfaceLayer2)
                        .padding(horizontal = 15.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = message.content,
                        style = MaterialTheme.typography.bodyLarge.copy(
                            color = TextPrimary,
                            fontSize = 15.sp,
                            lineHeight = 22.sp
                        )
                    )
                }
            }
        }

        MessageRole.TOOL -> {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Build,
                    contentDescription = null,
                    tint = TextTertiary,
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = message.toolName ?: message.content,
                    style = MaterialTheme.typography.labelSmall.copy(
                        color = TextTertiary,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.5.sp
                    )
                )
            }
        }

        MessageRole.ASSISTANT, MessageRole.SYSTEM -> {
            val clipboard = LocalClipboardManager.current
            var copied by remember(message.id) { mutableStateOf(false) }

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PocketLogoMark(size = 16.dp)
                        Text(
                            text = "AEGIS",
                            style = MaterialTheme.typography.labelMedium.copy(
                                color = TextPrimary,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                                letterSpacing = 0.6.sp
                            )
                        )
                        if (!message.modelTag.isNullOrBlank()) {
                            Text(
                                text = message.modelTag,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    color = TextTertiary,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.5.sp
                                )
                            )
                        }
                    }

                    Text(
                        text = timeText,
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = TextTertiary,
                            fontSize = 10.5.sp
                        )
                    )
                }

                if (message.content.isNotBlank()) {
                    MarkdownText(markdown = message.content)
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable {
                                clipboard.setText(AnnotatedString(message.content))
                                copied = true
                            }
                            .padding(vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = if (copied) Icons.Default.Check else Icons.Default.ContentCopy,
                            contentDescription = "Copy response",
                            tint = if (copied) StatusOffline else TextTertiary,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = if (copied) "Copied" else "Copy",
                            style = MaterialTheme.typography.labelSmall.copy(
                                color = if (copied) StatusOffline else TextTertiary
                            )
                        )
                    }

                    if (isLastAssistant && canRegenerate) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable(onClick = onRegenerate)
                                .padding(vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "Regenerate",
                                tint = TextTertiary,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "Regenerate",
                                style = MaterialTheme.typography.labelSmall.copy(color = TextTertiary)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StreamingStatusRow(agentState: AgentState) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(14.dp),
                strokeWidth = 1.8.dp,
                color = ElectricCyan
            )
            val statusLabel = when (agentState) {
                is AgentState.Thinking -> "Thinking..."
                is AgentState.ExecutingTool -> "Running ${agentState.toolName}..."
                is AgentState.Generating -> "Generating..."
                else -> "Working..."
            }
            Text(
                text = statusLabel,
                style = MaterialTheme.typography.labelMedium.copy(
                    color = TextSecondary,
                    fontSize = 12.5.sp
                )
            )
        }

        if (agentState is AgentState.Generating && agentState.partialText.isNotEmpty()) {
            MarkdownText(markdown = agentState.partialText)
        }
    }
}

@Composable
private fun ChatInputDock(
    value: String,
    onValueChange: (String) -> Unit,
    isBusy: Boolean,
    onSend: () -> Unit,
    onStop: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(ObsidianBg)
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(SurfaceLayer1)
                .border(0.75.dp, HairlineBorder, RoundedCornerShape(24.dp))
                .padding(start = 8.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            TextField(
                value = value,
                onValueChange = onValueChange,
                enabled = !isBusy,
                placeholder = {
                    Text(
                        text = if (isBusy) "Generating response locally..." else "Ask AEGIS anything...",
                        color = TextTertiary,
                        style = MaterialTheme.typography.bodyMedium
                    )
                },
                maxLines = 4,
                modifier = Modifier.weight(1f),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    disabledContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    disabledIndicatorColor = Color.Transparent,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary,
                    disabledTextColor = TextTertiary,
                    cursorColor = ElectricCyan
                )
            )

            Box(
                modifier = Modifier.padding(bottom = 4.dp)
            ) {
                if (isBusy) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(StatusCritical.copy(alpha = 0.16f))
                            .border(1.dp, StatusCritical.copy(alpha = 0.7f), CircleShape)
                            .clickable(onClick = onStop)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Stop,
                            contentDescription = "Stop generation",
                            tint = StatusCritical,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                } else {
                    val canSend = value.trim().isNotEmpty()
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(if (canSend) ElectricCyan else SurfaceLayer2)
                            .clickable(enabled = canSend, onClick = onSend)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = "Send",
                            tint = if (canSend) ObsidianBg else TextTertiary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}
