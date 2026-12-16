package com.example.ui.screens.call

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.CloseFullscreen
import androidx.compose.material.icons.rounded.Headset
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.PhoneInTalk
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VideocamOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import com.example.call.AudioRoute
import com.example.call.CallMediaConnectionState
import com.example.call.LiveKitCallUiState
import com.example.data.CallSession
import com.example.ui.components.LiquidButtonStyle
import com.example.ui.components.LiquidGlassButton
import com.example.ui.components.LiquidGlassIconButton
import com.example.ui.components.LiquidGlassSurface
import com.example.ui.components.PostmanAvatar
import com.example.ui.screens.formatDuration
import com.example.ui.theme.LiquidAmber
import com.example.ui.theme.LiquidEmerald
import com.example.ui.theme.LiquidRose
import com.example.ui.theme.MonoFontFamily
import io.livekit.android.compose.ui.RendererType
import io.livekit.android.compose.ui.ScaleType
import io.livekit.android.compose.ui.VideoTrackView
import io.livekit.android.room.Room
import io.livekit.android.room.participant.ConnectionQuality
import io.livekit.android.room.track.VideoTrack
import kotlinx.coroutines.delay
import kotlin.math.abs

@Composable
fun VideoCallScreen(
    call: CallSession,
    currentUserId: String,
    mediaState: LiveKitCallUiState,
    room: Room?,
    localVideoTrack: VideoTrack?,
    remoteVideoTrack: VideoTrack?,
    peerPhotoUrl: String? = null,
    onToggleMute: () -> Unit,
    onToggleSpeaker: () -> Unit,
    onToggleCamera: () -> Unit,
    onSwitchCamera: () -> Unit,
    onRetryConnect: () -> Unit,
    onEndCall: () -> Unit
) {
    val peerName = call.peerName(currentUserId)
    val peerId = call.peerId(currentUserId)

    var elapsedSeconds by remember(call.resolvedCallId()) { mutableLongStateOf(0L) }
    var chromeHiddenForFullScreen by remember { mutableStateOf(false) }
    var swapLocalToMain by remember { mutableStateOf(false) }
    var isPipMinimized by remember { mutableStateOf(false) }

    LaunchedEffect(mediaState.connectionState, call.acceptedAt) {
        val acceptedMillis = call.acceptedAt?.toDate()?.time
        if (acceptedMillis != null) {
            elapsedSeconds = ((System.currentTimeMillis() - acceptedMillis) / 1000L).coerceAtLeast(0L)
        }
        if (mediaState.connectionState == CallMediaConnectionState.CONNECTED) {
            while (true) {
                delay(1000L)
                elapsedSeconds += 1L
            }
        }
    }

    LaunchedEffect(mediaState.connectionState) {
        if (mediaState.connectionState == CallMediaConnectionState.FAILED ||
            mediaState.connectionState == CallMediaConnectionState.RECONNECTING
        ) {
            chromeHiddenForFullScreen = false
        }
    }

    BackHandler { onEndCall() }

    val qualityLabel = when (mediaState.connectionQuality) {
        ConnectionQuality.EXCELLENT -> "HD Video"
        ConnectionQuality.GOOD -> "Good Signal"
        ConnectionQuality.POOR -> "Weak Network"
        ConnectionQuality.LOST -> "Signal Lost"
        ConnectionQuality.UNKNOWN -> "Connecting"
    }
    val qualityColor = when (mediaState.connectionQuality) {
        ConnectionQuality.EXCELLENT, ConnectionQuality.GOOD -> LiquidEmerald
        ConnectionQuality.POOR -> LiquidAmber
        ConnectionQuality.LOST -> LiquidRose
        ConnectionQuality.UNKNOWN -> MaterialTheme.colorScheme.primary
    }

    val showingLocalAsMain = swapLocalToMain
    val mainTrack = if (showingLocalAsMain) localVideoTrack else remoteVideoTrack
    val mainEnabled = if (showingLocalAsMain) mediaState.isCameraEnabled else mediaState.isRemoteCameraEnabled
    val mainMirror = showingLocalAsMain && mediaState.isFrontCamera

    val pipTrack = if (showingLocalAsMain) remoteVideoTrack else localVideoTrack
    val pipEnabled = if (showingLocalAsMain) mediaState.isRemoteCameraEnabled else mediaState.isCameraEnabled
    val pipMirror = !showingLocalAsMain && mediaState.isFrontCamera

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF060912))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                chromeHiddenForFullScreen = !chromeHiddenForFullScreen
            }
    ) {
        val isWide = maxWidth >= 700.dp

        // Full-screen Main Video Stage
        if (mainTrack != null && mainEnabled) {
            VideoTrackView(
                videoTrack = mainTrack,
                passedRoom = room,
                mirror = mainMirror,
                scaleType = ScaleType.Fill,
                rendererType = RendererType.Texture,
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("video_main_stage")
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(0xFF0B1224),
                                Color(0xFF060912),
                                Color(0xFF0E172A)
                            )
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(horizontal = 32.dp)
                ) {
                    PostmanAvatar(
                        name = if (showingLocalAsMain) "You" else peerName,
                        colorIndex = abs((if (showingLocalAsMain) currentUserId else peerId).hashCode() % 6).toLong(),
                        size = 112.dp,
                        photoUrl = if (showingLocalAsMain) null else peerPhotoUrl
                    )
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = if (showingLocalAsMain) "Your camera is off" else peerName,
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = Color.White,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = when {
                            mediaState.isNetworkOffline ->
                                "Network offline — auto-reconnecting when back online..."
                            mediaState.connectionState == CallMediaConnectionState.FAILED ->
                                mediaState.errorMessage ?: "Video connection failed."
                            mediaState.connectionState == CallMediaConnectionState.RECONNECTING ->
                                "Reconnecting encrypted video stream..."
                            mediaState.connectionState == CallMediaConnectionState.CONNECTING ||
                                mediaState.connectionState == CallMediaConnectionState.IDLE ->
                                "Connecting to LiveKit video..."
                            showingLocalAsMain && mediaState.isVideoPausedForBackground ->
                                "Camera paused while app was in background"
                            showingLocalAsMain -> "Tap camera icon below to turn video on"
                            !mediaState.remoteParticipantPresent -> "Waiting for $peerName to join..."
                            else -> "$peerName's camera is paused"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (mediaState.isNetworkOffline) LiquidAmber else Color.White.copy(alpha = 0.72f),
                        textAlign = TextAlign.Center
                    )
                    if (mediaState.connectionState == CallMediaConnectionState.FAILED) {
                        Spacer(Modifier.height(16.dp))
                        LiquidGlassButton(
                            onClick = onRetryConnect,
                            style = LiquidButtonStyle.GLASS,
                            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
                            modifier = Modifier.testTag("video_retry_button")
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Reconnect Video")
                        }
                    }
                }
            }
        }

        // Subtle edge vignettes so HUD controls stay readable over bright video
        AnimatedVisibility(
            visible = !chromeHiddenForFullScreen,
            enter = fadeIn(tween(200)),
            exit = fadeOut(tween(200)),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(150.dp)
                        .align(Alignment.TopCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Black.copy(alpha = 0.62f), Color.Transparent)
                            )
                        )
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp)
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f))
                            )
                        )
                )
            }
        }

        // Top Floating Glass Status Header
        AnimatedVisibility(
            visible = !chromeHiddenForFullScreen,
            enter = fadeIn(tween(200)) + slideInVertically(tween(220)) { -it / 2 },
            exit = fadeOut(tween(180)) + slideOutVertically(tween(180)) { -it / 2 },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val hasVerifiedE2ee = mediaState.isE2eeEnabled && !mediaState.e2eeVerificationCode.isNullOrBlank()
                LiquidGlassSurface(
                    shape = RoundedCornerShape(24.dp),
                    elevated = true,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier.testTag("video_security_badge")
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = if (hasVerifiedE2ee) Icons.Rounded.VerifiedUser else Icons.Rounded.Lock,
                            contentDescription = if (hasVerifiedE2ee) "End-to-end encrypted" else "Transport encrypted",
                            tint = if (hasVerifiedE2ee) LiquidEmerald else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(
                                text = peerName,
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val timeOrStatus = when {
                                mediaState.isNetworkOffline -> "Offline"
                                mediaState.connectionState == CallMediaConnectionState.CONNECTED -> formatDuration(elapsedSeconds)
                                mediaState.connectionState == CallMediaConnectionState.RECONNECTING -> "Reconnecting..."
                                mediaState.connectionState == CallMediaConnectionState.FAILED -> "Disconnected"
                                else -> "Connecting..."
                            }
                            val securitySuffix = if (hasVerifiedE2ee) {
                                "E2EE ${mediaState.e2eeVerificationCode}"
                            } else {
                                "DTLS-SRTP"
                            }
                            Text(
                                text = "$timeOrStatus • $securitySuffix",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                color = if (hasVerifiedE2ee) LiquidEmerald.copy(alpha = 0.95f) else Color.White.copy(alpha = 0.8f)
                            )
                        }
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LiquidGlassSurface(
                        shape = RoundedCornerShape(50),
                        elevated = true,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.SignalCellularAlt,
                                contentDescription = "Network quality",
                                tint = qualityColor,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = qualityLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = qualityColor
                            )
                        }
                    }

                    LiquidGlassIconButton(
                        onClick = { chromeHiddenForFullScreen = true },
                        icon = Icons.Rounded.OpenInFull,
                        contentDescription = "Enter full-screen view",
                        style = LiquidButtonStyle.GLASS,
                        size = 40.dp,
                        iconSize = 18.dp,
                        modifier = Modifier.testTag("video_fullscreen_button")
                    )
                }
            }
        }

        // Swappable Picture-in-Picture Preview Card
        val pipBottomPadding = if (chromeHiddenForFullScreen) 24.dp else 132.dp
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(end = 16.dp, bottom = pipBottomPadding)
        ) {
            if (isPipMinimized) {
                LiquidGlassIconButton(
                    onClick = { isPipMinimized = false },
                    icon = Icons.Rounded.PictureInPictureAlt,
                    contentDescription = "Show Picture-in-Picture preview",
                    style = LiquidButtonStyle.GLASS,
                    size = 48.dp,
                    modifier = Modifier.testTag("video_pip_restore_button")
                )
            } else {
                val pipWidth = if (isWide) 144.dp else 112.dp
                Box(
                    modifier = Modifier
                        .width(pipWidth)
                        .aspectRatio(3f / 4f)
                        .clip(RoundedCornerShape(22.dp))
                        .background(Color(0xFF121A2E))
                        .border(1.5.dp, Color.White.copy(alpha = 0.28f), RoundedCornerShape(22.dp))
                        .clickable { swapLocalToMain = !swapLocalToMain }
                        .testTag("video_pip_preview")
                ) {
                    if (pipTrack != null && pipEnabled) {
                        VideoTrackView(
                            videoTrack = pipTrack,
                            passedRoom = room,
                            mirror = pipMirror,
                            scaleType = ScaleType.Fill,
                            rendererType = RendererType.Texture,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.VideocamOff,
                                contentDescription = null,
                                tint = Color.White.copy(alpha = 0.65f),
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = if (showingLocalAsMain) "Remote off" else "Cam off",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.72f)
                            )
                        }
                    }

                    // Top-right minimize button & bottom-left swap badge
                    IconButton(
                        onClick = { isPipMinimized = true },
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .size(32.dp)
                            .testTag("video_pip_minimize_button")
                    ) {
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.52f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CloseFullscreen,
                                contentDescription = "Hide PiP preview",
                                tint = Color.White,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(6.dp)
                            .clip(RoundedCornerShape(50))
                            .background(Color.Black.copy(alpha = 0.55f))
                            .padding(horizontal = 7.dp, vertical = 3.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.SwapHoriz,
                                contentDescription = "Swap video layout",
                                tint = Color.White,
                                modifier = Modifier.size(12.dp)
                            )
                            Spacer(Modifier.width(3.dp))
                            Text(
                                text = if (showingLocalAsMain) peerName.take(8) else "You",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White
                            )
                        }
                    }
                }
            }
        }

        // Bottom Liquid Glass Control Dock
        AnimatedVisibility(
            visible = !chromeHiddenForFullScreen,
            enter = fadeIn(tween(200)) + slideInVertically(tween(240)) { it / 2 },
            exit = fadeOut(tween(180)) + slideOutVertically(tween(180)) { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 18.dp)
        ) {
            LiquidGlassSurface(
                modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth(),
                shape = RoundedCornerShape(34.dp),
                elevated = true,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LiquidGlassIconButton(
                        onClick = onSwitchCamera,
                        enabled = mediaState.isCameraEnabled,
                        icon = Icons.Rounded.Cameraswitch,
                        contentDescription = if (mediaState.isFrontCamera) "Switch to rear camera" else "Switch to front camera",
                        style = LiquidButtonStyle.GLASS,
                        size = 50.dp,
                        modifier = Modifier.testTag("video_switch_camera_button")
                    )

                    LiquidGlassIconButton(
                        onClick = onToggleCamera,
                        icon = if (mediaState.isCameraEnabled) Icons.Rounded.Videocam else Icons.Rounded.VideocamOff,
                        contentDescription = if (mediaState.isCameraEnabled) "Turn camera off" else "Turn camera on",
                        style = if (mediaState.isCameraEnabled) LiquidButtonStyle.GLASS else LiquidButtonStyle.PRIMARY,
                        size = 50.dp,
                        modifier = Modifier.testTag("video_camera_toggle_button")
                    )

                    LiquidGlassIconButton(
                        onClick = onToggleMute,
                        icon = if (mediaState.isMicrophoneMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                        contentDescription = if (mediaState.isMicrophoneMuted) "Unmute microphone" else "Mute microphone",
                        style = if (mediaState.isMicrophoneMuted) LiquidButtonStyle.PRIMARY else LiquidButtonStyle.GLASS,
                        size = 50.dp,
                        modifier = Modifier.testTag("video_mute_button")
                    )

                    val routeIcon = when (mediaState.activeAudioRoute) {
                        AudioRoute.SPEAKER -> Icons.Rounded.VolumeUp
                        AudioRoute.BLUETOOTH -> Icons.Rounded.BluetoothAudio
                        AudioRoute.WIRED_HEADSET -> Icons.Rounded.Headset
                        AudioRoute.EARPIECE -> Icons.Rounded.PhoneInTalk
                    }
                    LiquidGlassIconButton(
                        onClick = onToggleSpeaker,
                        icon = routeIcon,
                        contentDescription = "Toggle audio output (${mediaState.activeAudioRoute.label})",
                        style = if (mediaState.isSpeakerphoneOn) LiquidButtonStyle.PRIMARY else LiquidButtonStyle.GLASS,
                        size = 50.dp,
                        modifier = Modifier.testTag("video_speaker_button")
                    )

                    LiquidGlassIconButton(
                        onClick = onEndCall,
                        icon = Icons.Rounded.CallEnd,
                        contentDescription = "End video call",
                        style = LiquidButtonStyle.DESTRUCTIVE,
                        size = 56.dp,
                        iconSize = 24.dp,
                        modifier = Modifier.testTag("video_end_button")
                    )
                }
            }
        }
    }
}
