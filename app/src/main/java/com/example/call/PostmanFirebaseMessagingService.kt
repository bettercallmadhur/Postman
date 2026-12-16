package com.example.call

import android.util.Log
import com.example.R
import com.example.data.DeviceKeyManager
import com.example.data.PostmanRepository
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Receives high-priority data-only FCM call signaling pushes (incoming calls,
 * missed calls, rejections, and call ends) and keeps device FCM tokens synced.
 */
class PostmanFirebaseMessagingService : FirebaseMessagingService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        val user = Firebase.auth.currentUser ?: return
        val cleanToken = token.trim()
        if (cleanToken.length < 20) return

        serviceScope.launch {
            try {
                val databaseId = getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                val deviceId = DeviceKeyManager.currentDeviceId(user.uid)
                PostmanRepository(db).upsertFcmToken(deviceId, cleanToken).onFailure { err ->
                    Log.w(TAG, "Failed syncing refreshed FCM token", err)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Error handling onNewToken", e)
            }
        }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        if (message.data.isEmpty()) return

        val payload = CallPushPayload.fromDataMap(message.data) ?: return
        val currentUid = Firebase.auth.currentUser?.uid
        if (currentUid.isNullOrBlank()) {
            Log.d(TAG, "Ignoring call push ${payload.eventType} while signed out")
            return
        }

        // Prevent cross-account leakage on shared devices
        if (payload.receiverUid.isNotBlank() &&
            payload.callerUid.isNotBlank() &&
            currentUid != payload.receiverUid &&
            currentUid != payload.callerUid
        ) {
            return
        }

        when (payload.eventType) {
            CallPushEventType.INCOMING_CALL -> {
                if (payload.receiverUid.isNotBlank() && payload.receiverUid != currentUid) return
                if (payload.isStaleIncoming()) {
                    Log.d(TAG, "Ignoring stale incoming call push for ${payload.callId}")
                    return
                }
                CallNotificationHelper.showIncomingCallNotification(applicationContext, payload)
            }

            CallPushEventType.CALL_MISSED -> {
                if (payload.receiverUid.isBlank() || payload.receiverUid == currentUid) {
                    CallNotificationHelper.showMissedCallNotification(applicationContext, payload)
                } else {
                    CallNotificationHelper.cancelIncomingCallNotification(applicationContext, payload.callId)
                }
            }

            CallPushEventType.CALL_REJECTED -> {
                CallNotificationHelper.cancelIncomingCallNotification(applicationContext, payload.callId)
            }

            CallPushEventType.CALL_ENDED -> {
                ActiveCallForegroundService.stop(applicationContext)
                if (payload.receiverUid.isBlank() || payload.receiverUid == currentUid) {
                    CallNotificationHelper.showCallEndedNotificationIfUseful(applicationContext, payload)
                } else {
                    CallNotificationHelper.cancelIncomingCallNotification(applicationContext, payload.callId)
                }
            }
        }
    }

    private companion object {
        const val TAG = "PostmanFcmService"
    }
}
