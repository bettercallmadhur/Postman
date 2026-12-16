package com.example.call

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Handles background notification action taps (Decline incoming call, Hang Up active call)
 * without forcing the user interface to launch.
 */
class CallNotificationActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val callId = intent.getStringExtra(CallNotificationHelper.EXTRA_CALL_ID).orEmpty()
        if (callId.isBlank()) return

        val appContext = context.applicationContext
        val pendingResult = goAsync()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        scope.launch {
            try {
                CallNotificationHelper.cancelIncomingCallNotification(appContext, callId)
                val user = Firebase.auth.currentUser
                if (user == null) {
                    Log.w(TAG, "Ignoring call notification action $action while signed out")
                    return@launch
                }

                val client = CallFunctionsClient(appContext)
                when (action) {
                    CallNotificationHelper.ACTION_DECLINE_CALL -> {
                        client.rejectCall(callId).onFailure { err ->
                            Log.w(TAG, "rejectCall from notification failed for $callId", err)
                        }
                    }

                    CallNotificationHelper.ACTION_HANGUP_CALL -> {
                        ActiveCallForegroundService.stop(appContext)
                        client.endCall(callId, "notification_hangup").onFailure { err ->
                            Log.w(TAG, "endCall from notification failed for $callId", err)
                        }
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    private companion object {
        const val TAG = "CallNotifActionRx"
    }
}
