package com.example.ui.screens

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.DirectoryProfile
import com.example.data.StatusAudience
import com.example.data.StatusUpdate
import com.example.data.UiState
import com.example.ui.components.LiquidButtonStyle
import com.example.ui.components.LiquidGlassButton
import com.example.ui.components.LiquidGlassIconButton
import com.example.ui.components.LiquidGlassPill
import com.example.ui.components.LiquidGlassSurface
import com.example.ui.components.PostmanAvatar
import com.example.ui.theme.StatusBackdropGradients
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UpdatesScreen(
    currentUserId: String,
    currentUserPhotoUrl: String? = null,
    directoryProfiles: List<DirectoryProfile> = emptyList(),
    statusesState: UiState<List<StatusUpdate>>,
    onCreateStatus: (String, Long, StatusAudience) -> Unit,
    onRecordView: (StatusUpdate) -> Unit,
    onReactStatus: (StatusUpdate, String) -> Unit,
    onDeleteStatus: (String) -> Unit
) {
    var showCreateSheet by remember { mutableStateOf(false) }
    var viewingStatus by remember { mutableStateOf<StatusUpdate?>(null) }
    val directoryByUid = remember(directoryProfiles) { directoryProfiles.associateBy { it.userId } }
    val resolveAuthorPhoto: (String) -> String? = { authorId ->
        if (authorId == currentUserId) {
            currentUserPhotoUrl ?: directoryByUid[authorId]?.photoUrl
        } else {
            directoryByUid[authorId]?.photoUrl
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp)
    ) {
        Spacer(Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = "Updates",
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "Ephemeral 24-hour moments",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            LiquidGlassIconButton(
                onClick = { showCreateSheet = true },
                icon = Icons.Rounded.Add,
                contentDescription = "Post status update",
                style = LiquidButtonStyle.PRIMARY,
                modifier = Modifier.testTag("create_status_button")
            )
        }

        Spacer(Modifier.height(16.dp))

        when (statusesState) {
            is UiState.Loading -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
            }
            is UiState.Error -> {
                LiquidGlassSurface(modifier = Modifier.fillMaxWidth()) {
                    Text(statusesState.message, color = MaterialTheme.colorScheme.error)
                }
            }
            is UiState.Success -> {
                val statuses = statusesState.data
                if (statuses.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(bottom = 110.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        LiquidGlassSurface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(30.dp),
                            elevated = true,
                            contentPadding = PaddingValues(26.dp)
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                LiquidGlassSurface(
                                    shape = CircleShape,
                                    accented = true,
                                    contentPadding = PaddingValues(18.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.AutoAwesome,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(32.dp)
                                    )
                                }
                                Spacer(Modifier.height(16.dp))
                                Text(
                                    text = "Share a 24-hour status",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = "Post a quick thought with custom glass gradients, audience privacy controls, and live view counters.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(Modifier.height(20.dp))
                                LiquidGlassButton(
                                    onClick = { showCreateSheet = true },
                                    modifier = Modifier.fillMaxWidth(),
                                    style = LiquidButtonStyle.PRIMARY
                                ) {
                                    Text("Publish Status")
                                }
                            }
                        }
                    }
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        contentPadding = PaddingValues(bottom = 112.dp)
                    ) {
                        items(statuses, key = { it.id }) { status ->
                            val colors = StatusBackdropGradients[(status.backgroundPreset.toInt().coerceAtLeast(0)) % StatusBackdropGradients.size]
                            val hoursLeft = (((status.expiresAtMillis - System.currentTimeMillis()) / 3_600_000L).coerceAtLeast(1L))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(26.dp))
                                    .background(Brush.linearGradient(colors))
                                    .border(
                                        width = 1.dp,
                                        color = Color.White.copy(alpha = 0.28f),
                                        shape = RoundedCornerShape(26.dp)
                                    )
                                    .clickable {
                                        onRecordView(status)
                                        viewingStatus = status
                                    }
                                    .padding(18.dp)
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        PostmanAvatar(
                                            name = status.authorName,
                                            colorIndex = status.authorAvatarColor,
                                            size = 42.dp,
                                            photoUrl = resolveAuthorPhoto(status.authorId)
                                        )
                                        Spacer(Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = if (status.authorId == currentUserId) "${status.authorName} (You)" else status.authorName,
                                                style = MaterialTheme.typography.titleMedium,
                                                color = Color.White
                                            )
                                            Text(
                                                text = "${hoursLeft}h remaining • ${if (status.resolvedAudience() == StatusAudience.PRIVATE) "Private" else "Everyone"}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = Color.White.copy(alpha = 0.72f)
                                            )
                                        }
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Visibility,
                                                contentDescription = "Views",
                                                tint = Color.White.copy(alpha = 0.8f),
                                                modifier = Modifier.size(15.dp)
                                            )
                                            Text(
                                                text = "${status.viewerUids.size}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = Color.White.copy(alpha = 0.85f)
                                            )
                                        }
                                    }

                                    Text(
                                        text = status.text,
                                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Medium),
                                        color = Color.White,
                                        maxLines = 4,
                                        overflow = TextOverflow.Ellipsis
                                    )

                                    if (status.reactions.isNotEmpty()) {
                                        val summary = status.reactions.values.groupingBy { it }.eachCount()
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            summary.forEach { (emoji, count) ->
                                                Box(
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(50))
                                                        .background(Color.White.copy(alpha = 0.18f))
                                                        .padding(horizontal = 10.dp, vertical = 4.dp)
                                                ) {
                                                    Text("$emoji $count", style = MaterialTheme.typography.labelSmall, color = Color.White)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateSheet) {
        ModalBottomSheet(
            onDismissRequest = { showCreateSheet = false },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            CreateStatusSheetContent(
                onPublish = { text, preset, audience ->
                    showCreateSheet = false
                    onCreateStatus(text, preset, audience)
                }
            )
        }
    }

    viewingStatus?.let { status ->
        StatusViewerDialog(
            status = status,
            authorPhotoUrl = resolveAuthorPhoto(status.authorId),
            isMine = status.authorId == currentUserId,
            onReact = { emoji -> onReactStatus(status, emoji) },
            onDelete = {
                onDeleteStatus(status.id)
                viewingStatus = null
            },
            onDismiss = { viewingStatus = null }
        )
    }
}

