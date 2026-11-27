package com.pocketai.app.ui.screens.memory

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pocketai.app.data.database.entities.ChatMessageEntity
import com.pocketai.app.data.database.entities.MemoryFactEntity
import com.pocketai.app.data.database.entities.MessageRole
import com.pocketai.app.ui.components.PocketActionChip
import com.pocketai.app.ui.components.PocketBadge
import com.pocketai.app.ui.components.PocketSegmentedControl
import com.pocketai.app.ui.components.PocketSurface
import com.pocketai.app.ui.theme.ElectricCyan
import com.pocketai.app.ui.theme.HairlineBorder
import com.pocketai.app.ui.theme.HairlineSubtle
import com.pocketai.app.ui.theme.MutedVioletSoft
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
fun MemoryScreen(
    viewModel: MemoryViewModel,
    modifier: Modifier = Modifier
) {
    val memories by viewModel.memories.collectAsState()
    val chatMessages by viewModel.chatMessages.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val selectedCategory by viewModel.selectedCategory.collectAsState()

    var activeTab by remember { mutableIntStateOf(0) } // 0 = Memories, 1 = Conversations
    var showAddDialog by remember { mutableStateOf(false) }
    var pendingDeleteFact by remember { mutableStateOf<MemoryFactEntity?>(null) }
    var showClearAllConfirm by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBg)
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Memory & History",
                        style = MaterialTheme.typography.headlineMedium.copy(
                            color = TextPrimary,
                            fontWeight = FontWeight.SemiBold
                        )
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = null,
                            tint = StatusOffline,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = "Private on-device SQLite storage · Never uploaded or synced",
                            style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary)
                        )
                    }
                }
            }

            item {
                PocketSegmentedControl(
                    options = listOf(
                        "Memory Records (${memories.size})",
                        "Conversations (${chatMessages.size})"
                    ),
                    selectedIndex = activeTab,
                    onSelect = { activeTab = it }
                )
            }

            item {
                TextField(
                    value = searchQuery,
                    onValueChange = { viewModel.updateSearchQuery(it) },
                    placeholder = {
                        Text(
                            text = if (activeTab == 0) "Search local memories..." else "Search conversations & tool logs...",
                            color = TextTertiary,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = "Search",
                            tint = TextTertiary,
                            modifier = Modifier.size(19.dp)
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp)),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = SurfaceLayer1,
                        unfocusedContainerColor = SurfaceLayer1,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        cursorColor = ElectricCyan
                    ),
                    singleLine = true
                )
            }

            if (activeTab == 0) {
                item {
                    val categories = listOf("ALL", "PREFERENCE", "IDENTITY", "DEVICE", "USER_NOTE")
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LazyRow(
                            modifier = Modifier.weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(categories) { cat ->
                                PocketActionChip(
                                    label = cat,
                                    selected = selectedCategory.equals(cat, ignoreCase = true),
                                    onClick = { viewModel.selectCategory(cat) },
                                    accentColor = ElectricCyan
                                )
                            }
                        }

                        if (memories.isNotEmpty()) {
                            IconButton(onClick = { showClearAllConfirm = true }) {
                                Icon(
                                    imageVector = Icons.Default.DeleteSweep,
                                    contentDescription = "Clear all memories",
                                    tint = StatusCritical
                                )
                            }
                        }
                    }
                }

                if (memories.isEmpty()) {
                    item {
                        EmptyMemoryState(
                            title = "No Memory Records",
                            subtitle = "Save facts about your preferences or tap + to add a local memory."
                        )
                    }
                } else {
                    items(memories, key = { it.id }) { fact ->
                        MemoryFactCard(
                            fact = fact,
                            onDelete = { pendingDeleteFact = fact }
                        )
                    }
                }
            } else {
                item {
                    val userFacingCount = chatMessages.count {
                        it.role == MessageRole.USER || (it.role == MessageRole.ASSISTANT && it.modelTag != "native_tool")
                    }
                    val toolRecordCount = chatMessages.size - userFacingCount

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PocketBadge(label = "CHAT: $userFacingCount", color = ElectricCyan)
                            PocketBadge(label = "TOOLS: $toolRecordCount", color = StatusWarning)
                        }
                        if (chatMessages.isNotEmpty()) {
                            IconButton(onClick = { showClearAllConfirm = true }) {
                                Icon(
                                    imageVector = Icons.Default.DeleteSweep,
                                    contentDescription = "Clear conversations",
                                    tint = StatusCritical
                                )
                            }
                        }
                    }
                }

                if (chatMessages.isEmpty()) {
                    item {
                        EmptyMemoryState(
                            title = "No Conversation History",
                            subtitle = "Start a conversation in the Chat tab to see messages here."
                        )
                    }
                } else {
                    items(chatMessages.reversed(), key = { it.id }) { msg ->
                        ConversationHistoryCard(message = msg)
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(72.dp)) }
        }

        if (activeTab == 0) {
            FloatingActionButton(
                onClick = { showAddDialog = true },
                containerColor = ElectricCyan,
                contentColor = ObsidianBg,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(18.dp)
            ) {
                Icon(imageVector = Icons.Default.Add, contentDescription = "Add Memory")
            }
        }
    }

    pendingDeleteFact?.let { fact ->
        AlertDialog(
            onDismissRequest = { pendingDeleteFact = null },
            containerColor = SurfaceLayer1,
            title = { Text("Delete Memory?", color = TextPrimary, fontWeight = FontWeight.SemiBold) },
            text = { Text("Remove \"${fact.key}: ${fact.content}\" from Room?", color = TextSecondary) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteMemory(fact)
                    pendingDeleteFact = null
                }) {
                    Text("Delete", color = StatusCritical, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteFact = null }) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
    }

    if (showClearAllConfirm) {
        AlertDialog(
            onDismissRequest = { showClearAllConfirm = false },
            containerColor = SurfaceLayer1,
            title = {
                Text(
                    text = if (activeTab == 0) "Clear All Memories?" else "Clear Conversation History?",
                    color = TextPrimary,
                    fontWeight = FontWeight.SemiBold
                )
            },
            text = {
                Text(
                    text = if (activeTab == 0) {
                        "This permanently deletes all saved memory facts from your local database."
                    } else {
                        "This permanently deletes all conversation messages and internal tool logs from Room."
                    },
                    color = TextSecondary
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (activeTab == 0) viewModel.clearAllMemories() else viewModel.clearAllConversations()
                    showClearAllConfirm = false
                }) {
                    Text("Clear All", color = StatusCritical, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearAllConfirm = false }) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
    }

    if (showAddDialog) {
        AddMemoryDialog(
            onDismiss = { showAddDialog = false },
            onSave = { key, content, category ->
                viewModel.addMemory(key, content, category)
                showAddDialog = false
            }
        )
    }
}

