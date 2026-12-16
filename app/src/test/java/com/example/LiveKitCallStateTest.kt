package com.example

import com.example.call.AudioRoute
import com.example.call.CallMediaConnectionState
import com.example.call.LiveKitCallUiState
import com.example.data.CallType
import com.twilio.audioswitch.AudioDevice
import io.livekit.android.audio.AudioSwitchHandler
import io.livekit.android.compose.ui.RendererType
import io.livekit.android.compose.ui.ScaleType
import io.livekit.android.room.Room
import io.livekit.android.room.participant.ConnectionQuality
import io.livekit.android.room.track.CameraPosition
import io.livekit.android.room.track.LocalVideoTrack
import io.livekit.android.room.track.LocalVideoTrackOptions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveKitCallStateTest {

    @Test
    fun defaultUiStateStartsIdleWithCameraDisabled() {
        val state = LiveKitCallUiState()
        assertEquals(CallType.VOICE, state.callType)
        assertEquals(CallMediaConnectionState.IDLE, state.connectionState)
        assertEquals(AudioRoute.EARPIECE, state.activeAudioRoute)
        assertFalse(state.isMicrophoneMuted)
        assertFalse(state.isSpeakerphoneOn)
        assertFalse(state.isCameraEnabled)
        assertTrue(state.isFrontCamera)
        assertFalse(state.isRemoteCameraEnabled)
        assertFalse(state.isE2eeEnabled)
        assertTrue(state.availableAudioRoutes.contains(AudioRoute.EARPIECE))
        assertTrue(state.availableAudioRoutes.contains(AudioRoute.SPEAKER))
    }

    @Test
    fun videoUiStateTracksCameraAndSpeakerRouting() {
        val state = LiveKitCallUiState(
            callType = CallType.VIDEO,
            connectionState = CallMediaConnectionState.CONNECTED,
            isSpeakerphoneOn = true,
            activeAudioRoute = AudioRoute.SPEAKER,
            isCameraEnabled = true,
            isFrontCamera = false,
            isRemoteCameraEnabled = true
        )
        assertEquals(CallType.VIDEO, state.callType)
        assertTrue(state.isSpeakerphoneOn)
        assertTrue(state.isCameraEnabled)
        assertFalse(state.isFrontCamera)
        assertTrue(state.isRemoteCameraEnabled)
    }

    @Test
    fun audioRouteLabelsAreHumanReadable() {
        assertEquals("Earpiece", AudioRoute.EARPIECE.label)
        assertEquals("Speaker", AudioRoute.SPEAKER.label)
        assertEquals("Bluetooth", AudioRoute.BLUETOOTH.label)
        assertEquals("Headset", AudioRoute.WIRED_HEADSET.label)
    }

    @Test
    fun liveKitSdkAndComposeVideoClassesResolveCleanly() {
        assertNotNull(Room::class.java)
        assertNotNull(AudioSwitchHandler::class.java)
        assertNotNull(AudioDevice.Speakerphone::class.java)
        assertNotNull(LocalVideoTrack::class.java)
        assertNotNull(LocalVideoTrackOptions(position = CameraPosition.FRONT))
        assertEquals(5, ConnectionQuality.values().size)
        assertEquals(2, CameraPosition.values().size)
        assertNotNull(ScaleType.Fill)
        assertNotNull(RendererType.Texture)
    }
}
