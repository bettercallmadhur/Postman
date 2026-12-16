package com.example

import com.example.call.Base64Codec
import com.example.call.CallE2eeCrypto
import com.example.call.LiveKitCallUiState
import io.livekit.android.e2ee.BaseKeyProvider
import io.livekit.android.e2ee.E2EEOptions
import io.livekit.android.e2ee.E2EEState
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CallE2eeKeyManagerTest {

    @Test
    fun ecdhHkdfDerivationProducesIdenticalKeysAndSasForBothParticipants() {
        val alicePair = CallE2eeCrypto.generateEphemeralKeyPair()
        val bobPair = CallE2eeCrypto.generateEphemeralKeyPair()

        val alicePubB64 = CallE2eeCrypto.encodePublicKeyBase64(alicePair.public)
        val bobPubB64 = CallE2eeCrypto.encodePublicKeyBase64(bobPair.public)

        val aliceDerived = CallE2eeCrypto.deriveCallKeyMaterial(
            localPrivateKey = alicePair.private,
            remotePublicKeyBase64 = bobPubB64,
            callId = "call_12345",
            roomName = "postman_call_12345",
            peerDeviceFingerprint = "11:22:33:44:55:66"
        )
        val bobDerived = CallE2eeCrypto.deriveCallKeyMaterial(
            localPrivateKey = bobPair.private,
            remotePublicKeyBase64 = alicePubB64,
            callId = "call_12345",
            roomName = "postman_call_12345",
            peerDeviceFingerprint = "AA:BB:CC:DD:EE:FF"
        )

        assertEquals(aliceDerived.mediaKey, bobDerived.mediaKey)
        assertEquals(aliceDerived.verificationCode, bobDerived.verificationCode)
        assertTrue(aliceDerived.mediaKey.isNotBlank())
        assertTrue(Regex("^\\d{3} \\d{3}$").matches(aliceDerived.verificationCode))
    }

    @Test
    fun ecdhHkdfEnforcesDomainSeparationPerCallAndRoom() {
        val alicePair = CallE2eeCrypto.generateEphemeralKeyPair()
        val bobPair = CallE2eeCrypto.generateEphemeralKeyPair()
        val bobPubB64 = CallE2eeCrypto.encodePublicKeyBase64(bobPair.public)

        val callA = CallE2eeCrypto.deriveCallKeyMaterial(
            localPrivateKey = alicePair.private,
            remotePublicKeyBase64 = bobPubB64,
            callId = "call_A",
            roomName = "postman_room_A"
        )
        val callB = CallE2eeCrypto.deriveCallKeyMaterial(
            localPrivateKey = alicePair.private,
            remotePublicKeyBase64 = bobPubB64,
            callId = "call_B",
            roomName = "postman_room_B"
        )

        assertNotEquals(callA.mediaKey, callB.mediaKey)
        assertNotEquals(callA.verificationCode, callB.verificationCode)
    }

    @Test
    fun base64CodecRoundtripsBinaryPayloads() {
        val sample = ByteArray(47) { idx -> (idx * 7 + 13).toByte() }
        val stdEncoded = Base64Codec.encode(sample)
        val urlEncoded = Base64Codec.encodeUrlNoPad(sample)

        assertArrayEquals(sample, Base64Codec.decode(stdEncoded))
        assertArrayEquals(sample, Base64Codec.decode(urlEncoded))
        assertFalse(urlEncoded.contains("="))
        assertFalse(urlEncoded.contains("+"))
        assertFalse(urlEncoded.contains("/"))
    }

    @Test
    fun liveKitE2eeOptionsAndDefaultUiStateRemainHonest() {
        val defaults = LiveKitCallUiState()
        assertFalse(defaults.isE2eeEnabled)
        assertEquals("DTLS-SRTP Transport", defaults.e2eeStateLabel)
        assertFalse(defaults.isNetworkOffline)
        assertFalse(defaults.isVideoPausedForBackground)

        // Verify LiveKit SDK E2EE types resolve cleanly on classpath without native JNI init
        assertNotNull(BaseKeyProvider::class.java)
        assertNotNull(E2EEOptions::class.java)
        assertEquals(E2EEState.OK, E2EEState.valueOf("OK"))
    }
}
