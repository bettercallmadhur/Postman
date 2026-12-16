package com.example.ui.screens

import androidx.compose.runtime.Composable
import com.example.data.CallSession
import com.example.data.CallType
import com.example.data.DirectoryProfile
import com.example.data.UiState
import com.example.ui.screens.call.CallHistoryScreen

@Composable
fun CallsScreen(
    currentUserId: String,
    callsState: UiState<List<CallSession>>,
    directoryProfiles: List<DirectoryProfile>,
    lastCallsViewedAtMillis: Long = 0L,
    onStartCall: (String, String, CallType) -> Unit,
    onDeleteCall: (String) -> Unit,
    onOpenChat: ((String) -> Unit)? = null
) {
    CallHistoryScreen(
        currentUserId = currentUserId,
        callsState = callsState,
        directoryProfiles = directoryProfiles,
        lastCallsViewedAtMillis = lastCallsViewedAtMillis,
        onStartCall = onStartCall,
        onDeleteCall = onDeleteCall,
        onOpenChat = onOpenChat
    )
}
