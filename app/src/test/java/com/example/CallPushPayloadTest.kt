package com.example

import com.example.call.CallNotificationHelper
import com.example.call.CallPushEventType
import com.example.call.CallPushPayload
import com.example.data.CallType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CallPushPayloadTest {

    @Test
    fun parsesValidIncomingVideoCallPayload() {
        val now = 1_700_000_000_000L
        val payload = CallPushPayload.fromDataMap(
            mapOf(
                "eventType" to "incoming_call",
                "callId" to "call_abc_123",
                "callerUid" to "uid_alice",
                "callerName" to "Alice",
                "receiverUid" to "uid_bob",
                "receiverName" to "Bob",
                "conversationId" to "conv_1",
                "roomName" to "postman_call_abc_123",
                "callType" to "VIDEO",
                "status" to "ringing",
                "sentAtMillis" to (now - 10_000L).toString()
            )
        )

        assertNotNull(payload)
        assertEquals(CallPushEventType.INCOMING_CALL, payload?.eventType)
        assertEquals("call_abc_123", payload?.callId)
        assertEquals("Alice", payload?.callerName)
        assertEquals(CallType.VIDEO, payload?.callType)
        assertFalse(payload?.isStaleIncoming(now) ?: true)
    }

    @Test
    fun detectsStaleIncomingCallPush() {
        val now = 1_700_000_100_000L
        val payload = CallPushPayload.fromDataMap(
            mapOf(
                "eventType" to "incoming_call",
                "callId" to "call_old",
                "callType" to "VOICE",
                "sentAtMillis" to (now - 75_000L).toString()
            )
        )
        assertNotNull(payload)
        assertTrue(payload!!.isStaleIncoming(now))
    }

    @Test
    fun rejectsMalformedOrMissingCallIdPayloads() {
        assertNull(CallPushPayload.fromDataMap(mapOf("eventType" to "unknown_event", "callId" to "1")))
        assertNull(CallPushPayload.fromDataMap(mapOf("eventType" to "call_missed", "callId" to "")))
        assertNull(CallPushPayload.fromDataMap(emptyMap()))
    }

    @Test
    fun missedAndIncomingNotificationIdsStayDistinct() {
        val incomingId = CallNotificationHelper.incomingNotificationId("call_xyz")
        val missedId = CallNotificationHelper.missedNotificationId("call_xyz")
        assertNotEquals(incomingId, missedId)
        assertTrue(incomingId in 10_000 until 20_000)
        assertTrue(missedId in 25_000 until 35_000)
    }
}
