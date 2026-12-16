package com.example.ui.screens.call

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.call.CallPermissions
import com.example.data.CallSession
import com.example.data.CallType
import com.example.ui.components.AmbientGlassBackdrop
import com.example.ui.components.LiquidButtonStyle
import com.example.ui.components.LiquidGlassIconButton
import com.example.ui.components.LiquidGlassSurface
import com.example.ui.components.PostmanAvatar
import com.example.ui.theme.LiquidEmerald
import kotlin.math.abs

@Composable
fun IncomingCallScreen(
    call: CallSession,
    currentUserId: String,
    peerPhotoUrl: String? = null,
    onAccept: () -> Unit,
    onDecline: () -> Unit
) {
    val context = LocalContext.current
    val callType = call.resolvedType()
    val peerName = call.peerName(currentUserId)
    val peerId = call.peerId(currentUserId)
    var permissionMessage by remember { mutableStateOf<String?>(null) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        if (CallPermissions.hasRequiredCallPermissions(context, callType)) {
            permissionMessage = null
            onAccept()
        } else {
            permissionMessage = if (callType == CallType.VIDEO) {
                "Microphone and camera permissions are needed to answer a video call."
            } else {
                "Microphone permission is needed to answer a voice call."
            }
        }
    }

    // Ignore hardware back so an incoming call cannot be silently dismissed without declining
    BackHandler(enabled = true) { }

    val sonar = rememberInfiniteTransition(label = "incoming_sonar")
    val ringScale by sonar.animateFloat(
        initialValue = 1.0f,
        targetValue = 1.52f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "incoming_ring_scale"
    )
    val ringAlpha by sonar.animateFloat(
        initialValue = 0.5f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "incoming_ring_alpha"
    )

    AmbientGlassBackdrop {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            LiquidGlassSurface(
                shape = RoundedCornerShape(50),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (callType == CallType.VIDEO) Icons.Rounded.Videocam else Icons.Rounded.Call,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (callType == CallType.VIDEO) "Incoming Postman Video Call" else "Incoming Postman Voice Call",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            Spacer(Modifier.weight(1f))

            Box(contentAlignment = Alignment.Center) {
                Box(
                    modifier = Modifier
                        .size(144.dp)
                        .graphicsLayer {
                            scaleX = ringScale
                            scaleY = ringScale
                            alpha = ringAlpha
                        }
                        .clip(CircleShape)
                        .border(2.dp, LiquidEmerald, CircleShape)
                )
                PostmanAvatar(
                    name = peerName,
                    colorIndex = abs(peerId.hashCode() % 6).toLong(),
                    size = 118.dp,
                    photoUrl = peerPhotoUrl
                )
            }

            Spacer(Modifier.height(24.dp))

            Text(
                text = peerName,
                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Ringing...",
                style = MaterialTheme.typography.titleMedium,
                color = LiquidEmerald
            )
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = "DTLS-SRTP Encrypted LiveKit Audio",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (!permissionMessage.isNullOrBlank()) {
                Spacer(Modifier.height(14.dp))
                LiquidGlassSurface(
                    shape = RoundedCornerShape(16.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = permissionMessage.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center
                    )
                }
            }

            Spacer(Modifier.weight(1f))

            LiquidGlassSurface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(34.dp),
                elevated = true,
                contentPadding = PaddingValues(vertical = 20.dp, horizontal = 24.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        LiquidGlassIconButton(
                            onClick = onDecline,
                            icon = Icons.Rounded.CallEnd,
                            contentDescription = "Decline call",
                            style = LiquidButtonStyle.DESTRUCTIVE,
                            size = 66.dp,
                            iconSize = 28.dp,
                            modifier = Modifier.testTag("decline_call_button")
                        )
                        Spacer(Modifier.height(6.dp))
                        Text("Decline", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }

                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        LiquidGlassIconButton(
                            onClick = {
                                if (CallPermissions.hasRequiredCallPermissions(context, callType)) {
                                    onAccept()
                                } else {
                                    permissionLauncher.launch(CallPermissions.allPermissionsToRequest(callType))
                                }
                            },
                            icon = if (callType == CallType.VIDEO) Icons.Rounded.Videocam else Icons.Rounded.Call,
                            contentDescription = "Accept call",
                            style = LiquidButtonStyle.EMERALD,
                            size = 66.dp,
                            iconSize = 28.dp,
                            modifier = Modifier.testTag("accept_call_button")
                        )
                        Spacer(Modifier.height(6.dp))
                        Text("Accept", style = MaterialTheme.typography.labelMedium, color = LiquidEmerald)
                    }
                }
            }
        }
    }
}