@Composable
private fun CreateStatusSheetContent(
    onPublish: (String, Long, StatusAudience) -> Unit
) {
    var statusText by remember { mutableStateOf("") }
    var selectedPreset by remember { mutableLongStateOf(0L) }
    var audience by remember { mutableStateOf(StatusAudience.PUBLIC) }
    val gradientColors = StatusBackdropGradients[selectedPreset.toInt() % StatusBackdropGradients.size]

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("New 24-Hour Status", style = MaterialTheme.typography.headlineSmall)

        // Live preview card
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(140.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(Brush.linearGradient(gradientColors))
                .border(1.dp, Color.White.copy(alpha = 0.3f), RoundedCornerShape(24.dp))
                .padding(20.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = statusText.ifBlank { "Your status preview..." },
                style = MaterialTheme.typography.titleLarge,
                color = Color.White.copy(alpha = if (statusText.isBlank()) 0.55f else 1f),
                textAlign = TextAlign.Center,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis
            )
        }

        // Gradient selector swatches
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            StatusBackdropGradients.forEachIndexed { index, colors ->
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(Brush.linearGradient(colors))
                        .border(
                            width = if (selectedPreset == index.toLong()) 2.5.dp else 1.dp,
                            color = if (selectedPreset == index.toLong()) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.3f),
                            shape = CircleShape
                        )
                        .clickable { selectedPreset = index.toLong() }
                )
            }
        }

        OutlinedTextField(
            value = statusText,
            onValueChange = { statusText = it.take(400) },
            placeholder = { Text("What's on your mind?") },
            maxLines = 4,
            shape = RoundedCornerShape(20.dp),
            colors = glassTextFieldColors(),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("status_text_input")
        )

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            LiquidGlassPill(
                text = "Everyone",
                selected = audience == StatusAudience.PUBLIC,
                icon = Icons.Rounded.Public,
                onClick = { audience = StatusAudience.PUBLIC },
                modifier = Modifier.weight(1f)
            )
            LiquidGlassPill(
                text = "Only Me",
                selected = audience == StatusAudience.PRIVATE,
                icon = Icons.Rounded.Lock,
                onClick = { audience = StatusAudience.PRIVATE },
                modifier = Modifier.weight(1f)
            )
        }

        LiquidGlassButton(
            onClick = { onPublish(statusText.trim(), selectedPreset, audience) },
            enabled = statusText.trim().isNotEmpty(),
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .testTag("publish_status_button"),
            style = LiquidButtonStyle.PRIMARY
        ) {
            Text("Publish for 24 Hours")
        }
    }
}

@Composable
private fun StatusViewerDialog(
    status: StatusUpdate,
    authorPhotoUrl: String? = null,
    isMine: Boolean,
    onReact: (String) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    var started by remember { mutableStateOf(false) }
    val progress by animateFloatAsState(
        targetValue = if (started) 1f else 0f,
        animationSpec = tween(durationMillis = 7000, easing = LinearEasing),
        label = "status_progress"
    )
    LaunchedEffect(status.id) {
        started = true
        delay(7200)
        onDismiss()
    }

    val colors = StatusBackdropGradients[(status.backgroundPreset.toInt().coerceAtLeast(0)) % StatusBackdropGradients.size]

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.linearGradient(colors))
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(20.dp)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                LinearProgressIndicator(
                    progress = { progress },
                    color = Color.White,
                    trackColor = Color.White.copy(alpha = 0.25f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(50))
                )
                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PostmanAvatar(
                        name = status.authorName,
                        colorIndex = status.authorAvatarColor,
                        size = 42.dp,
                        photoUrl = authorPhotoUrl
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(status.authorName, style = MaterialTheme.typography.titleMedium, color = Color.White)
                        Text(
                            "${status.viewerUids.size} views • ${formatShortTime(status.createdAt)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.78f)
                        )
                    }
                    if (isMine) {
                        LiquidGlassIconButton(
                            onClick = onDelete,
                            icon = Icons.Rounded.Delete,
                            contentDescription = "Delete status",
                            style = LiquidButtonStyle.DESTRUCTIVE,
                            size = 42.dp
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    LiquidGlassIconButton(
                        onClick = onDismiss,
                        icon = Icons.Rounded.Close,
                        contentDescription = "Close status",
                        size = 42.dp
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = status.text,
                        style = MaterialTheme.typography.headlineMedium,
                        color = Color.White,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }

                if (status.resolvedAudience() == StatusAudience.PUBLIC) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        listOf("❤️", "🔥", "👏", "😮", "😂").forEach { emoji ->
                            LiquidGlassSurface(
                                modifier = Modifier
                                    .size(52.dp)
                                    .clip(CircleShape)
                                    .clickable { onReact(emoji) },
                                shape = CircleShape,
                                contentPadding = PaddingValues(0.dp)
                            ) {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Text(emoji, fontSize = 24.sp)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
