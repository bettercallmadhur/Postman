package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

enum class ConversationType {
    DIRECT, GROUP;

    companion object {
        fun fromRaw(raw: String?): ConversationType =
            entries.firstOrNull { it.name == raw } ?: DIRECT
    }
}

enum class MessageType {
    TEXT, IMAGE, VOICE, DOCUMENT, SYSTEM;

    companion object {
        fun fromRaw(raw: String?): MessageType =
            entries.firstOrNull { it.name == raw } ?: TEXT
    }
}

enum class StatusAudience {
    PUBLIC, PRIVATE;

    companion object {
        fun fromRaw(raw: String?): StatusAudience =
            entries.firstOrNull { it.name == raw } ?: PUBLIC
    }
}

enum class CallType {
    VOICE, VIDEO;

    companion object {
        fun fromRaw(raw: String?): CallType =
            entries.firstOrNull { it.name == raw } ?: VOICE
    }
}

enum class CallStatus {
    RINGING, ACCEPTED, REJECTED, ENDED, MISSED;

    companion object {
        fun fromRaw(raw: String?): CallStatus = when (raw?.trim()?.lowercase()) {
            "ringing" -> RINGING
            "accepted", "connected" -> ACCEPTED
            "rejected", "declined" -> REJECTED
            "missed" -> MISSED
            "ended" -> ENDED
            else -> ENDED
        }
    }
}

