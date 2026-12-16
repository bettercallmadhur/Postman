package com.example.call

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.util.Log
import com.example.data.CallType
import com.twilio.audioswitch.AudioDevice
import io.livekit.android.AudioOptions
import io.livekit.android.LiveKit
import io.livekit.android.LiveKitOverrides
import io.livekit.android.RoomOptions
import io.livekit.android.audio.AudioSwitchHandler
import io.livekit.android.e2ee.BaseKeyProvider
import io.livekit.android.e2ee.E2EEOptions
import io.livekit.android.e2ee.E2EEState
import io.livekit.android.events.RoomEvent
import io.livekit.android.events.collect
import io.livekit.android.room.Room
import io.livekit.android.room.participant.ConnectionQuality
import io.livekit.android.room.track.AudioTrack
import io.livekit.android.room.track.CameraPosition
import io.livekit.android.room.track.LocalVideoTrack
import io.livekit.android.room.track.LocalVideoTrackOptions
import io.livekit.android.room.track.Track
import io.livekit.android.room.track.VideoTrack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Collections

enum class CallMediaConnectionState {
    IDLE,
    CONNECTING,
    CONNECTED,
    RECONNECTING,
    DISCONNECTED,
    FAILED
}

enum class AudioRoute(val label: String) {
    EARPIECE("Earpiece"),
    SPEAKER("Speaker"),
    BLUETOOTH("Bluetooth"),
    WIRED_HEADSET("Headset")
}

data class LiveKitCallUiState(
    val activeCallId: String? = null,
    val roomName: String? = null,
    val callType: CallType = CallType.VOICE,
    val connectionState: CallMediaConnectionState = CallMediaConnectionState.IDLE,
    val isMicrophoneMuted: Boolean = false,
    val isSpeakerphoneOn: Boolean = false,
    val activeAudioRoute: AudioRoute = AudioRoute.EARPIECE,
    val availableAudioRoutes: Set<AudioRoute> = setOf(AudioRoute.EARPIECE, AudioRoute.SPEAKER),
    val isCameraEnabled: Boolean = false,
    val isFrontCamera: Boolean = true,
    val isRemoteCameraEnabled: Boolean = false,
    val remoteParticipantPresent: Boolean = false,
    val remoteParticipantAudioSubscribed: Boolean = false,
    val remoteParticipantMuted: Boolean = false,
    val connectionQuality: ConnectionQuality = ConnectionQuality.UNKNOWN,
    val errorMessage: String? = null,
    val isE2eeEnabled: Boolean = false,
    val e2eeVerificationCode: String? = null,
    val e2eeStateLabel: String = "DTLS-SRTP Transport",
    val isNetworkOffline: Boolean = false,
    val isVideoPausedForBackground: Boolean = false
)

/**
 * Lifecycle-aware LiveKit room, E2EE key provider, audio/video publishing,
 * network-callback recovery, and camera switching controller.
 */
