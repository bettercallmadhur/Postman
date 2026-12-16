package com.example

import com.example.data.CallSession
import com.example.data.CallType
import com.example.ui.screens.call.CallHistoryFilter
import com.example.ui.screens.call.countMissedCalls
import com.example.ui.screens.call.countUnseenMissedCalls
import com.example.ui.screens.call.filterCallHistory
import com.example.ui.screens.call.formatCallHistoryDirectionAndStatus
import com.google.firebase.Timestamp
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Date

class CallHistoryFilterTest {

    private val uidMe = "uid_me"
    private val uidPeer = "uid_peer"

    private val sampleCalls = listOf(
        CallSession(
            id = "c1",
            callId = "c1",
            callerUid = uidPeer,
            receiverUid = uidMe,
            callType = CallType.VOICE.name,
            status = "missed",
            endedAt = Timestamp(Date(10_000L))
        ),
        CallSession(
            id = "c2",
            callId = "c2",
            callerUid = uidMe,
            receiverUid = uidPeer,
            callType = CallType.VIDEO.name,
            status = "ended",
            duration = 95L,
            endedAt = Timestamp(Date(20_000L))
        ),
        CallSession(
            id = "c3",
            callId = "c3",
            callerUid = uidPeer,
            receiverUid = uidMe,
            callType = CallType.VIDEO.name,
            status = "missed",
            endedAt = Timestamp(Date(30_000L))
        ),
        CallSession(
            id = "c4",
            callId = "c4",
            callerUid = uidMe,
            receiverUid = uidPeer,
            callType = CallType.VOICE.name,
            status = "rejected",
            endedAt = Timestamp(Date(40_000L))
        )
    )

    @Test
    fun filtersAllMissedVoiceAndVideoAccurately() {
        assertEquals(4, filterCallHistory(sampleCalls, CallHistoryFilter.ALL, uidMe).size)
        assertEquals(2, filterCallHistory(sampleCalls, CallHistoryFilter.MISSED, uidMe).size)
        assertEquals(2, filterCallHistory(sampleCalls, CallHistoryFilter.VOICE, uidMe).size)
        assertEquals(2, filterCallHistory(sampleCalls, CallHistoryFilter.VIDEO, uidMe).size)
    }

    @Test
    fun countsTotalAndUnseenMissedCallsCorrectly() {
        assertEquals(2, countMissedCalls(sampleCalls, uidMe))
        assertEquals(2, countUnseenMissedCalls(sampleCalls, uidMe, lastViewedAtMillis = 0L))
        assertEquals(1, countUnseenMissedCalls(sampleCalls, uidMe, lastViewedAtMillis = 15_000L))
        assertEquals(0, countUnseenMissedCalls(sampleCalls, uidMe, lastViewedAtMillis = 35_000L))
    }

    @Test
    fun formatsDirectionAndStatusLabelsClearly() {
        assertEquals("Missed Voice", formatCallHistoryDirectionAndStatus(sampleCalls[0], uidMe))
        assertEquals("Outgoing Video", formatCallHistoryDirectionAndStatus(sampleCalls[1], uidMe))
        assertEquals("Missed Video", formatCallHistoryDirectionAndStatus(sampleCalls[2], uidMe))
        assertEquals("Declined Voice", formatCallHistoryDirectionAndStatus(sampleCalls[3], uidMe))
    }
}
