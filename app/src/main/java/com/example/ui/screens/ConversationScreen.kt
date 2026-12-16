package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExitToApp
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.PersonRemove
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.example.data.CallType
import com.example.data.ChatMessage
import com.example.data.Conversation
import com.example.data.ConversationType
import com.example.data.DeviceKeyManager
import com.example.data.DirectoryProfile
import com.example.data.MessageType
import com.example.data.UiState
import com.example.media.ChatMediaCodec
import com.example.media.VoiceNoteManager
import com.example.ui.components.AmbientGlassBackdrop
import com.example.ui.components.LiquidButtonStyle
import com.example.ui.components.LiquidGlassButton
import com.example.ui.components.LiquidGlassIconButton
import com.example.ui.components.LiquidGlassSurface
import com.example.ui.components.PostmanAvatar
import com.example.ui.theme.LiquidAmber
import com.example.ui.theme.LiquidEmerald
import com.example.ui.theme.LiquidRose
import com.example.ui.theme.LocalGlassTokens
import com.example.ui.theme.MonoFontFamily
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val QuickReactions = listOf("❤️", "👍", "😂", "😮", "🔥", "🙏")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConversationScreen(
    currentUserId: String,
    currentUserPhotoUrl: String? = null,
    localFingerprint: String,
    conversation: Conversation,
    peerProfile: DirectoryProfile?,
    directoryProfiles: List<DirectoryProfile>,
    messagesState: UiState<List<ChatMessage>>,
    onBack: () -> Unit,
    onSendMessage: (String, MessageType, String?, String?, Long, ChatMessage?) -> Unit,
    onEditMessage: (String, String) -> Unit,
    onDeleteMessage: (String) -> Unit,
    onToggleReaction: (ChatMessage, String) -> Unit,
    onToggleStar: (ChatMessage) -> Unit,
    onPinMessage: (String?) -> Unit,
    onMarkRead: (ChatMessage) -> Unit,
    onSetTyping: (Boolean) -> Unit,
    onStartCall: (String, String, CallType) -> Unit,
    onUpdateGroup: (String, String) -> Unit,
    onAddMember: (DirectoryProfile) -> Unit,
    onRemoveMember: (String) -> Unit,
    onLeaveGroup: () -> Unit,
    onFeedback: (String) -> Unit
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipboardManager = LocalClipboardManager.current
    val glass = LocalGlassTokens.current
    val listState = rememberLazyListState()
    val voiceManager = remember(context) { VoiceNoteManager(context) }

    DisposableEffect(Unit) {
        onDispose {
            onSetTyping(false)
            voiceManager.release()
        }
    }

    var composerText by remember { mutableStateOf("") }
    var replyTarget by remember { mutableStateOf<ChatMessage?>(null) }
    var editingTarget by remember { mutableStateOf<ChatMessage?>(null) }
    var actionTarget by remember { mutableStateOf<ChatMessage?>(null) }
    var previewImageMessage by remember { mutableStateOf<ChatMessage?>(null) }
    var isSyncingMedia by remember { mutableStateOf(false) }
    var searchOpen by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var showInfoSheet by remember { mutableStateOf(false) }
    var showSafetyDialog by remember { mutableStateOf(false) }

    // Voice recording & playback state
    var recording by remember { mutableStateOf(false) }
    var recordingSec by remember { mutableLongStateOf(0L) }
    val waveformSamples = remember { mutableStateListOf<Float>() }
    var playingMsgId by remember { mutableStateOf<String?>(null) }
    var playbackSpeed by remember { mutableFloatStateOf(1.0f) }

    val startVoiceRecording: () -> Unit = {
        voiceManager.startRecording()
            .onSuccess {
                recording = true
                recordingSec = 0L
                waveformSamples.clear()
            }
            .onFailure {
                onFeedback("Microphone unavailable: ${it.localizedMessage ?: "error"}")
            }
    }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startVoiceRecording() else onFeedback("Microphone permission is needed to record voice notes")
    }

    // Zero-permission Android Photo Picker (Google Play compliant!) -> compressed Base64 for real-time cross-device sync
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            val caption = composerText.trim()
            val pendingReply = replyTarget
            val fileName = resolveDisplayName(context, uri) ?: "Photo.jpg"
            scope.launch {
                isSyncingMedia = true
                ChatMediaCodec.encodeChatImageDataUri(context, uri)
                    .onSuccess { dataUri ->
                        onSendMessage(caption, MessageType.IMAGE, fileName, dataUri, 0L, pendingReply)
                        composerText = ""
                        replyTarget = null
                    }
                    .onFailure { err ->
                        onFeedback(err.localizedMessage ?: "Could not prepare photo for sync")
                    }
                isSyncingMedia = false
            }
        }
    }

    val docPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val caption = composerText.trim()
            val pendingReply = replyTarget
            val fileName = resolveDisplayName(context, uri) ?: "Document"
            scope.launch {
                isSyncingMedia = true
                ChatMediaCodec.encodeDocumentDataUri(context, uri)
                    .onSuccess { dataUri ->
                        onSendMessage(caption, MessageType.DOCUMENT, fileName, dataUri, 0L, pendingReply)
                        composerText = ""
                        replyTarget = null
                    }
                    .onFailure { err ->
                        onFeedback(err.localizedMessage ?: "Could not prepare document for sync")
                    }
                isSyncingMedia = false
            }
        }
    }

    // Poll waveform while recording
    LaunchedEffect(recording) {
        while (recording) {
            recordingSec = voiceManager.elapsedRecordingSeconds()
            waveformSamples.add(voiceManager.currentAmplitudeNormalized())
            if (waveformSamples.size > 28) waveformSamples.removeAt(0)
            delay(140)
        }
    }

    // Typing debounce
    LaunchedEffect(composerText) {
        if (composerText.isNotBlank()) {
            onSetTyping(true)
            delay(2500)
            onSetTyping(false)
        } else {
            onSetTyping(false)
        }
    }

    val messages = (messagesState as? UiState.Success)?.data.orEmpty()
    val filteredMessages = remember(messages, searchQuery) {
        if (searchQuery.isBlank()) messages
        else messages.filter { it.text.contains(searchQuery, ignoreCase = true) || it.senderName.contains(searchQuery, ignoreCase = true) }
    }
    val pinnedMsg = remember(messages, conversation.pinnedMessageId) {
        conversation.pinnedMessageId?.let { pid -> messages.firstOrNull { it.id == pid } }
    }

    // Auto-scroll and mark unread messages as read
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty() && searchQuery.isBlank()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
        messages.forEach { msg ->
            if (msg.senderId != currentUserId && currentUserId !in msg.readByUids) {
                onMarkRead(msg)
            }
        }
    }

    val isGroup = conversation.resolvedType() == ConversationType.GROUP
    val peerUid = conversation.peerUid(currentUserId)
    val isSelfChat = !isGroup && peerUid == null
    val directoryByUid = remember(directoryProfiles) { directoryProfiles.associateBy { it.userId } }
    val headerPhotoUrl = when {
        isGroup -> null
        isSelfChat -> currentUserPhotoUrl ?: directoryByUid[currentUserId]?.photoUrl
        else -> peerProfile?.photoUrl
    }
    val headerOnline = !isGroup && (isSelfChat || peerProfile?.online == true)
    val title = conversation.displayTitle(currentUserId)
    val othersTyping = conversation.typingUids.filter { it != currentUserId }
    val statusLine = when {
        othersTyping.isNotEmpty() -> {
            val typer = conversation.participantNames[othersTyping.first()] ?: "Someone"
            if (isGroup) "$typer is typing..." else "typing..."
        }
        isGroup -> "${conversation.memberUids.size} members • Encrypted"
        isSelfChat -> "Saved Messages • Encrypted"
        peerProfile?.online == true -> "Online now • Encrypted"
        else -> "Encrypted • Tap lock to verify"
    }

    AmbientGlassBackdrop {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
        ) {
            // Top liquid glass bar
            LiquidGlassSurface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                shape = RoundedCornerShape(26.dp),
                elevated = true,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LiquidGlassIconButton(
                        onClick = onBack,
                        icon = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back to chats",
                        size = 44.dp,
                        modifier = Modifier.testTag("chat_back_button")
                    )
                    Spacer(Modifier.width(10.dp))
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { showInfoSheet = true }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PostmanAvatar(
                            name = title,
                            colorIndex = conversation.displayAvatarColor(currentUserId),
                            size = 42.dp,
                            photoUrl = headerPhotoUrl,
                            online = headerOnline,
                            isGroup = isGroup
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = statusLine,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (othersTyping.isNotEmpty() || headerOnline) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    if (!isGroup && peerUid != null) {
                        LiquidGlassIconButton(
                            onClick = { onStartCall(peerUid, title, CallType.VOICE) },
                            icon = Icons.Rounded.Call,
                            contentDescription = "Voice call",
                            size = 42.dp,
                            iconSize = 19.dp,
                            modifier = Modifier.testTag("chat_voice_call_button")
                        )
                        Spacer(Modifier.width(6.dp))
                        LiquidGlassIconButton(
                            onClick = { onStartCall(peerUid, title, CallType.VIDEO) },
                            icon = Icons.Rounded.Videocam,
                            contentDescription = "Video call",
                            size = 42.dp,
                            iconSize = 19.dp,
                            modifier = Modifier.testTag("chat_video_call_button")
                        )
                    } else {
                        LiquidGlassIconButton(
                            onClick = { searchOpen = !searchOpen; if (!searchOpen) searchQuery = "" },
                            icon = if (searchOpen) Icons.Rounded.Close else Icons.Rounded.Search,
                            contentDescription = "Search messages",
                            size = 42.dp,
                            iconSize = 19.dp
                        )
                        Spacer(Modifier.width(6.dp))
                        LiquidGlassIconButton(
                            onClick = { showInfoSheet = true },
                            icon = Icons.Rounded.Info,
                            contentDescription = "Conversation info",
                            size = 42.dp,
                            iconSize = 19.dp
                        )
                    }
                }
            }

            // In-chat search bar
            AnimatedVisibility(visible = searchOpen) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search in conversation...") },
                    singleLine = true,
                    shape = RoundedCornerShape(20.dp),
                    colors = glassTextFieldColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                )
            }

            // Pinned message bar
            AnimatedVisibility(visible = pinnedMsg != null) {
                pinnedMsg?.let { pinned ->
                    LiquidGlassSurface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        shape = RoundedCornerShape(18.dp),
                        accented = true,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PushPin,
                                contentDescription = "Pinned",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Pinned • ${pinned.senderName}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = pinned.text.ifBlank { pinned.mediaLabel ?: pinned.messageType },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Unpin message",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .size(20.dp)
                                    .clickable { onPinMessage(null) }
                            )
                        }
                    }
                }
            }

            // Message feed
            Box(modifier = Modifier.weight(1f)) {
                when (messagesState) {
                    is UiState.Loading -> {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                        }
                    }
                    is UiState.Error -> {
                        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                            LiquidGlassSurface {
                                Text(
                                    text = messagesState.message,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                    is UiState.Success -> {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            item(key = "e2ee_banner") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 8.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    LiquidGlassSurface(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(18.dp))
                                            .clickable { showSafetyDialog = true },
                                        shape = RoundedCornerShape(18.dp),
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                imageVector = Icons.Rounded.Lock,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Text(
                                                text = "Protected by device identity keys • Tap to verify",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }

                            items(filteredMessages, key = { it.id }) { msg ->
                                MessageBubbleItem(
                                    message = msg,
                                    isMine = msg.senderId == currentUserId,
                                    showSenderName = isGroup && msg.senderId != currentUserId,
                                    isStarred = currentUserId in msg.starredByUids,
                                    isPlayingVoice = playingMsgId == msg.id,
                                    playbackSpeed = playbackSpeed,
                                    onToggleVoicePlay = {
                                        val source = msg.mediaUri
                                        if (source.isNullOrBlank()) {
                                            onFeedback("Voice audio is unavailable")
                                        } else {
                                            val started = voiceManager.togglePlayback(
                                                source = source,
                                                speed = playbackSpeed,
                                                cacheKey = msg.id
                                            ) {
                                                playingMsgId = null
                                            }
                                            if (!started && playingMsgId != msg.id) {
                                                onFeedback("Could not play this voice note")
                                            }
                                            playingMsgId = if (started) msg.id else null
                                        }
                                    },
                                    onCycleSpeed = {
                                        playbackSpeed = when (playbackSpeed) {
                                            1.0f -> 1.5f
                                            1.5f -> 2.0f
                                            else -> 1.0f
                                        }
                                        voiceManager.setPlaybackSpeed(playbackSpeed)
                                    },
                                    onOpenImage = {
                                        if (!msg.mediaUri.isNullOrBlank()) {
                                            previewImageMessage = msg
                                        }
                                    },
                                    onOpenDocument = {
                                        scope.launch {
                                            ChatMediaCodec.openSyncedDocument(
                                                context = context,
                                                messageId = msg.id,
                                                mediaUri = msg.mediaUri,
                                                fileName = msg.mediaLabel ?: "attachment"
                                            ).onFailure { err ->
                                                onFeedback(err.localizedMessage ?: "Unable to open document")
                                            }
                                        }
                                    },
                                    onLongPress = { if (!msg.deleted) actionTarget = msg }
                                )
                            }
                        }
                    }
                }
            }

            // Reply or Edit strip above composer
            AnimatedVisibility(
                visible = replyTarget != null || editingTarget != null,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                val label = if (editingTarget != null) "Editing message" else "Replying to ${replyTarget?.senderName}"
                val snippet = editingTarget?.text ?: replyTarget?.text.orEmpty().ifBlank { replyTarget?.mediaLabel ?: "Attachment" }
                LiquidGlassSurface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(18.dp),
                    accented = true,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = snippet,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Cancel reply or edit",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .size(20.dp)
                                .clickable {
                                    replyTarget = null
                                    editingTarget = null
                                    composerText = ""
                                }
                        )
                    }
                }
            }

            // Media sync progress banner
            AnimatedVisibility(
                visible = isSyncingMedia,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                LiquidGlassSurface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(18.dp),
                    accented = true,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Encrypting & syncing attachment...",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            // Bottom Liquid Glass Composer or Active Voice Recorder
            LiquidGlassSurface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                shape = RoundedCornerShape(28.dp),
                elevated = true,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
            ) {
                if (recording) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        LiquidGlassIconButton(
                            onClick = {
                                voiceManager.cancelRecording()
                                recording = false
                            },
                            icon = Icons.Rounded.Delete,
                            contentDescription = "Cancel recording",
                            style = LiquidButtonStyle.DESTRUCTIVE,
                            size = 44.dp
                        )
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(LiquidRose)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = formatDuration(recordingSec),
                                style = MaterialTheme.typography.labelLarge.copy(fontFamily = MonoFontFamily),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(Modifier.width(8.dp))
                            waveformSamples.takeLast(18).forEach { amp ->
                                Box(
                                    modifier = Modifier
                                        .width(3.dp)
                                        .height((6 + amp * 24).dp)
                                        .clip(RoundedCornerShape(50))
                                        .background(MaterialTheme.colorScheme.primary)
                                )
                            }
                        }
                        LiquidGlassIconButton(
                            onClick = {
                                val recorded = voiceManager.stopAndFinalizeRecording()
                                recording = false
                                if (recorded != null) {
                                    val (file, durSec) = recorded
                                    val pendingReply = replyTarget
                                    scope.launch {
                                        isSyncingMedia = true
                                        ChatMediaCodec.encodeVoiceNoteDataUri(file)
                                            .onSuccess { dataUri ->
                                                onSendMessage(
                                                    "Voice note",
                                                    MessageType.VOICE,
                                                    file.name,
                                                    dataUri,
                                                    durSec,
                                                    pendingReply
                                                )
                                                replyTarget = null
                                            }
                                            .onFailure { err ->
                                                onFeedback(err.localizedMessage ?: "Voice note could not be synced")
                                            }
                                        isSyncingMedia = false
                                    }
                                }
                            },
                            icon = Icons.AutoMirrored.Rounded.Send,
                            contentDescription = "Send voice note",
                            style = LiquidButtonStyle.PRIMARY,
                            size = 46.dp,
                            modifier = Modifier.testTag("send_voice_note_button")
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        LiquidGlassIconButton(
                            onClick = {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            icon = Icons.Rounded.Image,
                            contentDescription = "Attach photo",
                            size = 42.dp,
                            iconSize = 20.dp,
                            modifier = Modifier.testTag("attach_photo_button")
                        )
                        LiquidGlassIconButton(
                            onClick = { docPickerLauncher.launch(arrayOf("*/*")) },
                            icon = Icons.Rounded.AttachFile,
                            contentDescription = "Attach document",
                            size = 42.dp,
                            iconSize = 20.dp,
                            modifier = Modifier.testTag("attach_doc_button")
                        )
                        OutlinedTextField(
                            value = composerText,
                            onValueChange = { composerText = it.take(2000) },
                            placeholder = {
                                Text(
                                    text = if (editingTarget != null) "Edit message..." else "Message...",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            },
                            maxLines = 4,
                            shape = RoundedCornerShape(22.dp),
                            colors = glassTextFieldColors(),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("message_composer_input")
                        )
                        if (composerText.isNotBlank()) {
                            LiquidGlassIconButton(
                                onClick = {
                                    val toEdit = editingTarget
                                    if (toEdit != null) {
                                        onEditMessage(toEdit.id, composerText.trim())
                                        editingTarget = null
                                    } else {
                                        onSendMessage(composerText.trim(), MessageType.TEXT, null, null, 0L, replyTarget)
                                        replyTarget = null
                                    }
                                    composerText = ""
                                },
                                icon = if (editingTarget != null) Icons.Rounded.Done else Icons.AutoMirrored.Rounded.Send,
                                contentDescription = "Send message",
                                style = LiquidButtonStyle.PRIMARY,
                                size = 46.dp,
                                modifier = Modifier.testTag("send_message_button")
                            )
                        } else {
                            LiquidGlassIconButton(
                                onClick = {
                                    val hasPerm = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.RECORD_AUDIO
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (hasPerm) startVoiceRecording()
                                    else audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                },
                                icon = Icons.Rounded.Mic,
                                contentDescription = "Record voice note",
                                style = LiquidButtonStyle.PRIMARY,
                                size = 46.dp,
                                modifier = Modifier.testTag("record_voice_button")
                            )
                        }
                    }
                }
            }
        }
    }

    // Message Action Bottom Sheet (Reactions, Reply, Copy, Star, Pin, Edit, Delete)
    actionTarget?.let { target ->
        ModalBottomSheet(
            onDismissRequest = { actionTarget = null },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    QuickReactions.forEach { emoji ->
                        LiquidGlassSurface(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .clickable {
                                    onToggleReaction(target, emoji)
                                    actionTarget = null
                                },
                            shape = CircleShape,
                            contentPadding = PaddingValues(0.dp)
                        ) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text(text = emoji, fontSize = 22.sp)
                            }
                        }
                    }
                }

                Spacer(Modifier.height(4.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    LiquidGlassButton(
                        onClick = {
                            replyTarget = target
                            editingTarget = null
                            actionTarget = null
                        },
                        modifier = Modifier.weight(1f),
                        style = LiquidButtonStyle.GLASS
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Reply, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Reply")
                    }
                    LiquidGlassButton(
                        onClick = {
                            clipboardManager.setText(AnnotatedString(target.text))
                            onFeedback("Copied to clipboard")
                            actionTarget = null
                        },
                        modifier = Modifier.weight(1f),
                        style = LiquidButtonStyle.GLASS
                    ) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Copy")
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    LiquidGlassButton(
                        onClick = {
                            onToggleStar(target)
                            actionTarget = null
                        },
                        modifier = Modifier.weight(1f),
                        style = LiquidButtonStyle.GLASS
                    ) {
                        Icon(Icons.Rounded.Star, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (currentUserId in target.starredByUids) "Unstar" else "Star")
                    }
                    LiquidGlassButton(
                        onClick = {
                            val nextPin = if (conversation.pinnedMessageId == target.id) null else target.id
                            onPinMessage(nextPin)
                            actionTarget = null
                        },
                        modifier = Modifier.weight(1f),
                        style = LiquidButtonStyle.GLASS
                    ) {
                        Icon(Icons.Rounded.PushPin, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (conversation.pinnedMessageId == target.id) "Unpin" else "Pin")
                    }
                }

                if (target.senderId == currentUserId) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (target.resolvedType() == MessageType.TEXT) {
                            LiquidGlassButton(
                                onClick = {
                                    editingTarget = target
                                    replyTarget = null
                                    composerText = target.text
                                    actionTarget = null
                                },
                                modifier = Modifier.weight(1f),
                                style = LiquidButtonStyle.PRIMARY
                            ) {
                                Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Edit")
                            }
                        }
                        LiquidGlassButton(
                            onClick = {
                                onDeleteMessage(target.id)
                                actionTarget = null
                            },
                            modifier = Modifier.weight(1f),
                            style = LiquidButtonStyle.DESTRUCTIVE
                        ) {
                            Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Delete")
                        }
                    }
                }
            }
        }
    }

    // Group & Chat Info Sheet
    if (showInfoSheet) {
        ModalBottomSheet(
            onDismissRequest = { showInfoSheet = false },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            ConversationInfoSheet(
                currentUserId = currentUserId,
                currentUserPhotoUrl = currentUserPhotoUrl,
                conversation = conversation,
                directoryProfiles = directoryProfiles,
                onOpenSafety = {
                    showInfoSheet = false
                    showSafetyDialog = true
                },
                onUpdateGroup = onUpdateGroup,
                onAddMember = onAddMember,
                onRemoveMember = onRemoveMember,
                onLeaveGroup = {
                    showInfoSheet = false
                    onLeaveGroup()
                }
            )
        }
    }

    // Cryptographic Safety Number Verification Dialog
    if (showSafetyDialog) {
        val remoteFp = peerProfile?.publicKeyFingerprint?.ifBlank { conversation.id } ?: conversation.id
        val safetyNumber = remember(localFingerprint, remoteFp) {
            DeviceKeyManager.computeSafetyNumber(localFingerprint, remoteFp)
        }
        AlertDialog(
            onDismissRequest = { showSafetyDialog = false },
            icon = {
                Icon(
                    imageVector = Icons.Rounded.VerifiedUser,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            title = { Text("Verify Safety Number") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Compare this SHA-256 safety number derived from your AndroidKeyStore EC P-256 identity key with $title:",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    LiquidGlassSurface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        accented = true,
                        contentPadding = PaddingValues(14.dp)
                    ) {
                        Text(
                            text = safetyNumber,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontFamily = MonoFontFamily,
                                letterSpacing = 1.4.sp
                            ),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSafetyDialog = false }) { Text("Done") }
            }
        )
    }

    // Full-screen synced image lightbox preview
    previewImageMessage?.let { imgMsg ->
        val decodedFull = remember(imgMsg.mediaUri) {
            ChatMediaCodec.decodeImageDataUri(imgMsg.mediaUri)
        }
        Dialog(
            onDismissRequest = { previewImageMessage = null },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.94f))
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                if (decodedFull != null) {
                    Image(
                        bitmap = decodedFull,
                        contentDescription = imgMsg.mediaLabel ?: "Photo preview",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp)
                    )
                } else if (!imgMsg.mediaUri.isNullOrBlank()) {
                    AsyncImage(
                        model = imgMsg.mediaUri,
                        contentDescription = imgMsg.mediaLabel ?: "Photo preview",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp)
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = imgMsg.senderName,
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (!imgMsg.mediaLabel.isNullOrBlank()) {
                            Text(
                                text = imgMsg.mediaLabel,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.72f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    LiquidGlassIconButton(
                        onClick = { previewImageMessage = null },
                        icon = Icons.Rounded.Close,
                        contentDescription = "Close photo preview",
                        size = 44.dp
                    )
                }
                if (imgMsg.text.isNotBlank()) {
                    LiquidGlassSurface(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(20.dp),
                        shape = RoundedCornerShape(20.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        Text(
                            text = imgMsg.text,
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageBubbleItem(
    message: ChatMessage,
    isMine: Boolean,
    showSenderName: Boolean,
    isStarred: Boolean,
    isPlayingVoice: Boolean,
    playbackSpeed: Float,
    onToggleVoicePlay: () -> Unit,
    onCycleSpeed: () -> Unit,
    onOpenImage: () -> Unit,
    onOpenDocument: () -> Unit,
    onLongPress: () -> Unit
) {
    val glass = LocalGlassTokens.current
    val bubbleShape = RoundedCornerShape(
        topStart = 22.dp,
        topEnd = 22.dp,
        bottomStart = if (isMine) 22.dp else 6.dp,
        bottomEnd = if (isMine) 6.dp else 22.dp
    )
    val bubbleBrush = if (isMine) {
        Brush.linearGradient(listOf(glass.sentBubbleStart, glass.sentBubbleEnd))
    } else {
        Brush.linearGradient(listOf(glass.receivedBubble, glass.receivedBubble))
    }
    val textColor = if (isMine && !glass.isDark) Color.White else MaterialTheme.colorScheme.onSurface
    val metaColor = if (isMine && !glass.isDark) Color.White.copy(alpha = 0.78f) else MaterialTheme.colorScheme.onSurfaceVariant

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isMine) Alignment.End else Alignment.Start
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = 310.dp)
                .clip(bubbleShape)
                .background(bubbleBrush)
                .border(
                    width = 0.9.dp,
                    brush = Brush.linearGradient(listOf(glass.borderTop, glass.borderBottom)),
                    shape = bubbleShape
                )
                .combinedClickable(
                    onClick = {},
                    onLongClick = onLongPress
                )
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                if (showSenderName) {
                    Text(
                        text = message.senderName,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                // Reply preview
                if (!message.replyToPreview.isNullOrBlank()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.Black.copy(alpha = if (glass.isDark) 0.22f else 0.08f))
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Column {
                            Text(
                                text = message.replyToSender ?: "Reply",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isMine && !glass.isDark) Color.White else MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = message.replyToPreview,
                                style = MaterialTheme.typography.bodySmall,
                                color = metaColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                when {
                    message.deleted -> {
                        Text(
                            text = "This message was deleted",
                            style = MaterialTheme.typography.bodyMedium.copy(fontStyle = FontStyle.Italic),
                            color = metaColor
                        )
                    }
                    message.resolvedType() == MessageType.IMAGE -> {
                        val decodedImg = remember(message.mediaUri) {
                            ChatMediaCodec.decodeImageDataUri(message.mediaUri)
                        }
                        if (decodedImg != null) {
                            Image(
                                bitmap = decodedImg,
                                contentDescription = message.mediaLabel ?: "Shared image",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(185.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable(onClick = onOpenImage)
                            )
                        } else if (!message.mediaUri.isNullOrBlank()) {
                            AsyncImage(
                                model = message.mediaUri,
                                contentDescription = message.mediaLabel ?: "Shared image",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(185.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable(onClick = onOpenImage)
                            )
                        }
                        if (message.text.isNotBlank()) {
                            Text(text = message.text, style = MaterialTheme.typography.bodyMedium, color = textColor)
                        }
                    }
                    message.resolvedType() == MessageType.VOICE -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.22f))
                                    .clickable(onClick = onToggleVoicePlay),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (isPlayingVoice) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = if (isPlayingVoice) "Pause voice note" else "Play voice note",
                                    tint = textColor
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    val bars = listOf(8, 16, 12, 22, 14, 24, 10, 18, 20, 11, 15, 9)
                                    bars.forEach { h ->
                                        Box(
                                            modifier = Modifier
                                                .width(3.dp)
                                                .height(h.dp)
                                                .clip(RoundedCornerShape(50))
                                                .background(textColor.copy(alpha = if (isPlayingVoice) 0.95f else 0.55f))
                                        )
                                    }
                                }
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    text = formatDuration(message.voiceDurationSec),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = metaColor
                                )
                            }
                            Text(
                                text = "${playbackSpeed}x",
                                style = MaterialTheme.typography.labelSmall,
                                color = textColor,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color.White.copy(alpha = 0.16f))
                                    .clickable(onClick = onCycleSpeed)
                                    .padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                    }
                    message.resolvedType() == MessageType.DOCUMENT -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.Black.copy(alpha = if (glass.isDark) 0.18f else 0.06f))
                                .clickable(onClick = onOpenDocument)
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Description,
                                contentDescription = "Document",
                                tint = textColor,
                                modifier = Modifier.size(28.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = message.mediaLabel ?: "Attachment",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = textColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (message.text.isNotBlank()) message.text else "Tap to open synced file",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = metaColor,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    else -> {
                        Text(
                            text = message.text,
                            style = MaterialTheme.typography.bodyLarge,
                            color = textColor
                        )
                    }
                }

                // Footer metadata (star, edited, timestamp, read receipts)
                Row(
                    modifier = Modifier.align(Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (isStarred) {
                        Icon(
                            imageVector = Icons.Rounded.Star,
                            contentDescription = "Starred",
                            tint = LiquidAmber,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                    if (message.edited && !message.deleted) {
                        Text(text = "edited", style = MaterialTheme.typography.labelSmall, color = metaColor)
                    }
                    Text(
                        text = formatShortTime(message.createdAt),
                        style = MaterialTheme.typography.labelSmall,
                        color = metaColor
                    )
                    if (isMine) {
                        val readByOther = message.readByUids.size > 1
                        Icon(
                            imageVector = Icons.Rounded.DoneAll,
                            contentDescription = if (readByOther) "Read" else "Delivered",
                            tint = if (readByOther) LiquidEmerald else metaColor,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }
        }

        // Reaction pills beneath bubble
        if (message.reactions.isNotEmpty()) {
            val grouped = message.reactions.values.groupingBy { it }.eachCount()
            Row(
                modifier = Modifier.padding(top = 4.dp, start = 6.dp, end = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                grouped.forEach { (emoji, count) ->
                    LiquidGlassSurface(
                        shape = RoundedCornerShape(50),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = if (count > 1) "$emoji $count" else emoji,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ConversationInfoSheet(
    currentUserId: String,
    currentUserPhotoUrl: String? = null,
    conversation: Conversation,
    directoryProfiles: List<DirectoryProfile>,
    onOpenSafety: () -> Unit,
    onUpdateGroup: (String, String) -> Unit,
    onAddMember: (DirectoryProfile) -> Unit,
    onRemoveMember: (String) -> Unit,
    onLeaveGroup: () -> Unit
) {
    val isGroup = conversation.resolvedType() == ConversationType.GROUP
    val isAdmin = currentUserId in conversation.adminUids
    var titleEdit by remember(conversation.title) { mutableStateOf(conversation.title) }
    var descEdit by remember(conversation.description) { mutableStateOf(conversation.description) }
    val directoryByUid = remember(directoryProfiles) { directoryProfiles.associateBy { it.userId } }
    val candidates = remember(directoryProfiles, conversation.memberUids) {
        directoryProfiles.filter { it.userId !in conversation.memberUids }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = if (isGroup) "Group Info" else "Conversation Security",
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface
        )

        LiquidGlassButton(
            onClick = onOpenSafety,
            modifier = Modifier.fillMaxWidth(),
            style = LiquidButtonStyle.GLASS
        ) {
            Icon(Icons.Rounded.VerifiedUser, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Verify End-to-End Safety Number")
        }

        if (isGroup && isAdmin) {
            OutlinedTextField(
                value = titleEdit,
                onValueChange = { titleEdit = it.take(100) },
                label = { Text("Group Name") },
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                colors = glassTextFieldColors(),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = descEdit,
                onValueChange = { descEdit = it.take(300) },
                label = { Text("Description") },
                maxLines = 2,
                shape = RoundedCornerShape(18.dp),
                colors = glassTextFieldColors(),
                modifier = Modifier.fillMaxWidth()
            )
            LiquidGlassButton(
                onClick = { onUpdateGroup(titleEdit, descEdit) },
                enabled = titleEdit.trim().isNotEmpty(),
                modifier = Modifier.fillMaxWidth(),
                style = LiquidButtonStyle.PRIMARY
            ) {
                Text("Save Group Details")
            }
        }

        if (isGroup) {
            Text(
                text = "Members (${conversation.memberUids.size})",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            LazyColumn(
                modifier = Modifier.heightIn(max = 170.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(conversation.memberUids, key = { it }) { memberUid ->
                    val name = conversation.participantNames[memberUid] ?: "Member"
                    val memberIsAdmin = memberUid in conversation.adminUids
                    LiquidGlassSurface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        contentPadding = PaddingValues(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val memberPhotoUrl = if (memberUid == currentUserId) {
                                currentUserPhotoUrl ?: directoryByUid[memberUid]?.photoUrl
                            } else {
                                directoryByUid[memberUid]?.photoUrl
                            }
                            PostmanAvatar(
                                name = name,
                                colorIndex = conversation.participantColors[memberUid] ?: 0L,
                                size = 36.dp,
                                photoUrl = memberPhotoUrl
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(name, style = MaterialTheme.typography.titleSmall)
                                if (memberIsAdmin) {
                                    Text("Admin", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                }
                            }
                            if (isAdmin && memberUid != currentUserId) {
                                LiquidGlassIconButton(
                                    onClick = { onRemoveMember(memberUid) },
                                    icon = Icons.Rounded.PersonRemove,
                                    contentDescription = "Remove member",
                                    style = LiquidButtonStyle.DESTRUCTIVE,
                                    size = 38.dp,
                                    iconSize = 18.dp
                                )
                            }
                        }
                    }
                }
            }

            if (isAdmin && candidates.isNotEmpty()) {
                Text(
                    text = "Add from Directory",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                candidates.take(4).forEach { cand ->
                    LiquidGlassSurface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        contentPadding = PaddingValues(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(cand.displayName, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                            LiquidGlassIconButton(
                                onClick = { onAddMember(cand) },
                                icon = Icons.Rounded.PersonAdd,
                                contentDescription = "Add ${cand.displayName}",
                                style = LiquidButtonStyle.PRIMARY,
                                size = 38.dp,
                                iconSize = 18.dp
                            )
                        }
                    }
                }
            }

            LiquidGlassButton(
                onClick = onLeaveGroup,
                modifier = Modifier.fillMaxWidth(),
                style = LiquidButtonStyle.DESTRUCTIVE
            ) {
                Icon(Icons.Rounded.ExitToApp, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Leave Group")
            }
        }
    }
}

private fun resolveDisplayName(context: android.content.Context, uri: android.net.Uri): String? {
    return try {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    } catch (_: Exception) {
        null
    }
}

fun formatDuration(seconds: Long): String {
    val mins = seconds / 60
    val secs = seconds % 60
    return "%02d:%02d".format(mins, secs)
}
