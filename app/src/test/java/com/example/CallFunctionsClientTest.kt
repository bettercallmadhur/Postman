package com.example

import com.example.call.CallBackendJsonCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CallFunctionsClientTest {

    @Test
    fun resolveEndpointAndConfigDetectionWorkForHttpsUrls() {
        assertFalse(CallBackendJsonCodec.isStandaloneServerConfigured(""))
        assertFalse(CallBackendJsonCodec.isStandaloneServerConfigured("   "))
        assertTrue(CallBackendJsonCodec.isStandaloneServerConfigured("https://postman-calls.onrender.com"))
        assertTrue(CallBackendJsonCodec.isStandaloneServerConfigured("http://10.0.2.2:8080"))

        assertEquals(
            "https://postman-calls.onrender.com/api/calls/startCall",
            CallBackendJsonCodec.resolveEndpointUrl("https://postman-calls.onrender.com/", "startCall")
        )
    }

    @Test
    fun parseEnvelopeExtractsResultAndStructuredErrors() {
        val okJson = """{"result":{"callId":"c1","roomName":"postman_call_c1","duration":42}}"""
        val okRes = CallBackendJsonCodec.parseEnvelope(200, okJson)
        assertTrue(okRes.isSuccess)
        val map = okRes.getOrThrow()
        assertEquals("c1", map["callId"])
        assertEquals(42, (map["duration"] as Number).toInt())

        val errJson = """{"error":{"code":"failed-precondition","message":"Recipient is currently busy on another call."}}"""
        val errRes = CallBackendJsonCodec.parseEnvelope(412, errJson)
        assertTrue(errRes.isFailure)
        assertEquals(
            "Recipient is currently busy on another call.",
            errRes.exceptionOrNull()?.message
        )

        val encoded = CallBackendJsonCodec.encodeJsonObject(
            mapOf("callId" to "c1", "endReason" to "hang\"up")
        )
        assertEquals("""{"callId":"c1","endReason":"hang\"up"}""", encoded)
    }
}
