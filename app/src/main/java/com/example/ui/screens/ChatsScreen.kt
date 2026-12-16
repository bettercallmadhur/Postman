package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Contacts
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.GroupAdd
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PersonSearch
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.unit.sp
import com.example.data.Conversation
import com.example.data.ConversationType
import com.example.data.DirectoryMatchKind
import com.example.data.DirectoryProfile
import com.example.data.UiState
import com.example.data.computePhoneSearchTokens
import com.example.data.matchDirectoryProfile
import com.example.ui.components.LiquidButtonStyle
import com.example.ui.components.LiquidGlassButton
import com.example.ui.components.LiquidGlassIconButton
import com.example.ui.components.LiquidGlassPill
import com.example.ui.components.LiquidGlassSurface
import com.example.ui.components.PostmanAvatar
import com.example.ui.theme.LiquidEmerald
import com.example.ui.theme.LocalGlassTokens
import com.google.firebase.Timestamp
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class ChatFilter(val label: String) {
    ALL("All"), DIRECT("Direct"), GROUPS("Groups")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatsScreen(
    currentUserId: String,
    currentUserPhotoUrl: String? = null,
    conversationsState: UiState<List<Conversation>>,
    directoryState: UiState<List<DirectoryProfile>>,
    blockedUserIds: List<String>,
    onOpenConversation: (String) -> Unit,
    onStartDirectChat: (DirectoryProfile) -> Unit,
    onOpenSavedMessages: () -> Unit,
    onCreateGroup: (String, String, List<DirectoryProfile>) -> Unit,
    onOpenContacts: () -> Unit = {},
    onLookupDirectory: suspend (String) -> List<DirectoryProfile> = { emptyList() }
) {
    var searchExpanded by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var activeFilter by remember { mutableStateOf(ChatFilter.ALL) }
    var showNewChatSheet by remember { mutableStateOf(false) }
    var showNewGroupSheet by remember { mutableStateOf(false) }

    val directoryProfiles = (directoryState as? UiState.Success)?.data.orEmpty()
    val directoryByUid = remember(directoryProfiles) { directoryProfiles.associateBy { it.userId } }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp)
    ) {
        Spacer(Modifier.height(12.dp))

        // Top minimal header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = "Postman",
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "Encrypted real-time conversations",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                LiquidGlassIconButton(
                    onClick = {
                        searchExpanded = !searchExpanded
                        if (!searchExpanded) searchQuery = ""
                    },
                    icon = if (searchExpanded) Icons.Rounded.Close else Icons.Rounded.Search,
                    contentDescription = "Search chats",
                    modifier = Modifier.testTag("toggle_chat_search")
                )
                LiquidGlassIconButton(
                    onClick = onOpenContacts,
                    icon = Icons.Rounded.Add,
                    contentDescription = "Select contact or start new chat",
                    style = LiquidButtonStyle.PRIMARY,
                    modifier = Modifier.testTag("new_chat_button")
                )
            }
        }

        AnimatedVisibility(
            visible = searchExpanded,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search chats, @username, or mobile number...") },
                singleLine = true,
                shape = RoundedCornerShape(22.dp),
                colors = glassTextFieldColors(),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp)
                    .testTag("chat_search_input")
            )
        }

        Spacer(Modifier.height(14.dp))

        // Filter pills + quick group creation
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            items(ChatFilter.entries) { filter ->
                LiquidGlassPill(
                    text = filter.label,
                    selected = activeFilter == filter,
                    onClick = { activeFilter = filter },
                    modifier = Modifier.testTag("filter_${filter.name.lowercase()}")
                )
            }
            item {
                LiquidGlassPill(
                    text = "Contacts",
                    selected = false,
                    icon = Icons.Rounded.Contacts,
                    onClick = onOpenContacts,
                    modifier = Modifier.testTag("quick_contacts_pill")
                )
            }
            item {
                LiquidGlassPill(
                    text = "New Group",
                    selected = false,
                    icon = Icons.Rounded.GroupAdd,
                    onClick = { showNewGroupSheet = true },
                    modifier = Modifier.testTag("quick_new_group_pill")
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        when (conversationsState) {
            is UiState.Loading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
            }
            is UiState.Error -> {
                LiquidGlassSurface(modifier = Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Could not load conversations",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.error
                        )
                        Text(
                            text = conversationsState.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            is UiState.Success -> {
                val filtered = remember(conversationsState.data, activeFilter, searchQuery, blockedUserIds, directoryByUid) {
                    conversationsState.data.filter { conv ->
                        val peerId = conv.peerUid(currentUserId)
                        val peerProfile = peerId?.let { directoryByUid[it] }
                        val isBlocked = conv.resolvedType() == ConversationType.DIRECT && peerId != null && peerId in blockedUserIds
                        val filterMatch = when (activeFilter) {
                            ChatFilter.ALL -> true
                            ChatFilter.DIRECT -> conv.resolvedType() == ConversationType.DIRECT
                            ChatFilter.GROUPS -> conv.resolvedType() == ConversationType.GROUP
                        }
                        val queryMatch = searchQuery.isBlank() ||
                            conv.displayTitle(currentUserId).contains(searchQuery, ignoreCase = true) ||
                            conv.lastMessageText.contains(searchQuery, ignoreCase = true) ||
                            (peerProfile != null && matchDirectoryProfile(peerProfile, searchQuery) != DirectoryMatchKind.NONE)
                        !isBlocked && filterMatch && queryMatch
                    }
                }

                val matchingPeople = remember(directoryProfiles, searchQuery, currentUserId, blockedUserIds) {
                    if (searchQuery.isBlank()) {
                        emptyList()
                    } else {
                        directoryProfiles
                            .filter { it.userId != currentUserId && it.userId !in blockedUserIds }
                            .mapNotNull { profile ->
                                val match = matchDirectoryProfile(profile, searchQuery)
                                if (match != DirectoryMatchKind.NONE) profile to match else null
                            }
                    }
                }

                if (filtered.isEmpty() && matchingPeople.isEmpty()) {
                    EmptyChatsState(
                        onNewChat = onOpenContacts,
                        onSavedMessages = onOpenSavedMessages
                    )
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 112.dp)
                    ) {
                        items(filtered, key = { it.id }) { conversation ->
                            val isGroup = conversation.resolvedType() == ConversationType.GROUP
                            val peerUid = conversation.peerUid(currentUserId)
                            val isSelfChat = !isGroup && peerUid == null
                            val peerProfile = peerUid?.let { directoryByUid[it] }
                            val resolvedPhotoUrl = when {
                                isGroup -> null
                                isSelfChat -> currentUserPhotoUrl ?: directoryByUid[currentUserId]?.photoUrl
                                else -> peerProfile?.photoUrl
                            }
                            val resolvedOnline = when {
                                isGroup -> false
                                isSelfChat -> true
                                else -> peerProfile?.online == true
                            }
                            ConversationRow(
                                conversation = conversation,
                                currentUserId = currentUserId,
                                peerOnline = resolvedOnline,
                                peerPhotoUrl = resolvedPhotoUrl,
                                onClick = { onOpenConversation(conversation.id) }
                            )
                        }
                        if (matchingPeople.isNotEmpty()) {
                            item(key = "people_search_header") {
                                Text(
                                    text = "People on Postman (${matchingPeople.size})",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 6.dp, bottom = 2.dp)
                                )
                            }
                            items(matchingPeople, key = { "dir_${it.first.userId}" }) { (profile, matchKind) ->
                                DirectoryPersonRow(
                                    profile = profile,
                                    matchedByPhone = matchKind == DirectoryMatchKind.PHONE_NUMBER,
                                    onClick = { onStartDirectChat(profile) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showNewChatSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showNewChatSheet = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            NewChatSheetContent(
                currentUserId = currentUserId,
                profiles = directoryProfiles.filter { it.userId != currentUserId && it.userId !in blockedUserIds },
                blockedUserIds = blockedUserIds,
                onLookupDirectory = onLookupDirectory,
                onSelectPeer = { peer ->
                    showNewChatSheet = false
                    onStartDirectChat(peer)
                },
                onOpenSavedMessages = {
                    showNewChatSheet = false
                    onOpenSavedMessages()
                },
                onOpenNewGroup = {
                    showNewChatSheet = false
                    showNewGroupSheet = true
                }
            )
        }
    }

    if (showNewGroupSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showNewGroupSheet = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            CreateGroupSheetContent(
                profiles = directoryProfiles.filter { it.userId != currentUserId && it.userId !in blockedUserIds },
                onCreate = { title, desc, selected ->
                    showNewGroupSheet = false
                    onCreateGroup(title, desc, selected)
                }
            )
        }
    }
}

@Composable
private fun ConversationRow(
    conversation: Conversation,
    currentUserId: String,
    peerOnline: Boolean,
    peerPhotoUrl: String?,
    onClick: () -> Unit
) {
    val title = conversation.displayTitle(currentUserId)
    val isGroup = conversation.resolvedType() == ConversationType.GROUP
    val othersTyping = conversation.typingUids.filter { it != currentUserId }
    val subtitle = when {
        othersTyping.isNotEmpty() -> {
            val typerName = conversation.participantNames[othersTyping.first()] ?: "Someone"
            if (isGroup) "$typerName is typing..." else "typing..."
        }
        conversation.lastMessageText.isNotBlank() -> conversation.lastMessageText
        else -> "Start an encrypted conversation"
    }

    LiquidGlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("conversation_row_${conversation.id}")
            .clip(RoundedCornerShape(24.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(24.dp),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PostmanAvatar(
                name = title,
                colorIndex = conversation.displayAvatarColor(currentUserId),
                size = 52.dp,
                photoUrl = peerPhotoUrl,
                online = !isGroup && peerOnline,
                isGroup = isGroup
            )
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (isGroup) {
                            Spacer(Modifier.width(6.dp))
                            Icon(
                                imageVector = Icons.Rounded.Groups,
                                contentDescription = "Group",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                        } else if (conversation.encrypted) {
                            Spacer(Modifier.width(5.dp))
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = "Encrypted",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                                modifier = Modifier.size(13.dp)
                            )
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = formatShortTime(conversation.updatedAt ?: conversation.createdAt),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (othersTyping.isNotEmpty()) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun EmptyChatsState(
    onNewChat: () -> Unit,
    onSavedMessages: () -> Unit
) {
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
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                LiquidGlassSurface(
                    shape = CircleShape,
                    accented = true,
                    contentPadding = PaddingValues(18.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Forum,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(34.dp)
                    )
                }
                Spacer(Modifier.height(18.dp))
                Text(
                    text = "Your inbox is spotless",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Discover people on Postman, create a group, or open Saved Messages to test encrypted notes right away.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(22.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    LiquidGlassButton(
                        onClick = onNewChat,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("empty_start_chat_button"),
                        style = LiquidButtonStyle.PRIMARY
                    ) {
                        Text("Contacts")
                    }
                    LiquidGlassButton(
                        onClick = onSavedMessages,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("empty_saved_messages_button"),
                        style = LiquidButtonStyle.GLASS
                    ) {
                        Text("Saved Notes")
                    }
                }
            }
        }
    }
}

@Composable
private fun DirectoryPersonRow(
    profile: DirectoryProfile,
    matchedByPhone: Boolean,
    onClick: () -> Unit
) {
    LiquidGlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("directory_person_${profile.userId}")
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        accented = matchedByPhone,
        contentPadding = PaddingValues(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PostmanAvatar(
                name = profile.displayName,
                colorIndex = profile.avatarColor,
                size = 44.dp,
                photoUrl = profile.photoUrl,
                online = profile.online
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = profile.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (matchedByPhone) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(LiquidEmerald.copy(alpha = 0.16f))
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PhoneAndroid,
                                contentDescription = null,
                                tint = LiquidEmerald,
                                modifier = Modifier.size(11.dp)
                            )
                            Text(
                                text = "Mobile match",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = LiquidEmerald
                            )
                        }
                    }
                }
                Text(
                    text = "@${profile.username} • ${profile.about}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun NewChatSheetContent(
    currentUserId: String,
    profiles: List<DirectoryProfile>,
    blockedUserIds: List<String>,
    onLookupDirectory: suspend (String) -> List<DirectoryProfile>,
    onSelectPeer: (DirectoryProfile) -> Unit,
    onOpenSavedMessages: () -> Unit,
    onOpenNewGroup: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    var remoteMatches by remember { mutableStateOf<List<DirectoryProfile>>(emptyList()) }
    var isLookingUp by remember { mutableStateOf(false) }

    LaunchedEffect(query) {
        val trimmed = query.trim()
        val isPhoneLookup = computePhoneSearchTokens(trimmed).isNotEmpty()
        val isHandleLookup = trimmed.removePrefix("@").length >= 2
        if (trimmed.isNotEmpty() && (isPhoneLookup || isHandleLookup)) {
            delay(280)
            isLookingUp = true
            remoteMatches = onLookupDirectory(trimmed)
                .filter { it.userId != currentUserId && it.userId !in blockedUserIds }
            isLookingUp = false
        } else {
            remoteMatches = emptyList()
            isLookingUp = false
        }
    }

    val combinedMatches = remember(profiles, remoteMatches, query) {
        val mergedById = linkedMapOf<String, Pair<DirectoryProfile, DirectoryMatchKind>>()
        profiles.forEach { profile ->
            val kind = matchDirectoryProfile(profile, query)
            if (kind != DirectoryMatchKind.NONE) {
                mergedById[profile.userId] = profile to kind
            }
        }
        remoteMatches.forEach { profile ->
            val kind = matchDirectoryProfile(profile, query).let {
                if (it == DirectoryMatchKind.NONE) DirectoryMatchKind.PHONE_NUMBER else it
            }
            mergedById[profile.userId] = profile to kind
        }
        mergedById.values.toList()
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp)
    ) {
        Text(
            text = "Find People",
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = "Search by @username, name, or mobile number",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(12.dp))

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("@username or +91 98765 43210") },
            leadingIcon = { Icon(Icons.Rounded.PersonSearch, contentDescription = null) },
            trailingIcon = {
                if (isLookingUp) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(20.dp),
            colors = glassTextFieldColors(),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("directory_search_input")
        )

        Spacer(Modifier.height(14.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            LiquidGlassButton(
                onClick = onOpenNewGroup,
                modifier = Modifier
                    .weight(1f)
                    .testTag("sheet_create_group_button"),
                style = LiquidButtonStyle.GLASS
            ) {
                Icon(Icons.Rounded.GroupAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("New Group")
            }
            LiquidGlassButton(
                onClick = onOpenSavedMessages,
                modifier = Modifier
                    .weight(1f)
                    .testTag("sheet_saved_messages_button"),
                style = LiquidButtonStyle.PRIMARY
            ) {
                Icon(Icons.Rounded.Bookmark, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Saved Notes")
            }
        }

        Spacer(Modifier.height(16.dp))
        Text(
            text = "Postman Directory (${combinedMatches.size})",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(8.dp))

        if (combinedMatches.isEmpty()) {
            LiquidGlassSurface(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = if (query.isBlank()) {
                        "No other discoverable users yet. Sign in from a second Google account or open Saved Notes to try real-time messaging."
                    } else {
                        "No user found for \"$query\". Make sure they have linked their mobile number or enabled Directory Discovery in Settings."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.heightIn(max = 320.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(combinedMatches, key = { it.first.userId }) { (profile, matchKind) ->
                    DirectoryPersonRow(
                        profile = profile,
                        matchedByPhone = matchKind == DirectoryMatchKind.PHONE_NUMBER,
                        onClick = { onSelectPeer(profile) }
                    )
                }
            }
        }
    }
}

@Composable
internal fun CreateGroupSheetContent(
    profiles: List<DirectoryProfile>,
    onCreate: (String, String, List<DirectoryProfile>) -> Unit
) {
    var groupName by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var memberQuery by remember { mutableStateOf("") }
    val selectedUids = remember { mutableStateListOf<String>() }
    val filteredProfiles = remember(profiles, memberQuery) {
        profiles.filter { matchDirectoryProfile(it, memberQuery) != DirectoryMatchKind.NONE }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Create Group",
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface
        )
        OutlinedTextField(
            value = groupName,
            onValueChange = { groupName = it.take(100) },
            label = { Text("Group Name") },
            singleLine = true,
            shape = RoundedCornerShape(20.dp),
            colors = glassTextFieldColors(),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("group_name_input")
        )
        OutlinedTextField(
            value = description,
            onValueChange = { description = it.take(300) },
            label = { Text("Description (optional)") },
            maxLines = 2,
            shape = RoundedCornerShape(20.dp),
            colors = glassTextFieldColors(),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("group_desc_input")
        )

        if (profiles.isNotEmpty()) {
            OutlinedTextField(
                value = memberQuery,
                onValueChange = { memberQuery = it },
                placeholder = { Text("Filter members by @username or mobile...") },
                leadingIcon = { Icon(Icons.Rounded.PersonSearch, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                colors = glassTextFieldColors(),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("group_member_search_input")
            )
            Text(
                text = "Add Members (${selectedUids.size} selected)",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            LazyColumn(
                modifier = Modifier.heightIn(max = 200.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(filteredProfiles, key = { it.userId }) { profile ->
                    val chosen = profile.userId in selectedUids
                    LiquidGlassSurface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .clickable {
                                if (chosen) selectedUids.remove(profile.userId) else selectedUids.add(profile.userId)
                            },
                        shape = RoundedCornerShape(18.dp),
                        accented = chosen,
                        contentPadding = PaddingValues(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            PostmanAvatar(
                                name = profile.displayName,
                                colorIndex = profile.avatarColor,
                                size = 40.dp,
                                photoUrl = profile.photoUrl
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = profile.displayName,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "@${profile.username}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (chosen) {
                                Box(
                                    modifier = Modifier
                                        .size(26.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primary),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = "Selected",
                                        tint = Color.White,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        LiquidGlassButton(
            onClick = {
                val chosenProfiles = profiles.filter { it.userId in selectedUids }
                onCreate(groupName.trim(), description.trim(), chosenProfiles)
            },
            enabled = groupName.trim().isNotEmpty(),
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .testTag("confirm_create_group_button"),
            style = LiquidButtonStyle.PRIMARY
        ) {
            Text("Create Encrypted Group")
        }
    }
}

@Composable
fun glassTextFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = MaterialTheme.colorScheme.primary,
    unfocusedBorderColor = LocalGlassTokens.current.borderTop.copy(alpha = 0.5f),
    focusedContainerColor = LocalGlassTokens.current.surfaceFill,
    unfocusedContainerColor = LocalGlassTokens.current.surfaceFill,
    focusedTextColor = MaterialTheme.colorScheme.onSurface,
    unfocusedTextColor = MaterialTheme.colorScheme.onSurface
)

fun formatShortTime(timestamp: Timestamp?): String {
    if (timestamp == null) return "now"
    val date = timestamp.toDate()
    val now = Date()
    val diffMs = now.time - date.time
    val dayMs = 24L * 60L * 60L * 1000L
    return if (diffMs < dayMs) {
        SimpleDateFormat("h:mm a", Locale.getDefault()).format(date)
    } else {
        SimpleDateFormat("MMM d", Locale.getDefault()).format(date)
    }
}