@Composable
private fun EmptyMemoryState(title: String, subtitle: String) {
    PocketSurface(backgroundColor = SurfaceLayer1, borderColor = HairlineSubtle, padding = 28.dp) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Psychology,
                contentDescription = null,
                tint = TextTertiary,
                modifier = Modifier.size(32.dp)
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(
                    color = TextPrimary,
                    fontWeight = FontWeight.SemiBold
                )
            )
            Text(
                text = subtitle,
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary)
            )
        }
    }
}

@Composable
private fun MemoryFactCard(
    fact: MemoryFactEntity,
    onDelete: () -> Unit
) {
    val dateStr = remember(fact.createdAt) {
        SimpleDateFormat("MMM dd, HH:mm", Locale.getDefault()).format(Date(fact.createdAt))
    }

    PocketSurface(backgroundColor = SurfaceLayer1, borderColor = HairlineSubtle, padding = 14.dp) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PocketBadge(label = fact.category, color = ElectricCyan)
                    Text(
                        text = dateStr,
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = TextTertiary,
                            fontSize = 10.5.sp
                        )
                    )
                }
                Text(
                    text = fact.key,
                    style = MaterialTheme.typography.labelMedium.copy(
                        color = MutedVioletSoft,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold
                    )
                )
                Text(
                    text = fact.content,
                    style = MaterialTheme.typography.bodyMedium.copy(color = TextPrimary)
                )
            }

            IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = "Delete memory",
                    tint = TextTertiary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun ConversationHistoryCard(message: ChatMessageEntity) {
    val isInternalTool = message.role == MessageRole.TOOL ||
        message.modelTag == "native_tool" ||
        message.modelTag == "SYSTEM_OFFLINE"

    val timeStr = remember(message.timestamp) {
        SimpleDateFormat("MMM dd, HH:mm", Locale.getDefault()).format(Date(message.timestamp))
    }

    val badgeColor = when {
        isInternalTool -> StatusWarning
        message.role == MessageRole.USER -> MutedVioletSoft
        else -> ElectricCyan
    }

    val badgeLabel = when {
        message.role == MessageRole.TOOL -> "INTERNAL TOOL"
        message.modelTag == "native_tool" -> "TOOL OUTPUT"
        message.modelTag == "SYSTEM_OFFLINE" -> "SYSTEM"
        message.role == MessageRole.USER -> "USER"
        else -> "ASSISTANT"
    }

    PocketSurface(backgroundColor = SurfaceLayer1, borderColor = HairlineSubtle, padding = 13.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (isInternalTool) {
                        Icon(
                            imageVector = Icons.Default.Build,
                            contentDescription = null,
                            tint = StatusWarning,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                    PocketBadge(label = badgeLabel, color = badgeColor)
                }
                Text(
                    text = timeStr,
                    style = MaterialTheme.typography.labelSmall.copy(
                        color = TextTertiary,
                        fontSize = 10.5.sp
                    )
                )
            }

            Text(
                text = message.content,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall.copy(
                    color = if (isInternalTool) TextSecondary else TextPrimary
                )
            )
        }
    }
}

@Composable
private fun AddMemoryDialog(
    onDismiss: () -> Unit,
    onSave: (String, String, String) -> Unit
) {
    var key by remember { mutableStateOf("") }
    var content by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("USER_NOTE") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceLayer1,
        title = { Text("Add Local Memory", color = TextPrimary, fontWeight = FontWeight.SemiBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = key,
                    onValueChange = { key = it },
                    label = { Text("Key (e.g., preferred_language)", color = TextSecondary) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        focusedBorderColor = ElectricCyan,
                        unfocusedBorderColor = HairlineBorder
                    )
                )
                OutlinedTextField(
                    value = content,
                    onValueChange = { content = it },
                    label = { Text("Memory Content", color = TextSecondary) },
                    maxLines = 3,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        focusedBorderColor = ElectricCyan,
                        unfocusedBorderColor = HairlineBorder
                    )
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("USER_NOTE", "PREFERENCE", "IDENTITY").forEach { cat ->
                        PocketActionChip(
                            label = cat,
                            selected = category == cat,
                            onClick = { category = cat },
                            accentColor = ElectricCyan
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (key.isNotBlank() && content.isNotBlank()) {
                        onSave(key.trim(), content.trim(), category)
                    }
                }
            ) {
                Text("Save", color = ElectricCyan, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = TextSecondary)
            }
        }
    )
}
