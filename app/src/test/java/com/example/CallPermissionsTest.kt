package com.example

import android.Manifest
import com.example.call.CallPermissions
import com.example.data.CallType
import io.livekit.android.LiveKit
import io.livekit.android.e2ee.E2EEManager
import io.livekit.android.room.Room
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CallPermissionsTest {

    @Test
    fun `voice call requires microphone only while video call requires microphone and camera`() {
        val voice = CallPermissions.requiredCallPermissions(CallType.VOICE)
        assertEquals(listOf(Manifest.permission.RECORD_AUDIO), voice)

        val video = CallPermissions.requiredCallPermissions(CallType.VIDEO)
        assertEquals(listOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA), video)
    }

    @Test
    fun `allPermissionsToRequest always includes required call permissions without duplicates`() {
        val voicePerms = CallPermissions.allPermissionsToRequest(CallType.VOICE).toList()
        assertTrue(voicePerms.contains(Manifest.permission.RECORD_AUDIO))
        assertEquals(voicePerms.distinct().size, voicePerms.size)

        val videoPerms = CallPermissions.allPermissionsToRequest(CallType.VIDEO).toList()
        assertTrue(videoPerms.contains(Manifest.permission.RECORD_AUDIO))
        assertTrue(videoPerms.contains(Manifest.permission.CAMERA))
        assertEquals(videoPerms.distinct().size, videoPerms.size)
    }

    @Test
    fun `manifest declares livekit calling and foreground service permissions`() {
        val manifestFile = listOf(
            File("src/main/AndroidManifest.xml"),
            File("app/src/main/AndroidManifest.xml")
        ).firstOrNull { it.exists() }

        assertNotNull("AndroidManifest.xml should exist for test inspection", manifestFile)
        val xml = manifestFile!!.readText()

        val expectedPermissions = listOf(
            "android.permission.INTERNET",
            "android.permission.ACCESS_NETWORK_STATE",
            "android.permission.RECORD_AUDIO",
            "android.permission.CAMERA",
            "android.permission.MODIFY_AUDIO_SETTINGS",
            "android.permission.BLUETOOTH",
            "android.permission.BLUETOOTH_CONNECT",
            "android.permission.POST_NOTIFICATIONS",
            "android.permission.FOREGROUND_SERVICE",
            "android.permission.FOREGROUND_SERVICE_MICROPHONE",
            "android.permission.FOREGROUND_SERVICE_CAMERA",
            "android.permission.USE_FULL_SCREEN_INTENT",
            "android.permission.WAKE_LOCK"
        )
        expectedPermissions.forEach { permission ->
            assertTrue("Missing $permission in AndroidManifest.xml", xml.contains(permission))
        }
    }

    @Test
    fun `livekit sdk core and e2ee classes resolve on classpath`() {
        assertNotNull(LiveKit::class.java)
        assertNotNull(Room::class.java)
        assertNotNull(E2EEManager::class.java)
    }
}
