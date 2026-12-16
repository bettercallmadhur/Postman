package com.example

import com.example.data.CallSession
import com.example.data.CallStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CallModelTest {

    @Test
    fun `CallStatus parses both lowercase backend statuses and legacy uppercase statuses`() {
        assertEquals(CallStatus.RINGING, CallStatus.fromRaw("ringing"))
        assertEquals(CallStatus.RINGING, CallStatus.fromRaw("RINGING"))
        assertEquals(CallStatus.ACCEPTED, CallStatus.fromRaw("accepted"))
        assertEquals(CallStatus.ACCEPTED, CallStatus.fromRaw("CONNECTED"))
        assertEquals(CallStatus.REJECTED, CallStatus.fromRaw("rejected"))
        assertEquals(CallStatus.REJECTED, CallStatus.fromRaw("DECLINED"))
        assertEquals(CallStatus.ENDED, CallStatus.fromRaw("ended"))
        assertEquals(CallStatus.MISSED, CallStatus.fromRaw("missed"))
    }

    @Test
    fun `CallSession resolves new backend fields and falls back to legacy fields`() {
        val backendCall = CallSession(
            id = "doc_1",
            callId = "call_1",
            callerUid = "uid_a",
            receiverUid = "uid_b",
            callerName = "Alice",
            receiverName = "Bob",
            conversationId = "conv_1",
            roomName = "postman_call_call_1",
            status = "accepted",
            duration = 65L
        )
        assertEquals("call_1", backendCall.resolvedCallId())
        assertEquals("uid_a", backendCall.resolvedCallerUid())
        assertEquals("uid_b", backendCall.resolvedReceiverUid())
        assertEquals("Bob", backendCall.peerName("uid_a"))
        assertEquals("Alice", backendCall.peerName("uid_b"))
        assertEquals(65L, backendCall.resolvedDurationSeconds())
        assertTrue(backendCall.isActive())

        val legacyCall = CallSession(
            id = "legacy_1",
            callerId = "uid_a",
            calleeId = "uid_b",
            callerName = "Alice",
            calleeName = "Bob",
            status = "DECLINED",
            durationSeconds = 0L
        )
        assertEquals("legacy_1", legacyCall.resolvedCallId())
        assertEquals("uid_a", legacyCall.resolvedCallerUid())
        assertEquals("uid_b", legacyCall.resolvedReceiverUid())
        assertEquals(CallStatus.REJECTED, legacyCall.resolvedStatus())
        assertFalse(legacyCall.isActive())
    }
}
