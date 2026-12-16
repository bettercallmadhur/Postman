package com.example.ui.screens.call

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddIcCall
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CallMade
import androidx.compose.material.icons.rounded.CallMissed
import androidx.compose.material.icons.rounded.CallReceived
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PersonSearch
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.CallSession
import com.example.data.CallStatus
import com.example.data.CallType
import com.example.data.DirectoryMatchKind
import com.example.data.DirectoryProfile
import com.example.data.UiState
import com.example.data.matchDirectoryProfile
import com.example.ui.components.LiquidButtonStyle
import com.example.ui.components.LiquidGlassButton
import com.example.ui.components.LiquidGlassIconButton
import com.example.ui.components.LiquidGlassSurface
import com.example.ui.components.PostmanAvatar
import com.example.ui.screens.formatDuration
import com.example.ui.screens.formatShortTime
import com.example.ui.screens.glassTextFieldColors
import com.example.ui.theme.LiquidAmber
import com.example.ui.theme.LiquidEmerald
import com.example.ui.theme.LiquidRose
import com.example.ui.theme.LocalGlassTokens
import com.example.ui.theme.MonoFontFamily
import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.math.abs

enum class CallHistoryFilter(val label: String) {
    ALL("All"),
    MISSED("Missed"),
    VOICE("Voice"),
    VIDEO("Video")
}

fun isIncomingMissedCall(call: CallSession, currentUserId: String): Boolean {
    val status = call.resolvedStatus()
    return call.resolvedReceiverUid() == currentUserId && status == CallStatus.MISSED
}

fun isMissedOrDeclinedForDisplay(call: CallSession, currentUserId: String): Boolean {
    val status = call.resolvedStatus()
    return when {
        status == CallStatus.MISSED -> true
        status == CallStatus.REJECTED && call.resolvedCallerUid() == currentUserId -> true
        status == CallStatus.REJECTED && call.resolvedReceiverUid() == currentUserId -> true
        else -> false
    }
}

fun filterCallHistory(
    calls: List<CallSession>,
    filter: CallHistoryFilter,
    currentUserId: String
): List<CallSession> = when (filter) {
    CallHistoryFilter.ALL -> calls
    CallHistoryFilter.MISSED -> calls.filter { isIncomingMissedCall(it, currentUserId) || it.resolvedStatus() == CallStatus.MISSED }
    CallHistoryFilter.VOICE -> calls.filter { it.resolvedType() == CallType.VOICE }
    CallHistoryFilter.VIDEO -> calls.filter { it.resolvedType() == CallType.VIDEO }
}

fun countMissedCalls(calls: List<CallSession>, currentUserId: String): Int =
    calls.count { isIncomingMissedCall(it, currentUserId) }

fun countUnseenMissedCalls(
    calls: List<CallSession>,
    currentUserId: String,
    lastViewedAtMillis: Long
): Int = calls.count { call ->
    if (!isIncomingMissedCall(call, currentUserId)) return@count false
    val eventMillis = (call.endedAt ?: call.createdAt)?.toDate()?.time ?: 0L
    eventMillis > lastViewedAtMillis
}

