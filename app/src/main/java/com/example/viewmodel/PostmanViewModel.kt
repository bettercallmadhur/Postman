package com.example.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.call.CallE2eeKeyManager
import com.example.call.LiveKitCallManager
import com.example.call.LiveKitCallUiState
import com.example.data.CallSession
import com.example.data.CallStatus
import com.example.data.CallType
import com.example.data.ChatMessage
import com.example.data.Conversation
import com.example.data.ConversationType
import com.example.data.DeviceKeyManager
import com.example.data.DirectoryProfile
import com.example.data.LinkedDevice
import com.example.data.MessageType
import com.example.data.PostmanRepository
import com.example.data.StatusAudience
import com.example.data.StatusUpdate
import com.example.data.UiState
import com.example.data.UserAccount
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.messaging.FirebaseMessaging
import io.livekit.android.room.Room
import io.livekit.android.room.track.VideoTrack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class PostmanViewModel(
    private val repository: PostmanRepository,
    val currentUserId: String,
    private val initialPhoneNumber: String? = null,
    private val callManager: LiveKitCallManager? = null,
    private val e2eeKeyManager: CallE2eeKeyManager? = null
) : ViewModel() {

    private fun <T> Flow<T>.toUiStateFlow(tag: String, fallbackError: String): StateFlow<UiState<T>> =
        this.map<T, UiState<T>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Stream error [$tag]", rootError)
                emit(UiState.Error(rootError.message ?: fallbackError))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = UiState.Loading
            )

    val userAccountState: StateFlow<UiState<UserAccount?>> =
        repository.observeUserAccount(currentUserId)
            .toUiStateFlow("userAccount", "Unable to load profile")

    val directoryState: StateFlow<UiState<List<DirectoryProfile>>> =
        repository.observeDirectory()
            .toUiStateFlow("directory", "Unable to load directory")

    val conversationsState: StateFlow<UiState<List<Conversation>>> =
        repository.observeConversations(currentUserId)
            .toUiStateFlow("conversations", "Unable to load conversations")

    val statusesState: StateFlow<UiState<List<StatusUpdate>>> =
        repository.observeStatusFeed(currentUserId)
            .toUiStateFlow("statuses", "Unable to load status updates")

    val callsState: StateFlow<UiState<List<CallSession>>> =
        repository.observeCalls(currentUserId)
            .toUiStateFlow("calls", "Unable to load call history")

    val linkedDevicesState: StateFlow<UiState<List<LinkedDevice>>> =
        repository.observeLinkedDevices(currentUserId)
            .toUiStateFlow("devices", "Unable to load linked devices")

    private val _activeConversationId = MutableStateFlow<String?>(null)
    val activeConversationId: StateFlow<String?> = _activeConversationId.asStateFlow()

    val messagesState: StateFlow<UiState<List<ChatMessage>>> =
        _activeConversationId.flatMapLatest { convId ->
            if (convId.isNullOrBlank()) {
                flowOf<UiState<List<ChatMessage>>>(UiState.Success(emptyList()))
            } else {
                repository.observeMessages(convId, currentUserId)
                    .map<List<ChatMessage>, UiState<List<ChatMessage>>> { UiState.Success(it) }
                    .catch { error ->
                        val firestoreError = generateSequence(error) { it.cause }
                            .filterIsInstance<FirebaseFirestoreException>()
                            .firstOrNull()
                        if (firestoreError == null && error is CancellationException) throw error
                        val rootError = firestoreError ?: error
                        Log.w(TAG, "Messages stream error", rootError)
                        emit(UiState.Error(rootError.message ?: "Unable to load messages"))
                    }
            }
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    private val _activeCallId = MutableStateFlow<String?>(null)
    val activeCallId: StateFlow<String?> = _activeCallId.asStateFlow()

    val callMediaState: StateFlow<LiveKitCallUiState> =
        callManager?.uiState ?: MutableStateFlow(LiveKitCallUiState()).asStateFlow()

    val localVideoTrack: StateFlow<VideoTrack?> =
        callManager?.localVideoTrack ?: MutableStateFlow<VideoTrack?>(null).asStateFlow()

    val remoteVideoTrack: StateFlow<VideoTrack?> =
        callManager?.remoteVideoTrack ?: MutableStateFlow<VideoTrack?>(null).asStateFlow()

    val liveKitRoom: Room?
        get() = callManager?.currentRoom

    private var mediaAttemptedCallId: String? = null
    private var missedTimeoutJob: Job? = null
    private var missedTimeoutCallId: String? = null
    private val localDeviceFingerprint: String by lazy {
        DeviceKeyManager.getOrCreateDeviceFingerprint(currentUserId)
    }

    private val _feedbackMessage = MutableStateFlow<String?>(null)
    val feedbackMessage: StateFlow<String?> = _feedbackMessage.asStateFlow()

    private val _isUpdatingPhoto = MutableStateFlow(false)
    val isUpdatingPhoto: StateFlow<Boolean> = _isUpdatingPhoto.asStateFlow()

    init {
        val currentUser = Firebase.auth.currentUser
        if (currentUser != null && currentUser.uid == currentUserId) {
            viewModelScope.launch {
                repository.ensureUserInitialized(currentUser, initialPhoneNumber).onFailure { err ->
                    _feedbackMessage.value = err.localizedMessage ?: "Account sync failed"
                }
            }
            refreshAndSyncFcmToken()
        }
        observeCallLifecycle()
    }

    private fun refreshAndSyncFcmToken() {
        try {
            FirebaseMessaging.getInstance().token
                .addOnSuccessListener { token ->
                    if (!token.isNullOrBlank()) {
                        syncFcmToken(token)
                    }
                }
                .addOnFailureListener { err ->
                    Log.w(TAG, "Unable to fetch FCM token", err)
                }
        } catch (e: Exception) {
            Log.w(TAG, "FCM token retrieval unavailable", e)
        }
    }

    private fun observeCallLifecycle() {
        viewModelScope.launch {
            callsState.collect { state ->
                val calls = (state as? UiState.Success)?.data ?: return@collect
                val explicitId = _activeCallId.value

                if (explicitId != null) {
                    val tracked = calls.firstOrNull { it.resolvedCallId() == explicitId }
                    if (tracked != null && !tracked.isActive()) {
                        val status = tracked.resolvedStatus()
                        if (tracked.endedBy != currentUserId) {
                            when (status) {
                                CallStatus.REJECTED -> _feedbackMessage.value = "Call declined"
                                CallStatus.MISSED -> _feedbackMessage.value = "Missed call"
                                CallStatus.ENDED -> _feedbackMessage.value = "Call ended"
                                else -> Unit
                            }
                        }
                        cleanupCallMediaState(tracked.resolvedCallId())
                        _activeCallId.value = null
                    }
                }

                val liveCall = calls.firstOrNull { call ->
                    val cid = call.resolvedCallId()
                    call.isActive() && (
                        cid == _activeCallId.value ||
                            (call.resolvedReceiverUid() == currentUserId && call.resolvedStatus() == CallStatus.RINGING) ||
                            call.resolvedStatus() == CallStatus.ACCEPTED
                        )
                }

                if (liveCall == null) {
                    cancelMissedTimeout()
                    if (mediaAttemptedCallId != null && _activeCallId.value == null) {
                        cleanupCallMediaState()
                    }
                    return@collect
                }

                val liveCallId = liveCall.resolvedCallId()
                if (_activeCallId.value == null) {
                    _activeCallId.value = liveCallId
                }

                // Publish ephemeral ECDH P-256 public key early during ringing/accepted states
                if (e2eeKeyManager != null) {
                    viewModelScope.launch {
                        e2eeKeyManager.ensureLocalKeyPublished(
                            callId = liveCallId,
                            localUid = currentUserId,
                            deviceFingerprint = localDeviceFingerprint
                        )
                    }
                }

                when (liveCall.resolvedStatus()) {
                    CallStatus.ACCEPTED -> {
                        cancelMissedTimeout()
                        if (mediaAttemptedCallId != liveCallId) {
                            connectCallMedia(liveCall)
                        }
                    }

                    CallStatus.RINGING -> {
                        scheduleMissedTimeoutIfNeeded(liveCall)
                    }

                    else -> Unit
                }
            }
        }
    }

    private fun scheduleMissedTimeoutIfNeeded(call: CallSession) {
        val callId = call.resolvedCallId()
        if (missedTimeoutCallId == callId && missedTimeoutJob?.isActive == true) return
        cancelMissedTimeout()
        missedTimeoutCallId = callId
        val now = System.currentTimeMillis()
        val delayMillis = if (call.expiresAtMillis > 0L) {
            (call.expiresAtMillis - now).coerceIn(2_000L, 65_000L)
        } else {
            DEFAULT_RINGING_TIMEOUT_MILLIS
        }
        missedTimeoutJob = viewModelScope.launch {
            delay(delayMillis)
            val currentCalls = (callsState.value as? UiState.Success)?.data.orEmpty()
            val latest = currentCalls.firstOrNull { it.resolvedCallId() == callId }
            if (latest == null || latest.resolvedStatus() == CallStatus.RINGING) {
                repository.handleMissedCall(callId)
            }
        }
    }

    private fun cancelMissedTimeout() {
        missedTimeoutJob?.cancel()
        missedTimeoutJob = null
        missedTimeoutCallId = null
    }

    private fun cleanupCallMediaState(endedCallId: String? = null) {
        cancelMissedTimeout()
        val idToCleanup = endedCallId ?: mediaAttemptedCallId
        mediaAttemptedCallId = null
        callManager?.disconnect()
        if (!idToCleanup.isNullOrBlank() && e2eeKeyManager != null) {
            viewModelScope.launch {
                e2eeKeyManager.cleanupCallKeys(idToCleanup, currentUserId)
            }
        }
    }

    fun clearFeedback() {
        _feedbackMessage.value = null
    }

    fun showFeedback(message: String) {
        _feedbackMessage.value = message
    }

    fun openConversation(conversationId: String?) {
        _activeConversationId.value = conversationId
    }

    fun openOrCreateDirectChat(peer: DirectoryProfile) {
        val existing = (conversationsState.value as? UiState.Success)?.data.orEmpty()
        val match = existing.firstOrNull { conv ->
            conv.resolvedType() == ConversationType.DIRECT &&
                if (peer.userId == currentUserId) {
                    conv.memberUids == listOf(currentUserId)
                } else {
                    conv.memberUids.containsAll(listOf(currentUserId, peer.userId)) && conv.memberUids.size == 2
                }
        }
        if (match != null) {
            _activeConversationId.value = match.id
            return
        }
        val account = currentAccountOrFallback()
        viewModelScope.launch {
            repository.createDirectConversation(account, peer)
                .onSuccess { convId -> _activeConversationId.value = convId }
                .onFailure { err -> _feedbackMessage.value = err.localizedMessage ?: "Could not start chat" }
        }
    }

    fun openSavedMessages() {
        val account = currentAccountOrFallback()
        val selfProfile = DirectoryProfile(
            id = currentUserId,
            userId = currentUserId,
            displayName = account.displayName.ifBlank { "Saved Messages" },
            username = account.username,
            avatarColor = account.avatarColor,
            discoverable = account.discoverable,
            online = true,
            publicKeyFingerprint = account.publicKeyFingerprint
        )
        openOrCreateDirectChat(selfProfile)
    }

    fun createGroup(title: String, description: String, members: List<DirectoryProfile>) {
        val account = currentAccountOrFallback()
        viewModelScope.launch {
            repository.createGroupConversation(account, title, description, members)
                .onSuccess { convId ->
                    _activeConversationId.value = convId
                    _feedbackMessage.value = "Group \"$title\" created"
                }
                .onFailure { err ->
                    _feedbackMessage.value = err.localizedMessage ?: "Could not create group"
                }
        }
    }

    fun updateGroupInfo(conversationId: String, title: String, description: String) {
        viewModelScope.launch {
            repository.updateGroupInfo(conversationId, title, description)
                .onSuccess { _feedbackMessage.value = "Group details updated" }
                .onFailure { _feedbackMessage.value = it.localizedMessage ?: "Update failed" }
        }
    }

    fun addGroupMember(conversation: Conversation, peer: DirectoryProfile) {
        viewModelScope.launch {
            repository.addGroupMember(conversation, peer)
                .onSuccess { _feedbackMessage.value = "${peer.displayName} added to group" }
                .onFailure { _feedbackMessage.value = it.localizedMessage ?: "Could not add member" }
        }
    }

    fun removeGroupMember(conversation: Conversation, targetUid: String) {
        viewModelScope.launch {
            repository.removeGroupMember(conversation, targetUid)
                .onSuccess { _feedbackMessage.value = "Member removed" }
                .onFailure { _feedbackMessage.value = it.localizedMessage ?: "Could not remove member" }
        }
    }

    fun leaveGroup(conversation: Conversation) {
        viewModelScope.launch {
            repository.leaveGroup(conversation)
                .onSuccess {
                    if (_activeConversationId.value == conversation.id) {
                        _activeConversationId.value = null
                    }
                    _feedbackMessage.value = "Left ${conversation.title}"
                }
                .onFailure { _feedbackMessage.value = it.localizedMessage ?: "Could not leave group" }
        }
    }

    fun sendMessage(
        conversation: Conversation,
        text: String,
        messageType: MessageType = MessageType.TEXT,
        mediaLabel: String? = null,
        mediaUri: String? = null,
        voiceDurationSec: Long = 0L,
        replyTo: ChatMessage? = null
    ) {
        val senderName = currentAccountOrFallback().displayName.ifBlank { "Postman User" }
        viewModelScope.launch {
            repository.sendMessage(
                conversation = conversation,
                senderName = senderName,
                text = text,
                messageType = messageType,
                mediaLabel = mediaLabel,
                mediaUri = mediaUri,
                voiceDurationSec = voiceDurationSec,
                replyTo = replyTo
            ).onFailure { err ->
                _feedbackMessage.value = err.localizedMessage ?: "Message failed to send"
            }
        }
    }

    fun editMessage(conversationId: String, messageId: String, newText: String) {
        viewModelScope.launch {
            repository.editMessage(conversationId, messageId, newText)
                .onFailure { _feedbackMessage.value = it.localizedMessage ?: "Could not edit message" }
        }
    }

    fun deleteMessage(conversationId: String, messageId: String) {
        viewModelScope.launch {
            repository.softDeleteMessage(conversationId, messageId)
                .onFailure { _feedbackMessage.value = it.localizedMessage ?: "Could not delete message" }
        }
    }

    fun toggleReaction(conversationId: String, message: ChatMessage, emoji: String) {
        viewModelScope.launch {
            repository.toggleReaction(conversationId, message, emoji)
        }
    }

    fun toggleStarMessage(conversationId: String, message: ChatMessage) {
        viewModelScope.launch {
            repository.toggleStarMessage(conversationId, message)
        }
    }

    fun pinMessage(conversationId: String, messageId: String?) {
        viewModelScope.launch {
            repository.pinMessage(conversationId, messageId)
                .onSuccess {
                    _feedbackMessage.value = if (messageId == null) "Message unpinned" else "Message pinned"
                }
        }
    }

    fun markMessageRead(conversationId: String, message: ChatMessage) {
        val readReceipts = (userAccountState.value as? UiState.Success)?.data?.readReceiptsEnabled ?: true
        if (!readReceipts) return
        viewModelScope.launch {
            repository.markMessageRead(conversationId, message)
        }
    }

    fun setTyping(conversation: Conversation, typing: Boolean) {
        viewModelScope.launch {
            repository.setTyping(conversation, typing)
        }
    }

    // --- STATUS UPDATES ---

    fun createStatus(text: String, backgroundPreset: Long, audience: StatusAudience) {
        val account = currentAccountOrFallback()
        viewModelScope.launch {
            repository.createStatus(
                authorName = account.displayName.ifBlank { "Postman User" },
                avatarColor = account.avatarColor,
                text = text,
                backgroundPreset = backgroundPreset,
                audience = audience
            ).onSuccess {
                _feedbackMessage.value = "Status published for 24h"
            }.onFailure {
                _feedbackMessage.value = it.localizedMessage ?: "Failed to post status"
            }
        }
    }

    fun recordStatusView(status: StatusUpdate) {
        viewModelScope.launch { repository.recordStatusView(status) }
    }

    fun reactToStatus(status: StatusUpdate, emoji: String) {
        viewModelScope.launch { repository.reactToStatus(status, emoji) }
    }

    fun deleteStatus(statusId: String) {
        viewModelScope.launch {
            repository.deleteStatus(statusId)
                .onSuccess { _feedbackMessage.value = "Status deleted" }
        }
    }

    // --- CALLS ---

    fun startCall(
        calleeId: String,
        calleeName: String,
        callType: CallType,
        conversationId: String? = null
    ) {
        if (calleeId == currentUserId) {
            _feedbackMessage.value = "You cannot call yourself"
            return
        }
        viewModelScope.launch {
            val resolvedConvId = if (!conversationId.isNullOrBlank()) {
                conversationId
            } else {
                val existing = (conversationsState.value as? UiState.Success)?.data.orEmpty()
                    .firstOrNull { conv ->
                        conv.resolvedType() == ConversationType.DIRECT &&
                            conv.memberUids.size == 2 &&
                            conv.memberUids.containsAll(listOf(currentUserId, calleeId))
                    }
                if (existing != null) {
                    existing.id
                } else {
                    val peerColor = (directoryState.value as? UiState.Success)?.data.orEmpty()
                        .firstOrNull { it.userId == calleeId }?.avatarColor ?: 0L
                    repository.ensureDirectConversationId(
                        currentUser = currentAccountOrFallback(),
                        peerUid = calleeId,
                        peerDisplayName = calleeName,
                        peerAvatarColor = peerColor
                    ).getOrElse { err ->
                        _feedbackMessage.value = err.localizedMessage ?: "Could not prepare conversation for call"
                        return@launch
                    }
                }
            }

            repository.startCall(
                receiverUid = calleeId,
                conversationId = resolvedConvId,
                callType = callType
            ).onSuccess { started ->
                _activeCallId.value = started.callId
            }.onFailure { err ->
                _feedbackMessage.value = err.localizedMessage ?: "Could not start call"
            }
        }
    }

    fun acceptCall(callId: String) {
        _activeCallId.value = callId
        viewModelScope.launch {
            repository.acceptCall(callId)
                .onSuccess { accepted ->
                    val existing = (callsState.value as? UiState.Success)?.data.orEmpty()
                        .firstOrNull { it.resolvedCallId() == callId }
                    if (existing != null && mediaAttemptedCallId != callId) {
                        connectCallMedia(existing.copy(status = CallStatus.ACCEPTED.name.lowercase()))
                    } else if (existing == null && mediaAttemptedCallId != callId) {
                        connectCallMedia(
                            CallSession(
                                id = callId,
                                callId = callId,
                                roomName = accepted.roomName,
                                callType = CallType.VOICE.name,
                                status = CallStatus.ACCEPTED.name.lowercase()
                            )
                        )
                    }
                }
                .onFailure { err ->
                    _feedbackMessage.value = err.localizedMessage ?: "Could not accept call"
                }
        }
    }

    fun connectCallMedia(call: CallSession) {
        val manager = callManager ?: return
        val callId = call.resolvedCallId()
        if (callId.isBlank()) return
        mediaAttemptedCallId = callId
        val callType = call.resolvedType()
        val peerUid = call.peerId(currentUserId)
        manager.markConnecting(
            callId = callId,
            roomName = call.roomName,
            callType = callType
        )
        viewModelScope.launch {
            coroutineScope {
                val tokenDeferred = async { repository.getLiveKitToken(callId) }
                val e2eeDeferred = async {
                    if (e2eeKeyManager != null && peerUid.isNotBlank() && peerUid != currentUserId) {
                        e2eeKeyManager.awaitCallE2eeMaterial(
                            callId = callId,
                            roomName = call.roomName,
                            localUid = currentUserId,
                            peerUid = peerUid,
                            deviceFingerprint = localDeviceFingerprint
                        )
                    } else {
                        null
                    }
                }

                val tokenResult = tokenDeferred.await()
                tokenResult
                    .onSuccess { tokenRes ->
                        val resolvedRoomName = tokenRes.roomName.ifBlank { call.roomName }
                        val e2eeMaterial = e2eeDeferred.await()
                        manager.connectToCall(
                            callId = callId,
                            roomName = resolvedRoomName,
                            callType = callType,
                            url = tokenRes.url,
                            token = tokenRes.token,
                            e2eeMaterial = e2eeMaterial,
                            onNetworkRecovered = { recoveredCallId ->
                                val latest = (callsState.value as? UiState.Success)?.data.orEmpty()
                                    .firstOrNull {
                                        it.resolvedCallId() == recoveredCallId &&
                                            it.resolvedStatus() == CallStatus.ACCEPTED
                                    }
                                if (latest != null) {
                                    retryCallMedia(latest)
                                }
                            }
                        )
                    }
                    .onFailure { err ->
                        e2eeDeferred.cancel()
                        manager.markConnectionFailed(
                            callId = callId,
                            roomName = call.roomName,
                            callType = callType,
                            message = err.localizedMessage ?: "Unable to fetch LiveKit call token."
                        )
                    }
            }
        }
    }

    fun retryCallMedia(call: CallSession) {
        mediaAttemptedCallId = null
        connectCallMedia(call)
    }

    fun setCallBackgrounded(backgrounded: Boolean) {
        callManager?.setBackgroundVideoPaused(backgrounded)
    }

    fun toggleCallMicrophone() {
        callManager?.toggleMicrophone()
    }

    fun toggleCallSpeakerphone() {
        callManager?.toggleSpeakerphone()
    }

    fun toggleCallCamera() {
        callManager?.toggleCamera()
    }

    fun switchCallCamera() {
        callManager?.switchCamera()
    }

    fun declineCall(callId: String) {
        cleanupCallMediaState(callId)
        if (_activeCallId.value == callId) _activeCallId.value = null
        viewModelScope.launch {
            repository.rejectCall(callId)
                .onFailure { err ->
                    _feedbackMessage.value = err.localizedMessage ?: "Could not decline call"
                }
        }
    }

    fun endCall(callId: String, endReason: String? = null) {
        cleanupCallMediaState(callId)
        if (_activeCallId.value == callId) _activeCallId.value = null
        viewModelScope.launch {
            repository.endCall(callId, endReason)
                .onFailure { err ->
                    _feedbackMessage.value = err.localizedMessage ?: "Could not end call cleanly"
                }
        }
    }

    fun handleMissedCall(callId: String) {
        cleanupCallMediaState(callId)
        if (_activeCallId.value == callId) _activeCallId.value = null
        viewModelScope.launch {
            repository.handleMissedCall(callId)
        }
    }

    fun focusCall(callId: String) {
        if (callId.isNotBlank()) {
            _activeCallId.value = callId
        }
    }

    fun syncFcmToken(token: String) {
        viewModelScope.launch {
            val deviceId = DeviceKeyManager.currentDeviceId(currentUserId)
            repository.upsertFcmToken(deviceId, token)
        }
    }

    fun dismissActiveCallOverlay() {
        cleanupCallMediaState(_activeCallId.value)
        _activeCallId.value = null
    }

    fun deleteCallLog(callId: String) {
        viewModelScope.launch {
            repository.deleteCallLog(callId)
                .onFailure { err ->
                    _feedbackMessage.value = err.localizedMessage ?: "Cannot delete active call"
                }
        }
    }

    override fun onCleared() {
        cleanupCallMediaState(_activeCallId.value)
        e2eeKeyManager?.clearAllInMemoryKeys()
        super.onCleared()
    }

    // --- PROFILE & PRIVACY ---

    fun updateProfile(displayName: String, username: String, about: String, avatarColor: Long) {
        viewModelScope.launch {
            repository.updateProfile(displayName, username, about, avatarColor)
                .onSuccess { _feedbackMessage.value = "Profile saved" }
                .onFailure { _feedbackMessage.value = it.localizedMessage ?: "Could not save profile" }
        }
    }

    fun savePhoneNumber(phoneNumberE164: String, verified: Boolean) {
        viewModelScope.launch {
            repository.updatePhoneNumber(phoneNumberE164, verified)
                .onSuccess {
                    _feedbackMessage.value = if (verified) {
                        "Mobile number authenticated via SMS"
                    } else {
                        "Mobile number saved & searchable"
                    }
                }
                .onFailure {
                    _feedbackMessage.value = it.localizedMessage ?: "Could not save mobile number"
                }
        }
    }

    fun updateProfilePhoto(photoUrlOrDataUri: String?) {
        viewModelScope.launch {
            _isUpdatingPhoto.value = true
            repository.updateProfilePhoto(photoUrlOrDataUri)
                .onSuccess {
                    _feedbackMessage.value = if (photoUrlOrDataUri == null) {
                        "Profile photo removed"
                    } else {
                        "Profile photo updated"
                    }
                }
                .onFailure {
                    _feedbackMessage.value = it.localizedMessage ?: "Could not update profile photo"
                }
            _isUpdatingPhoto.value = false
        }
    }

    suspend fun lookupDirectoryUsers(query: String): List<DirectoryProfile> {
        return repository.findDirectoryUsers(query).getOrDefault(emptyList())
    }

    fun updatePrivacySettings(
        readReceiptsEnabled: Boolean,
        showOnlineStatus: Boolean,
        discoverable: Boolean,
        notificationsEnabled: Boolean
    ) {
        viewModelScope.launch {
            repository.updatePrivacySettings(
                readReceiptsEnabled = readReceiptsEnabled,
                showOnlineStatus = showOnlineStatus,
                discoverable = discoverable,
                notificationsEnabled = notificationsEnabled
            ).onFailure { _feedbackMessage.value = it.localizedMessage ?: "Failed to update settings" }
        }
    }

    fun toggleBlockUser(targetUid: String) {
        val current = currentAccountOrFallback().blockedUserIds
        viewModelScope.launch {
            repository.toggleBlockUser(targetUid, current)
                .onSuccess {
                    val nowBlocked = targetUid !in current
                    _feedbackMessage.value = if (nowBlocked) "User blocked" else "User unblocked"
                }
        }
    }

    fun revokeDevice(deviceId: String) {
        viewModelScope.launch {
            repository.revokeDevice(deviceId)
                .onSuccess { _feedbackMessage.value = "Device session revoked" }
                .onFailure { _feedbackMessage.value = it.localizedMessage ?: "Could not revoke device" }
        }
    }

    suspend fun markOfflineBeforeSignOut() {
        cleanupCallMediaState()
        repository.deactivateFcmToken(DeviceKeyManager.currentDeviceId(currentUserId))
        repository.setOnlineStatus(false)
    }

    private fun currentAccountOrFallback(): UserAccount {
        val loaded = (userAccountState.value as? UiState.Success)?.data
        if (loaded != null) return loaded
        val authUser = Firebase.auth.currentUser
        return UserAccount(
            id = currentUserId,
            userId = currentUserId,
            email = authUser?.email ?: "",
            displayName = authUser?.displayName ?: "Postman User",
            username = "user_${currentUserId.take(4)}"
        )
    }

    private companion object {
        const val TAG = "PostmanVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
        const val DEFAULT_RINGING_TIMEOUT_MILLIS = 45_000L
    }
}