@Keep
@IgnoreExtraProperties
data class UserAccount(
    @DocumentId val id: String = "",
    val userId: String = "",
    val email: String = "",
    val phoneNumber: String? = null,
    val phoneVerified: Boolean = false,
    val displayName: String = "",
    val username: String = "",
    val about: String = "Available on Postman",
    val avatarColor: Long = 0L,
    val photoUrl: String? = null,
    val readReceiptsEnabled: Boolean = true,
    val showOnlineStatus: Boolean = true,
    val discoverable: Boolean = true,
    val notificationsEnabled: Boolean = true,
    val blockedUserIds: List<String> = emptyList(),
    val publicKeyFingerprint: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class DirectoryProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val username: String = "",
    val about: String = "Available on Postman",
    val avatarColor: Long = 0L,
    val photoUrl: String? = null,
    val phoneLookupHashes: List<String> = emptyList(),
    val discoverable: Boolean = true,
    val online: Boolean = false,
    val publicKeyFingerprint: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class LinkedDevice(
    @DocumentId val id: String = "",
    val deviceName: String = "",
    val platform: String = "Android",
    val publicKeyFingerprint: String = "",
    val active: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Conversation(
    @DocumentId val id: String = "",
    val type: String = ConversationType.DIRECT.name,
    val title: String = "",
    val description: String = "",
    val memberUids: List<String> = emptyList(),
    val adminUids: List<String> = emptyList(),
    val participantNames: Map<String, String> = emptyMap(),
    val participantColors: Map<String, Long> = emptyMap(),
    val lastMessageText: String = "",
    val lastMessageSenderId: String = "",
    val lastMessageType: String = MessageType.TEXT.name,
    val typingUids: List<String> = emptyList(),
    val pinnedMessageId: String? = null,
    val encrypted: Boolean = true,
    val createdBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun resolvedType(): ConversationType = ConversationType.fromRaw(type)

    fun displayTitle(currentUid: String): String {
        if (resolvedType() == ConversationType.GROUP) {
            return title.ifBlank { "Untitled Group" }
        }
        val otherUid = memberUids.firstOrNull { it != currentUid }
        return if (otherUid != null) {
            participantNames[otherUid]?.ifBlank { "Postman User" } ?: "Postman User"
        } else {
            participantNames[currentUid]?.ifBlank { "Saved Messages" } ?: "Saved Messages"
        }
    }

    fun peerUid(currentUid: String): String? = memberUids.firstOrNull { it != currentUid }

    fun displayAvatarColor(currentUid: String): Long {
        val targetUid = if (resolvedType() == ConversationType.DIRECT) {
            peerUid(currentUid) ?: currentUid
        } else {
            createdBy
        }
        return participantColors[targetUid] ?: 0L
    }
}

@Keep
@IgnoreExtraProperties
data class ChatMessage(
    @DocumentId val id: String = "",
    val conversationId: String = "",
    val senderId: String = "",
    val senderName: String = "",
    val memberUids: List<String> = emptyList(),
    val text: String = "",
    val messageType: String = MessageType.TEXT.name,
    val mediaLabel: String? = null,
    val mediaUri: String? = null,
    val voiceDurationSec: Long = 0L,
    val replyToMessageId: String? = null,
    val replyToPreview: String? = null,
    val replyToSender: String? = null,
    val reactions: Map<String, String> = emptyMap(),
    val readByUids: List<String> = emptyList(),
    val starredByUids: List<String> = emptyList(),
    val edited: Boolean = false,
    val deleted: Boolean = false,
    val clientMessageId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun resolvedType(): MessageType = MessageType.fromRaw(messageType)
}

@Keep
@IgnoreExtraProperties
data class StatusUpdate(
    @DocumentId val id: String = "",
    val authorId: String = "",
    val authorName: String = "",
    val authorAvatarColor: Long = 0L,
    val text: String = "",
    val backgroundPreset: Long = 0L,
    val audience: String = StatusAudience.PUBLIC.name,
    val viewerUids: List<String> = emptyList(),
    val reactions: Map<String, String> = emptyMap(),
    val expiresAtMillis: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun resolvedAudience(): StatusAudience = StatusAudience.fromRaw(audience)
    fun activeAt(nowMillis: Long = System.currentTimeMillis()): Boolean = expiresAtMillis > nowMillis
}

@Keep
@IgnoreExtraProperties
data class FcmDeviceToken(
    @DocumentId val id: String = "",
    val token: String = "",
    val deviceId: String = "",
    val platform: String = "Android",
    val active: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CallSession(
    @DocumentId val id: String = "",
    val callId: String = "",
    val callerUid: String = "",
    val receiverUid: String = "",
    val callerId: String = "",
    val callerName: String = "",
    val calleeId: String = "",
    val receiverName: String = "",
    val calleeName: String = "",
    val participantUids: List<String> = emptyList(),
    val conversationId: String = "",
    val roomName: String = "",
    val callType: String = CallType.VOICE.name,
    val status: String = "ringing",
    @ServerTimestamp val createdAt: Timestamp? = null,
    val acceptedAt: Timestamp? = null,
    val endedAt: Timestamp? = null,
    val endedBy: String? = null,
    val duration: Long = 0L,
    val durationSeconds: Long = 0L,
    val endReason: String? = null,
    val expiresAtMillis: Long = 0L,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun resolvedCallId(): String = callId.ifBlank { id }
    fun resolvedCallerUid(): String = callerUid.ifBlank { callerId }
    fun resolvedReceiverUid(): String = receiverUid.ifBlank { calleeId }
    fun resolvedReceiverName(): String = receiverName.ifBlank { calleeName }
    fun resolvedDurationSeconds(): Long = if (duration > 0L) duration else durationSeconds
    fun resolvedType(): CallType = CallType.fromRaw(callType)
    fun resolvedStatus(): CallStatus = CallStatus.fromRaw(status)

    fun isActive(): Boolean {
        val s = resolvedStatus()
        return s == CallStatus.RINGING || s == CallStatus.ACCEPTED
    }

    fun peerName(currentUid: String): String =
        if (resolvedCallerUid() == currentUid) {
            resolvedReceiverName().ifBlank { "Postman User" }
        } else {
            callerName.ifBlank { "Postman User" }
        }

    fun peerId(currentUid: String): String =
        if (resolvedCallerUid() == currentUid) resolvedReceiverUid() else resolvedCallerUid()
}
