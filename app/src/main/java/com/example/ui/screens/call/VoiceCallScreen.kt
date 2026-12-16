package com.example.ui.screens.call

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Headset
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.PhoneInTalk
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.call.AudioRoute
import com.example.call.CallMediaConnectionState
import com.example.call.LiveKitCallUiState
import com.example.data.CallSession
import com.example.ui.components.AmbientGlassBackdrop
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
import io.livekit.android.room.participant.ConnectionQuality
import kotlinx.coroutines.delay
import kotlin.math.abs

@Composable
fun VoiceCallScreen(
    call: CallSession,
    currentUserId: String,
    mediaState: LiveKitCallUiState,
    peerPhotoUrl: String? = null,
    onToggleMute: () -> Unit,
    onToggleSpeaker: () -> Unit,
    onRetryConnect: () -> Unit,
    onEndCall: () -> Unit
) {
    val peerName = call.peerName(currentUserId)
    val peerId = call.peerId(currentUserId)
    var elapsedSeconds by remember(call.resolvedCallId()) { mutableLongStateOf(0L) }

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

    BackHandler { onEndCall() }

    val qualityLabel = when (mediaState.connectionQuality) {
        ConnectionQuality.EXCELLENT -> "HD Audio"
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

    AmbientGlassBackdrop {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                LiquidGlassSurface(
                    shape = RoundedCornerShape(50),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Call,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Voice Call",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                LiquidGlassSurface(
                    shape = RoundedCornerShape(50),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.SignalCellularAlt,
                            contentDescription = "Network quality",
                            tint = qualityColor,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = qualityLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = qualityColor
                        )
                    }
                }
            }

            Spacer(Modifier.weight(1f))

            PostmanAvatar(
                name = peerName,
                colorIndex = abs(peerId.hashCode() % 6).toLong(),
                size = 122.dp,
                photoUrl = peerPhotoUrl
            )

            Spacer(Modifier.height(24.dp))

            Text(
                text = peerName,
                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(8.dp))

            val statusText = when (mediaState.connectionState) {
                CallMediaConnectionState.IDLE,
                CallMediaConnectionState.CONNECTING -> "Securing LiveKit audio..."
                CallMediaConnectionState.CONNECTED -> formatDuration(elapsedSeconds)
                CallMediaConnectionState.RECONNECTING -> "Reconnecting..."
                CallMediaConnectionState.DISCONNECTED -> "Disconnected"
                CallMediaConnectionState.FAILED -> "Connection failed"
            }

            Text(
                text = statusText,
                style = MaterialTheme.typography.titleLarge.copy(fontFamily = MonoFontFamily),
                color = when (mediaState.connectionState) {
                    CallMediaConnectionState.CONNECTED -> LiquidEmerald
                    CallMediaConnectionState.RECONNECTING -> LiquidAmber
                    CallMediaConnectionState.FAILED -> LiquidRose
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                }
            )

            Spacer(Modifier.height(10.dp))

            val subStatus = when {
                mediaState.isNetworkOffline ->
                    "Network offline — will auto-reconnect when back online"
                mediaState.connectionState == CallMediaConnectionState.FAILED ->
                    mediaState.errorMessage ?: "Audio connection failed."
                mediaState.connectionState == CallMediaConnectionState.RECONNECTING ->
                    "Restoring encrypted voice stream..."
                !mediaState.remoteParticipantPresent ->
                    "Waiting for $peerName to join audio..."
                mediaState.remoteParticipantMuted ->
                    "$peerName muted their microphone"
                mediaState.isMicrophoneMuted ->
                    "Your microphone is muted"
                else ->
                    "Audio route: ${mediaState.activeAudioRoute.label}"
            }

            Text(
                text = subStatus,
                style = MaterialTheme.typography.bodyMedium,
                color = when {
                    mediaState.connectionState == CallMediaConnectionState.FAILED -> LiquidRose
                    mediaState.isNetworkOffline -> LiquidAmber
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
                textAlign = TextAlign.Center
            )

            Spacer(Modifier.height(14.dp))

            val hasVerifiedE2ee = mediaState.isE2eeEnabled && !mediaState.e2eeVerificationCode.isNullOrBlank()
            LiquidGlassSurface(
                shape = RoundedCornerShape(50),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 7.dp),
                modifier = Modifier.testTag("voice_security_badge")
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (hasVerifiedE2ee) Icons.Rounded.VerifiedUser else Icons.Rounded.Lock,
                        contentDescription = if (hasVerifiedE2ee) "End-to-end encrypted" else "Transport encrypted",
                        tint = if (hasVerifiedE2ee) LiquidEmerald else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (hasVerifiedE2ee) {
                            "E2EE • ${mediaState.e2eeVerificationCode}"
                        } else {
                            mediaState.e2eeStateLabel
                        },
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = if (hasVerifiedE2ee) MonoFontFamily else MaterialTheme.typography.labelSmall.fontFamily
                        ),
                        color = if (hasVerifiedE2ee) LiquidEmerald else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (mediaState.connectionState == CallMediaConnectionState.FAILED) {
                Spacer(Modifier.height(14.dp))
                LiquidGlassButton(
                    onClick = onRetryConnect,
                    style = LiquidButtonStyle.GLASS,
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp)
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Reconnect Audio")
                }
            }

            Spacer(Modifier.weight(1f))

            LiquidGlassSurface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(34.dp),
                elevated = true,
                contentPadding = PaddingValues(vertical = 18.dp, horizontal = 18.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        LiquidGlassIconButton(
                            onClick = onToggleMute,
                            icon = if (mediaState.isMicrophoneMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                            contentDescription = if (mediaState.isMicrophoneMuted) "Unmute microphone" else "Mute microphone",
                            style = if (mediaState.isMicrophoneMuted) LiquidButtonStyle.PRIMARY else LiquidButtonStyle.GLASS,
                            size = 58.dp,
                            modifier = Modifier.testTag("voice_mute_button")
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = if (mediaState.isMicrophoneMuted) "Muted" else "Mute",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        val routeIcon = when (mediaState.activeAudioRoute) {
                            AudioRoute.SPEAKER -> Icons.Rounded.VolumeUp
                            AudioRoute.BLUETOOTH -> Icons.Rounded.BluetoothAudio
                            AudioRoute.WIRED_HEADSET -> Icons.Rounded.Headset
                            AudioRoute.EARPIECE -> Icons.Rounded.PhoneInTalk
                        }
                        LiquidGlassIconButton(
                            onClick = onToggleSpeaker,
                            icon = routeIcon,
                            contentDescription = "Toggle speakerphone",
                            style = if (mediaState.isSpeakerphoneOn) LiquidButtonStyle.PRIMARY else LiquidButtonStyle.GLASS,
                            size = 58.dp,
                            modifier = Modifier.testTag("voice_speaker_button")
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = if (mediaState.isSpeakerphoneOn) "Speaker" else mediaState.activeAudioRoute.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        LiquidGlassIconButton(
                            onClick = onEndCall,
                            icon = Icons.Rounded.CallEnd,
                            contentDescription = "End call",
                            style = LiquidButtonStyle.DESTRUCTIVE,
                            size = 64.dp,
                            iconSize = 26.dp,
                            modifier = Modifier.testTag("voice_end_button")
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "End",
                            style = MaterialTheme.typography.labelSmall,
                            color = LiquidRose
                        )
                    }
                }
            }
        }
    }
}