class LiveKitCallManager(context: Context) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _uiState = MutableStateFlow(LiveKitCallUiState())
    val uiState: StateFlow<LiveKitCallUiState> = _uiState.asStateFlow()

    private val _localVideoTrack = MutableStateFlow<VideoTrack?>(null)
    val localVideoTrack: StateFlow<VideoTrack?> = _localVideoTrack.asStateFlow()

    private val _remoteVideoTrack = MutableStateFlow<VideoTrack?>(null)
    val remoteVideoTrack: StateFlow<VideoTrack?> = _remoteVideoTrack.asStateFlow()

    private var room: Room? = null
    private var audioHandler: AudioSwitchHandler? = null
    private var eventJob: Job? = null
    private var connectJob: Job? = null

    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private val availableNetworks = Collections.synchronizedSet(mutableSetOf<Network>())
    private var onAutoReconnectRequested: ((String) -> Unit)? = null
    private var wasCameraEnabledBeforeBackground = false

    val currentRoom: Room?
        get() = room

    fun markConnecting(callId: String, roomName: String, callType: CallType) {
        val defaultSpeaker = callType == CallType.VIDEO
        _uiState.update { current ->
            if (current.activeCallId == callId &&
                (current.connectionState == CallMediaConnectionState.CONNECTED ||
                    current.connectionState == CallMediaConnectionState.RECONNECTING)
            ) {
                current
            } else {
                LiveKitCallUiState(
                    activeCallId = callId,
                    roomName = roomName,
                    callType = callType,
                    connectionState = CallMediaConnectionState.CONNECTING,
                    isSpeakerphoneOn = defaultSpeaker,
                    activeAudioRoute = if (defaultSpeaker) AudioRoute.SPEAKER else AudioRoute.EARPIECE,
                    isCameraEnabled = false,
                    e2eeStateLabel = "Negotiating Encryption..."
                )
            }
        }
    }

    fun markConnectionFailed(callId: String, roomName: String, callType: CallType, message: String) {
        _uiState.value = LiveKitCallUiState(
            activeCallId = callId,
            roomName = roomName,
            callType = callType,
            connectionState = CallMediaConnectionState.FAILED,
            isSpeakerphoneOn = callType == CallType.VIDEO,
            activeAudioRoute = if (callType == CallType.VIDEO) AudioRoute.SPEAKER else AudioRoute.EARPIECE,
            isCameraEnabled = false,
            errorMessage = message
        )
    }

    fun connectToCall(
        callId: String,
        roomName: String,
        callType: CallType,
        url: String,
        token: String,
        e2eeMaterial: E2eeCallMaterial? = null,
        onNetworkRecovered: ((String) -> Unit)? = null
    ) {
        val current = _uiState.value
        if (current.activeCallId == callId &&
            (current.connectionState == CallMediaConnectionState.CONNECTING ||
                current.connectionState == CallMediaConnectionState.CONNECTED ||
                current.connectionState == CallMediaConnectionState.RECONNECTING) &&
            room != null
        ) {
            return
        }

        disconnectInternal(resetState = false)
        onAutoReconnectRequested = onNetworkRecovered
        wasCameraEnabledBeforeBackground = false

        val defaultSpeaker = callType == CallType.VIDEO
        val hasE2ee = e2eeMaterial != null && e2eeMaterial.mediaKey.isNotBlank()
        _uiState.value = LiveKitCallUiState(
            activeCallId = callId,
            roomName = roomName,
            callType = callType,
            connectionState = CallMediaConnectionState.CONNECTING,
            isSpeakerphoneOn = defaultSpeaker,
            activeAudioRoute = if (defaultSpeaker) AudioRoute.SPEAKER else AudioRoute.EARPIECE,
            isCameraEnabled = false,
            isE2eeEnabled = hasE2ee,
            e2eeVerificationCode = e2eeMaterial?.verificationCode,
            e2eeStateLabel = if (hasE2ee) "E2EE Active" else "DTLS-SRTP Transport"
        )

        registerNetworkCallback(callId)

        connectJob = scope.launch {
            try {
                val handler = AudioSwitchHandler(appContext).apply {
                    preferredDeviceList = if (callType == CallType.VIDEO) {
                        listOf(
                            AudioDevice.BluetoothHeadset::class.java,
                            AudioDevice.WiredHeadset::class.java,
                            AudioDevice.Speakerphone::class.java,
                            AudioDevice.Earpiece::class.java
                        )
                    } else {
                        listOf(
                            AudioDevice.BluetoothHeadset::class.java,
                            AudioDevice.WiredHeadset::class.java,
                            AudioDevice.Earpiece::class.java,
                            AudioDevice.Speakerphone::class.java
                        )
                    }
                }
                audioHandler = handler

                val e2eeOptions = if (hasE2ee) {
                    val keyProvider = BaseKeyProvider().apply {
                        enableSharedKey = true
                        setSharedKey(e2eeMaterial!!.mediaKey)
                    }
                    E2EEOptions(keyProvider = keyProvider)
                } else {
                    null
                }

                val createdRoom = LiveKit.create(
                    appContext = appContext,
                    options = RoomOptions(
                        adaptiveStream = true,
                        dynacast = true,
                        e2eeOptions = e2eeOptions,
                        videoTrackCaptureDefaults = LocalVideoTrackOptions(
                            position = CameraPosition.FRONT
                        )
                    ),
                    overrides = LiveKitOverrides(
                        audioOptions = AudioOptions(
                            audioHandler = handler
                        )
                    )
                )
                room = createdRoom

                eventJob = scope.launch {
                    createdRoom.events.collect { event ->
                        handleRoomEvent(createdRoom, event)
                    }
                }

                createdRoom.connect(url = url, token = token)

                // Voice calls strictly must not enable camera; video calls publish camera + mic.
                val enableCamera = callType == CallType.VIDEO && !_uiState.value.isVideoPausedForBackground
                if (callType == CallType.VIDEO) {
                    createdRoom.localParticipant.setCameraEnabled(enableCamera)
                } else {
                    createdRoom.localParticipant.setCameraEnabled(false)
                }

                // Publish microphone track immediately upon joining room.
                createdRoom.localParticipant.setMicrophoneEnabled(true)

                applyAudioRoute(defaultSpeaker)

                syncVideoTracks(createdRoom)
                val resolvedLocalCam = if (enableCamera) {
                    _localVideoTrack.value != null || createdRoom.localParticipant.getTrackPublication(Track.Source.CAMERA)?.muted == false
                } else {
                    false
                }

                _uiState.update { state ->
                    state.copy(
                        connectionState = CallMediaConnectionState.CONNECTED,
                        isMicrophoneMuted = false,
                        isCameraEnabled = resolvedLocalCam,
                        isFrontCamera = true,
                        isRemoteCameraEnabled = _remoteVideoTrack.value != null,
                        remoteParticipantPresent = createdRoom.remoteParticipants.isNotEmpty(),
                        errorMessage = null
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "LiveKit connection failed for call $callId", e)
                _uiState.update { state ->
                    state.copy(
                        connectionState = CallMediaConnectionState.FAILED,
                        errorMessage = e.localizedMessage ?: "Unable to connect call room."
                    )
                }
            }
        }
    }

    fun setBackgroundVideoPaused(paused: Boolean) {
        val currentState = _uiState.value
        if (currentState.callType != CallType.VIDEO) return
        val activeRoom = room ?: return

        scope.launch {
            try {
                if (paused) {
                    if (!currentState.isVideoPausedForBackground) {
                        wasCameraEnabledBeforeBackground = currentState.isCameraEnabled
                        if (currentState.isCameraEnabled) {
                            activeRoom.localParticipant.setCameraEnabled(false)
                            syncVideoTracks(activeRoom)
                        }
                        _uiState.update {
                            it.copy(
                                isVideoPausedForBackground = true,
                                isCameraEnabled = false
                            )
                        }
                    }
                } else {
                    if (currentState.isVideoPausedForBackground) {
                        val shouldRestore = wasCameraEnabledBeforeBackground
                        wasCameraEnabledBeforeBackground = false
                        if (shouldRestore) {
                            activeRoom.localParticipant.setCameraEnabled(true)
                            syncVideoTracks(activeRoom)
                        }
                        _uiState.update {
                            it.copy(
                                isVideoPausedForBackground = false,
                                isCameraEnabled = shouldRestore
                            )
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Unable to adjust background video camera state", e)
            }
        }
    }

    private fun registerNetworkCallback(callId: String) {
        unregisterNetworkCallback()
        try {
            val connectivityManager = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return
            availableNetworks.clear()

            val activeNet = connectivityManager.activeNetwork
            val activeCaps = activeNet?.let { connectivityManager.getNetworkCapabilities(it) }
            val hasInitialInternet = activeCaps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
            if (activeNet != null && hasInitialInternet) {
                availableNetworks.add(activeNet)
            }
            _uiState.update { it.copy(isNetworkOffline = !hasInitialInternet) }

            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()

            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    val wasEmpty = availableNetworks.isEmpty()
                    availableNetworks.add(network)
                    scope.launch {
                        val prevState = _uiState.value
                        _uiState.update { it.copy(isNetworkOffline = false) }
                        if (wasEmpty &&
                            prevState.activeCallId == callId &&
                            (prevState.connectionState == CallMediaConnectionState.FAILED ||
                                prevState.connectionState == CallMediaConnectionState.DISCONNECTED)
                        ) {
                            onAutoReconnectRequested?.invoke(callId)
                        }
                    }
                }

                override fun onLost(network: Network) {
                    availableNetworks.remove(network)
                    if (availableNetworks.isEmpty()) {
                        scope.launch {
                            _uiState.update { it.copy(isNetworkOffline = true) }
                        }
                    }
                }
            }

            connectivityManager.registerNetworkCallback(request, callback)
            networkCallback = callback
        } catch (e: Exception) {
            Log.w(TAG, "Unable to register ConnectivityManager callback", e)
        }
    }

    private fun unregisterNetworkCallback() {
        val cb = networkCallback ?: return
        networkCallback = null
        availableNetworks.clear()
        try {
            val connectivityManager = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            connectivityManager?.unregisterNetworkCallback(cb)
        } catch (_: Exception) {
        }
    }

    private fun handleRoomEvent(activeRoom: Room, event: RoomEvent) {
        when (event) {
            is RoomEvent.Connected -> {
                syncVideoTracks(activeRoom)
                _uiState.update {
                    it.copy(
                        connectionState = CallMediaConnectionState.CONNECTED,
                        remoteParticipantPresent = activeRoom.remoteParticipants.isNotEmpty(),
                        errorMessage = null
                    )
                }
                refreshAvailableAudioRoutes()
            }

            is RoomEvent.Reconnecting -> {
                _uiState.update {
                    it.copy(connectionState = CallMediaConnectionState.RECONNECTING)
                }
            }

            is RoomEvent.Reconnected -> {
                syncVideoTracks(activeRoom)
                _uiState.update {
                    it.copy(
                        connectionState = CallMediaConnectionState.CONNECTED,
                        remoteParticipantPresent = activeRoom.remoteParticipants.isNotEmpty(),
                        errorMessage = null
                    )
                }
                refreshAvailableAudioRoutes()
            }

            is RoomEvent.Disconnected -> {
                _localVideoTrack.value = null
                _remoteVideoTrack.value = null
                _uiState.update {
                    it.copy(
                        connectionState = CallMediaConnectionState.DISCONNECTED,
                        remoteParticipantPresent = false,
                        remoteParticipantAudioSubscribed = false,
                        isRemoteCameraEnabled = false
                    )
                }
            }

            is RoomEvent.TrackE2EEStateEvent -> {
                val updatedLabel = when (event.state) {
                    E2EEState.OK -> "E2EE Active"
                    E2EEState.KEY_RATCHETED -> "E2EE Ratcheted"
                    E2EEState.NEW -> if (_uiState.value.isE2eeEnabled) "E2EE Initializing" else "DTLS-SRTP Transport"
                    E2EEState.MISSING_KEY,
                    E2EEState.ENCRYPTION_FAILED,
                    E2EEState.DECRYPTION_FAILED,
                    E2EEState.INTERNAL_ERROR -> "E2EE Key Sync (${event.state.name.lowercase()})"
                }
                _uiState.update { state ->
                    state.copy(
                        isE2eeEnabled = state.isE2eeEnabled &&
                            (event.state == E2EEState.OK || event.state == E2EEState.KEY_RATCHETED || event.state == E2EEState.NEW),
                        e2eeStateLabel = updatedLabel
                    )
                }
            }

            is RoomEvent.ParticipantConnected -> {
                _uiState.update {
                    it.copy(remoteParticipantPresent = true)
                }
            }

            is RoomEvent.ParticipantDisconnected -> {
                val hasPeers = activeRoom.remoteParticipants.isNotEmpty()
                syncVideoTracks(activeRoom)
                _uiState.update {
                    it.copy(
                        remoteParticipantPresent = hasPeers,
                        remoteParticipantAudioSubscribed = if (hasPeers) it.remoteParticipantAudioSubscribed else false,
                        isRemoteCameraEnabled = if (hasPeers) _remoteVideoTrack.value != null else false
                    )
                }
            }

            is RoomEvent.TrackPublished -> {
                if (event.participant == activeRoom.localParticipant && event.publication.kind == Track.Kind.VIDEO) {
                    syncVideoTracks(activeRoom)
                    _uiState.update { it.copy(isCameraEnabled = !event.publication.muted) }
                }
            }

            is RoomEvent.TrackUnpublished -> {
                if (event.publication.kind == Track.Kind.VIDEO) {
                    syncVideoTracks(activeRoom)
                    if (event.participant == activeRoom.localParticipant) {
                        _uiState.update { it.copy(isCameraEnabled = false) }
                    } else {
                        _uiState.update { it.copy(isRemoteCameraEnabled = _remoteVideoTrack.value != null) }
                    }
                }
            }

            is RoomEvent.TrackSubscribed -> {
                if (event.track is AudioTrack) {
                    _uiState.update {
                        it.copy(
                            remoteParticipantPresent = true,
                            remoteParticipantAudioSubscribed = true,
                            remoteParticipantMuted = event.publication.muted
                        )
                    }
                } else if (event.track is VideoTrack) {
                    _remoteVideoTrack.value = event.track as VideoTrack
                    _uiState.update {
                        it.copy(
                            remoteParticipantPresent = true,
                            isRemoteCameraEnabled = !event.publication.muted
                        )
                    }
                }
            }

            is RoomEvent.TrackUnsubscribed -> {
                if (event.track is AudioTrack) {
                    _uiState.update {
                        it.copy(remoteParticipantAudioSubscribed = false)
                    }
                } else if (event.track is VideoTrack) {
                    syncVideoTracks(activeRoom)
                    _uiState.update {
                        it.copy(isRemoteCameraEnabled = _remoteVideoTrack.value != null)
                    }
                }
            }

            is RoomEvent.TrackMuted -> {
                if (event.participant == activeRoom.localParticipant) {
                    if (event.publication.kind == Track.Kind.AUDIO) {
                        _uiState.update { it.copy(isMicrophoneMuted = true) }
                    } else if (event.publication.kind == Track.Kind.VIDEO) {
                        _uiState.update { it.copy(isCameraEnabled = false) }
                    }
                } else {
                    if (event.publication.kind == Track.Kind.AUDIO) {
                        _uiState.update { it.copy(remoteParticipantMuted = true) }
                    } else if (event.publication.kind == Track.Kind.VIDEO) {
                        _uiState.update { it.copy(isRemoteCameraEnabled = false) }
                    }
                }
            }

            is RoomEvent.TrackUnmuted -> {
                if (event.participant == activeRoom.localParticipant) {
                    if (event.publication.kind == Track.Kind.AUDIO) {
                        _uiState.update { it.copy(isMicrophoneMuted = false) }
                    } else if (event.publication.kind == Track.Kind.VIDEO) {
                        syncVideoTracks(activeRoom)
                        _uiState.update { it.copy(isCameraEnabled = true) }
                    }
                } else {
                    if (event.publication.kind == Track.Kind.AUDIO) {
                        _uiState.update { it.copy(remoteParticipantMuted = false) }
                    } else if (event.publication.kind == Track.Kind.VIDEO) {
                        syncVideoTracks(activeRoom)
                        _uiState.update { it.copy(isRemoteCameraEnabled = _remoteVideoTrack.value != null) }
                    }
                }
            }

            is RoomEvent.ConnectionQualityChanged -> {
                if (event.participant == activeRoom.localParticipant || activeRoom.remoteParticipants.isNotEmpty()) {
                    _uiState.update { it.copy(connectionQuality = event.quality) }
                }
            }

            else -> Unit
        }
    }

    fun toggleCamera() {
        val currentState = _uiState.value
        if (currentState.callType != CallType.VIDEO) return
        val targetEnabled = !currentState.isCameraEnabled
        wasCameraEnabledBeforeBackground = targetEnabled
        scope.launch {
            try {
                val activeRoom = room ?: return@launch
                activeRoom.localParticipant.setCameraEnabled(targetEnabled)
                syncVideoTracks(activeRoom)
                _uiState.update {
                    it.copy(
                        isCameraEnabled = targetEnabled,
                        isVideoPausedForBackground = false
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Unable to toggle camera", e)
                _uiState.update { it.copy(errorMessage = "Unable to update camera state.") }
            }
        }
    }

    fun switchCamera() {
        val currentState = _uiState.value
        if (currentState.callType != CallType.VIDEO || !currentState.isCameraEnabled) return
        val activeRoom = room ?: return
        val localTrack = activeRoom.localParticipant
            .getTrackPublication(Track.Source.CAMERA)
            ?.track as? LocalVideoTrack
            ?: return

        val nextPosition = if (currentState.isFrontCamera) CameraPosition.BACK else CameraPosition.FRONT
        scope.launch {
            try {
                localTrack.switchCamera(position = nextPosition)
                _uiState.update { it.copy(isFrontCamera = nextPosition == CameraPosition.FRONT) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Unable to switch camera", e)
                _uiState.update { it.copy(errorMessage = "Unable to switch camera.") }
            }
        }
    }

    private fun syncVideoTracks(activeRoom: Room) {
        val localTrack = if (_uiState.value.callType == CallType.VIDEO) {
            activeRoom.localParticipant.getTrackPublication(Track.Source.CAMERA)?.track as? VideoTrack
        } else {
            null
        }
        val remotePub = activeRoom.remoteParticipants.values
            .asSequence()
            .mapNotNull { it.getTrackPublication(Track.Source.CAMERA) }
            .firstOrNull { !it.muted && it.track is VideoTrack }
            ?: activeRoom.remoteParticipants.values
                .asSequence()
                .mapNotNull { it.getTrackPublication(Track.Source.CAMERA) }
                .firstOrNull { it.track is VideoTrack }

        _localVideoTrack.value = localTrack
        _remoteVideoTrack.value = remotePub?.track as? VideoTrack
    }

    fun toggleMicrophone() {
        val currentMuted = _uiState.value.isMicrophoneMuted
        val targetEnabled = currentMuted
        scope.launch {
            try {
                val activeRoom = room
                if (activeRoom != null) {
                    activeRoom.localParticipant.setMicrophoneEnabled(targetEnabled)
                }
                _uiState.update { it.copy(isMicrophoneMuted = !targetEnabled) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Unable to toggle microphone", e)
                _uiState.update { it.copy(errorMessage = "Unable to update microphone state.") }
            }
        }
    }

    fun toggleSpeakerphone() {
        setSpeakerphone(!_uiState.value.isSpeakerphoneOn)
    }

    fun setSpeakerphone(enabled: Boolean) {
        scope.launch {
            applyAudioRoute(enabled)
        }
    }

    private suspend fun applyAudioRoute(speakerEnabled: Boolean) = withContext(Dispatchers.Main.immediate) {
        val handler = audioHandler
        val devices = handler?.availableAudioDevices.orEmpty()

        val desiredDevice: AudioDevice? = if (speakerEnabled) {
            devices.firstOrNull { it is AudioDevice.Speakerphone }
        } else {
            devices.firstOrNull { it is AudioDevice.BluetoothHeadset }
                ?: devices.firstOrNull { it is AudioDevice.WiredHeadset }
                ?: devices.firstOrNull { it is AudioDevice.Earpiece }
        }

        if (handler != null && desiredDevice != null) {
            try {
                handler.selectDevice(desiredDevice)
            } catch (e: Exception) {
                Log.w(TAG, "AudioSwitchHandler.selectDevice failed", e)
            }
        }

        // System AudioManager sync for OEM devices that need explicit speaker routing
        try {
            val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            if (audioManager != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val targetType = if (speakerEnabled) {
                        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                    } else {
                        AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
                    }
                    val targetInfo = audioManager.availableCommunicationDevices
                        .firstOrNull { it.type == targetType }
                    if (targetInfo != null) {
                        audioManager.setCommunicationDevice(targetInfo)
                    }
                } else {
                    @Suppress("DEPRECATION")
                    audioManager.isSpeakerphoneOn = speakerEnabled
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "AudioManager routing fallback note", e)
        }

        val resolvedRoute = when (desiredDevice) {
            is AudioDevice.BluetoothHeadset -> AudioRoute.BLUETOOTH
            is AudioDevice.WiredHeadset -> AudioRoute.WIRED_HEADSET
            is AudioDevice.Speakerphone -> AudioRoute.SPEAKER
            is AudioDevice.Earpiece -> AudioRoute.EARPIECE
            null -> if (speakerEnabled) AudioRoute.SPEAKER else AudioRoute.EARPIECE
        }

        _uiState.update {
            it.copy(
                isSpeakerphoneOn = speakerEnabled,
                activeAudioRoute = resolvedRoute
            )
        }
        refreshAvailableAudioRoutes()
    }

    private fun refreshAvailableAudioRoutes() {
        val devices = audioHandler?.availableAudioDevices.orEmpty()
        if (devices.isEmpty()) return
        val mapped = devices.mapNotNull { device ->
            when (device) {
                is AudioDevice.Speakerphone -> AudioRoute.SPEAKER
                is AudioDevice.Earpiece -> AudioRoute.EARPIECE
                is AudioDevice.BluetoothHeadset -> AudioRoute.BLUETOOTH
                is AudioDevice.WiredHeadset -> AudioRoute.WIRED_HEADSET
            }
        }.toSet()
        if (mapped.isNotEmpty()) {
            _uiState.update { it.copy(availableAudioRoutes = mapped) }
        }
    }

    fun disconnect() {
        disconnectInternal(resetState = true)
    }

    private fun disconnectInternal(resetState: Boolean) {
        unregisterNetworkCallback()
        onAutoReconnectRequested = null
        wasCameraEnabledBeforeBackground = false

        connectJob?.cancel()
        connectJob = null
        eventJob?.cancel()
        eventJob = null

        val activeRoom = room
        room = null
        if (activeRoom != null) {
            try {
                activeRoom.disconnect()
                activeRoom.release()
            } catch (e: Exception) {
                Log.w(TAG, "Error closing LiveKit room", e)
            }
        }

        val handler = audioHandler
        audioHandler = null
        if (handler != null) {
            try {
                handler.stop()
            } catch (_: Exception) {
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                audioManager?.clearCommunicationDevice()
            } catch (_: Exception) {
            }
        }

        _localVideoTrack.value = null
        _remoteVideoTrack.value = null

        if (resetState) {
            _uiState.value = LiveKitCallUiState()
        }
    }

    private companion object {
        const val TAG = "LiveKitCallManager"
    }
}