fun formatCallHistoryDirectionAndStatus(call: CallSession, currentUserId: String): String {
    val isOutgoing = call.resolvedCallerUid() == currentUserId
    val typeLabel = if (call.resolvedType() == CallType.VIDEO) "Video" else "Voice"
    val status = call.resolvedStatus()
    return when (status) {
        CallStatus.MISSED -> if (isOutgoing) "Unanswered $typeLabel" else "Missed $typeLabel"
        CallStatus.REJECTED -> if (isOutgoing) "Declined $typeLabel" else "Declined Incoming"
        CallStatus.RINGING -> if (isOutgoing) "Ringing $typeLabel" else "Incoming $typeLabel"
        CallStatus.ACCEPTED -> "In $typeLabel Call"
        CallStatus.ENDED -> if (isOutgoing) "Outgoing $typeLabel" else "Incoming $typeLabel"
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CallHistoryScreen(
    currentUserId: String,
    callsState: UiState<List<CallSession>>,
    directoryProfiles: List<DirectoryProfile>,
    lastCallsViewedAtMillis: Long = 0L,
    onStartCall: (String, String, CallType) -> Unit,
    onDeleteCall: (String) -> Unit,
    onOpenChat: ((String) -> Unit)? = null
) {
    var showNewCallSheet by remember { mutableStateOf(false) }
    var selectedFilter by remember { mutableStateOf(CallHistoryFilter.ALL) }
    var detailCall by remember { mutableStateOf<CallSession?>(null) }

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
                    text = "Calls",
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onBackground
                )
                val subtitle = when (callsState) {
                    is UiState.Success -> {
                        val total = callsState.data.size
                        val missed = countMissedCalls(callsState.data, currentUserId)
                        if (total == 0) {
                            "Encrypted LiveKit voice & video"
                        } else if (missed > 0) {
                            "$total recent • $missed missed"
                        } else {
                            "$total recent calls"
                        }
                    }
                    else -> "Real-time signaling & call history"
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            LiquidGlassIconButton(
                onClick = { showNewCallSheet = true },
                icon = Icons.Rounded.AddIcCall,
                contentDescription = "New call",
                style = LiquidButtonStyle.PRIMARY,
                modifier = Modifier.testTag("new_call_button")
            )
        }

        Spacer(Modifier.height(12.dp))

        when (callsState) {
            is UiState.Loading -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
            }

            is UiState.Error -> {
                LiquidGlassSurface(modifier = Modifier.fillMaxWidth()) {
                    Text(callsState.message, color = MaterialTheme.colorScheme.error)
                }
            }

            is UiState.Success -> {
                val allCalls = callsState.data
                if (allCalls.isEmpty()) {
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
                                        imageVector = Icons.Rounded.Call,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(32.dp)
                                    )
                                }
                                Spacer(Modifier.height(16.dp))
                                Text(
                                    text = "No recent calls",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = "Place a voice or video call to any contact in the Postman directory with live ringing sync.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(Modifier.height(20.dp))
                                LiquidGlassButton(
                                    onClick = { showNewCallSheet = true },
                                    modifier = Modifier.fillMaxWidth(),
                                    style = LiquidButtonStyle.PRIMARY
                                ) {
                                    Text("Start a Call")
                                }
                            }
                        }
                    }
                } else {
                    val missedCount = remember(allCalls, currentUserId) {
                        countMissedCalls(allCalls, currentUserId)
                    }
                    val filteredCalls = remember(allCalls, selectedFilter, currentUserId) {
                        filterCallHistory(allCalls, selectedFilter, currentUserId)
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CallHistoryFilter.entries.forEach { filter ->
                            val selected = selectedFilter == filter
                            val countBadge = when (filter) {
                                CallHistoryFilter.MISSED -> missedCount
                                else -> 0
                            }
                            CallFilterChip(
                                label = if (countBadge > 0) "${filter.label} ($countBadge)" else filter.label,
                                selected = selected,
                                alertTone = filter == CallHistoryFilter.MISSED && missedCount > 0,
                                onClick = { selectedFilter = filter },
                                modifier = Modifier.testTag("call_filter_${filter.name.lowercase()}")
                            )
                        }
                    }

                    Spacer(Modifier.height(12.dp))

                    if (filteredCalls.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(bottom = 110.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            LiquidGlassSurface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(24.dp),
                                contentPadding = PaddingValues(22.dp)
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = when (selectedFilter) {
                                            CallHistoryFilter.MISSED -> "No missed calls"
                                            CallHistoryFilter.VOICE -> "No voice calls yet"
                                            CallHistoryFilter.VIDEO -> "No video calls yet"
                                            CallHistoryFilter.ALL -> "No recent calls"
                                        },
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = "Try switching filters or starting a new call.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    } else {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            contentPadding = PaddingValues(bottom = 112.dp)
                        ) {
                            items(filteredCalls, key = { it.resolvedCallId() }) { call ->
                                val isOutgoing = call.resolvedCallerUid() == currentUserId
                                val peerName = call.peerName(currentUserId)
                                val peerId = call.peerId(currentUserId)
                                val status = call.resolvedStatus()
                                val isMissed = isMissedOrDeclinedForDisplay(call, currentUserId)
                                val eventMillis = (call.endedAt ?: call.createdAt)?.toDate()?.time ?: 0L
                                val isUnseenMissed = isIncomingMissedCall(call, currentUserId) &&
                                    eventMillis > lastCallsViewedAtMillis
                                val peerProfile = directoryProfiles.firstOrNull { it.userId == peerId }

                                LiquidGlassSurface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(22.dp))
                                        .clickable { detailCall = call }
                                        .testTag("call_history_item_${call.resolvedCallId()}"),
                                    shape = RoundedCornerShape(22.dp),
                                    contentPadding = PaddingValues(14.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        PostmanAvatar(
                                            name = peerName,
                                            colorIndex = abs(peerId.hashCode() % 6).toLong(),
                                            size = 46.dp,
                                            photoUrl = peerProfile?.photoUrl,
                                            online = peerProfile?.online ?: false
                                        )
                                        Spacer(Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(
                                                    text = peerName,
                                                    style = MaterialTheme.typography.titleMedium,
                                                    color = if (isMissed) LiquidRose else MaterialTheme.colorScheme.onSurface
                                                )
                                                if (isUnseenMissed) {
                                                    Spacer(Modifier.width(6.dp))
                                                    Box(
                                                        modifier = Modifier
                                                            .size(8.dp)
                                                            .clip(CircleShape)
                                                            .background(LiquidRose)
                                                    )
                                                }
                                            }
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Icon(
                                                    imageVector = when {
                                                        isMissed -> Icons.Rounded.CallMissed
                                                        isOutgoing -> Icons.Rounded.CallMade
                                                        else -> Icons.Rounded.CallReceived
                                                    },
                                                    contentDescription = null,
                                                    tint = when {
                                                        isMissed -> LiquidRose
                                                        status == CallStatus.RINGING -> LiquidAmber
                                                        else -> LiquidEmerald
                                                    },
                                                    modifier = Modifier.size(14.dp)
                                                )
                                                val durSec = call.resolvedDurationSeconds()
                                                val durLabel = if (durSec > 0) " • ${formatDuration(durSec)}" else ""
                                                val dirLabel = formatCallHistoryDirectionAndStatus(call, currentUserId)
                                                Text(
                                                    text = "$dirLabel$durLabel • ${formatShortTime(call.createdAt)}",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                        LiquidGlassIconButton(
                                            onClick = { onStartCall(peerId, peerName, call.resolvedType()) },
                                            icon = if (call.resolvedType() == CallType.VIDEO) Icons.Rounded.Videocam else Icons.Rounded.Call,
                                            contentDescription = "Redial $peerName",
                                            style = LiquidButtonStyle.EMERALD,
                                            size = 40.dp,
                                            iconSize = 18.dp
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        LiquidGlassIconButton(
                                            onClick = { onDeleteCall(call.resolvedCallId()) },
                                            icon = Icons.Rounded.DeleteOutline,
                                            contentDescription = "Delete call log",
                                            size = 40.dp,
                                            iconSize = 18.dp,
                                            enabled = !call.isActive()
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    detailCall?.let { selectedCall ->
        val peerName = selectedCall.peerName(currentUserId)
        val peerId = selectedCall.peerId(currentUserId)
        val peerPhoto = directoryProfiles.firstOrNull { it.userId == peerId }?.photoUrl
        val dateText = remember(selectedCall.createdAt) {
            val d = selectedCall.createdAt?.toDate()
            if (d != null) SimpleDateFormat("MMM d, yyyy • h:mm a", Locale.getDefault()).format(d) else "Just now"
        }

        ModalBottomSheet(
            onDismissRequest = { detailCall = null },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PostmanAvatar(
                        name = peerName,
                        colorIndex = abs(peerId.hashCode() % 6).toLong(),
                        size = 54.dp,
                        photoUrl = peerPhoto
                    )
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = peerName,
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold)
                        )
                        Text(
                            text = formatCallHistoryDirectionAndStatus(selectedCall, currentUserId),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                LiquidGlassSurface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    contentPadding = PaddingValues(14.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        CallDetailRow("Time", dateText)
                        CallDetailRow(
                            "Status",
                            selectedCall.resolvedStatus().name.lowercase().replaceFirstChar { it.uppercase() }
                        )
                        val dur = selectedCall.resolvedDurationSeconds()
                        CallDetailRow("Duration", if (dur > 0L) formatDuration(dur) else "—")
                        if (!selectedCall.endReason.isNullOrBlank()) {
                            CallDetailRow("Reason", selectedCall.endReason.orEmpty())
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = null,
                                tint = LiquidEmerald,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "LiveKit Encrypted Media Room",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    LiquidGlassButton(
                        onClick = {
                            detailCall = null
                            onStartCall(peerId, peerName, CallType.VOICE)
                        },
                        modifier = Modifier.weight(1f),
                        style = LiquidButtonStyle.EMERALD
                    ) {
                        Icon(Icons.Rounded.Call, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Voice")
                    }
                    LiquidGlassButton(
                        onClick = {
                            detailCall = null
                            onStartCall(peerId, peerName, CallType.VIDEO)
                        },
                        modifier = Modifier.weight(1f),
                        style = LiquidButtonStyle.PRIMARY
                    ) {
                        Icon(Icons.Rounded.Videocam, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Video")
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (onOpenChat != null) {
                        LiquidGlassButton(
                            onClick = {
                                detailCall = null
                                onOpenChat(peerId)
                            },
                            modifier = Modifier.weight(1f),
                            style = LiquidButtonStyle.GLASS
                        ) {
                            Icon(Icons.Rounded.ChatBubbleOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Message")
                        }
                    }
                    LiquidGlassButton(
                        onClick = {
                            val idToDelete = selectedCall.resolvedCallId()
                            detailCall = null
                            onDeleteCall(idToDelete)
                        },
                        enabled = !selectedCall.isActive(),
                        modifier = Modifier.weight(1f),
                        style = LiquidButtonStyle.DESTRUCTIVE
                    ) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Delete")
                    }
                }
            }
        }
    }

    if (showNewCallSheet) {
        var callSearchQuery by remember { mutableStateOf("") }
        val contacts = remember(directoryProfiles, currentUserId, callSearchQuery) {
            directoryProfiles.filter {
                it.userId != currentUserId && matchDirectoryProfile(it, callSearchQuery) != DirectoryMatchKind.NONE
            }
        }
        ModalBottomSheet(
            onDismissRequest = { showNewCallSheet = false },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Place a Call", style = MaterialTheme.typography.headlineSmall)
                OutlinedTextField(
                    value = callSearchQuery,
                    onValueChange = { callSearchQuery = it },
                    placeholder = { Text("Search by @username, name, or mobile") },
                    leadingIcon = { Icon(Icons.Rounded.PersonSearch, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(20.dp),
                    colors = glassTextFieldColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("call_directory_search_input")
                )
                if (contacts.isEmpty()) {
                    LiquidGlassSurface(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = if (callSearchQuery.isBlank()) {
                                "No other contacts in the directory yet. Sign in from a second Google account to test live incoming/outgoing call signaling."
                            } else {
                                "No matching contact found for \"$callSearchQuery\"."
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
                        items(contacts, key = { it.userId }) { contact ->
                            LiquidGlassSurface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(18.dp),
                                contentPadding = PaddingValues(12.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    PostmanAvatar(
                                        name = contact.displayName,
                                        colorIndex = contact.avatarColor,
                                        size = 42.dp,
                                        photoUrl = contact.photoUrl,
                                        online = contact.online
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(contact.displayName, style = MaterialTheme.typography.titleMedium)
                                        Text("@${contact.username}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    LiquidGlassIconButton(
                                        onClick = {
                                            showNewCallSheet = false
                                            onStartCall(contact.userId, contact.displayName, CallType.VOICE)
                                        },
                                        icon = Icons.Rounded.Call,
                                        contentDescription = "Voice call ${contact.displayName}",
                                        style = LiquidButtonStyle.EMERALD,
                                        size = 42.dp,
                                        iconSize = 18.dp
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    LiquidGlassIconButton(
                                        onClick = {
                                            showNewCallSheet = false
                                            onStartCall(contact.userId, contact.displayName, CallType.VIDEO)
                                        },
                                        icon = Icons.Rounded.Videocam,
                                        contentDescription = "Video call ${contact.displayName}",
                                        style = LiquidButtonStyle.PRIMARY,
                                        size = 42.dp,
                                        iconSize = 18.dp
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CallFilterChip(
    label: String,
    selected: Boolean,
    alertTone: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val glass = LocalGlassTokens.current
    val borderColor = when {
        selected -> MaterialTheme.colorScheme.primary
        alertTone -> LiquidRose.copy(alpha = 0.5f)
        else -> glass.borderTop
    }
    val fillColor = when {
        selected -> MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
        alertTone -> LiquidRose.copy(alpha = 0.14f)
        else -> glass.surfaceFill
    }
    val textColor = when {
        selected -> MaterialTheme.colorScheme.primary
        alertTone -> LiquidRose
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Box(
        modifier = modifier
            .heightIn(min = 38.dp)
            .clip(RoundedCornerShape(50))
            .background(fillColor)
            .border(1.dp, borderColor, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
            ),
            color = textColor
        )
    }
}

@Composable
private fun CallDetailRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = MonoFontFamily),
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
