package com.example.call

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import com.example.MainActivity
import com.example.R
import com.example.data.CallType
import kotlin.math.abs

enum class CallPushEventType(val wireValue: String) {
    INCOMING_CALL("incoming_call"),
    CALL_REJECTED("call_rejected"),
    CALL_MISSED("call_missed"),
    CALL_ENDED("call_ended");

    companion object {
        fun fromRaw(raw: String?): CallPushEventType? =
            entries.firstOrNull { it.wireValue == raw?.trim()?.lowercase() }
    }
}

data class CallPushPayload(
    val eventType: CallPushEventType,
    val callId: String,
    val callerUid: String,
    val callerName: String,
    val receiverUid: String,
    val receiverName: String,
    val conversationId: String,
    val roomName: String,
    val callType: CallType,
    val status: String,
    val endReason: String,
    val sentAtMillis: Long
) {
    fun isStaleIncoming(nowMillis: Long = System.currentTimeMillis()): Boolean {
        if (eventType != CallPushEventType.INCOMING_CALL) return false
        if (sentAtMillis <= 0L) return false
        return (nowMillis - sentAtMillis) > INCOMING_PUSH_TTL_MILLIS
    }

    companion object {
        private const val INCOMING_PUSH_TTL_MILLIS = 55_000L

        fun fromDataMap(data: Map<String, String>): CallPushPayload? {
            val eventType = CallPushEventType.fromRaw(data["eventType"]) ?: return null
            val callId = data["callId"]?.trim().orEmpty()
            if (callId.isBlank()) return null

            return CallPushPayload(
                eventType = eventType,
                callId = callId,
                callerUid = data["callerUid"]?.trim().orEmpty(),
                callerName = data["callerName"]?.trim().orEmpty().ifBlank { "Postman User" },
                receiverUid = data["receiverUid"]?.trim().orEmpty(),
                receiverName = data["receiverName"]?.trim().orEmpty().ifBlank { "Postman User" },
                conversationId = data["conversationId"]?.trim().orEmpty(),
                roomName = data["roomName"]?.trim().orEmpty(),
                callType = CallType.fromRaw(data["callType"]),
                status = data["status"]?.trim().orEmpty(),
                endReason = data["endReason"]?.trim().orEmpty(),
                sentAtMillis = data["sentAtMillis"]?.toLongOrNull() ?: 0L
            )
        }
    }
}

object CallNotificationHelper {

    const val CHANNEL_INCOMING_CALLS = "postman_incoming_calls_v1"
    const val CHANNEL_ACTIVE_CALL = "postman_active_call_v1"
    const val CHANNEL_MISSED_CALLS = "postman_missed_calls_v1"

    const val ACTION_OPEN_CALL = "com.example.call.ACTION_OPEN_CALL"
    const val ACTION_ANSWER_CALL = "com.example.call.ACTION_ANSWER_CALL"
    const val ACTION_DECLINE_CALL = "com.example.call.ACTION_DECLINE_CALL"
    const val ACTION_HANGUP_CALL = "com.example.call.ACTION_HANGUP_CALL"
    const val ACTION_CALLBACK = "com.example.call.ACTION_CALLBACK"
    const val ACTION_OPEN_CALL_HISTORY = "com.example.call.ACTION_OPEN_CALL_HISTORY"

    const val EXTRA_CALL_ID = "extra_call_id"
    const val EXTRA_CALL_TYPE = "extra_call_type"
    const val EXTRA_PEER_UID = "extra_peer_uid"
    const val EXTRA_PEER_NAME = "extra_peer_name"
    const val EXTRA_CONVERSATION_ID = "extra_conversation_id"

    const val ACTIVE_CALL_NOTIFICATION_ID = 42001

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return

        val ringtoneUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        val incomingChannel = NotificationChannel(
            CHANNEL_INCOMING_CALLS,
            context.getString(R.string.channel_incoming_calls_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.channel_incoming_calls_desc)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            enableVibration(true)
            vibrationPattern = longArrayOf(0L, 600L, 400L, 600L)
            setSound(ringtoneUri, audioAttributes)
        }

        val activeChannel = NotificationChannel(
            CHANNEL_ACTIVE_CALL,
            context.getString(R.string.channel_active_call_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = context.getString(R.string.channel_active_call_desc)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            setSound(null, null)
            enableVibration(false)
        }

        val missedChannel = NotificationChannel(
            CHANNEL_MISSED_CALLS,
            context.getString(R.string.channel_missed_calls_name),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = context.getString(R.string.channel_missed_calls_desc)
            lockscreenVisibility = Notification.VISIBILITY_PRIVATE
        }

        manager.createNotificationChannel(incomingChannel)
        manager.createNotificationChannel(activeChannel)
        manager.createNotificationChannel(missedChannel)
    }

    fun showIncomingCallNotification(context: Context, payload: CallPushPayload) {
        ensureChannels(context)
        if (!CallPermissions.hasNotificationPermission(context)) return

        val notifId = incomingNotificationId(payload.callId)

        val fullScreenIntent = Intent(context, MainActivity::class.java).apply {
            action = ACTION_OPEN_CALL
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_CALL_ID, payload.callId)
            putExtra(EXTRA_CALL_TYPE, payload.callType.name)
            putExtra(EXTRA_PEER_UID, payload.callerUid)
            putExtra(EXTRA_PEER_NAME, payload.callerName)
            putExtra(EXTRA_CONVERSATION_ID, payload.conversationId)
        }
        val fullScreenPi = PendingIntent.getActivity(
            context,
            requestCodeFor(payload.callId, 1),
            fullScreenIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val answerIntent = Intent(context, MainActivity::class.java).apply {
            action = ACTION_ANSWER_CALL
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_CALL_ID, payload.callId)
            putExtra(EXTRA_CALL_TYPE, payload.callType.name)
            putExtra(EXTRA_PEER_UID, payload.callerUid)
            putExtra(EXTRA_PEER_NAME, payload.callerName)
            putExtra(EXTRA_CONVERSATION_ID, payload.conversationId)
        }
        val answerPi = PendingIntent.getActivity(
            context,
            requestCodeFor(payload.callId, 2),
            answerIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val declineIntent = Intent(context, CallNotificationActionReceiver::class.java).apply {
            action = ACTION_DECLINE_CALL
            putExtra(EXTRA_CALL_ID, payload.callId)
        }
        val declinePi = PendingIntent.getBroadcast(
            context,
            requestCodeFor(payload.callId, 3),
            declineIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val callerPerson = Person.Builder()
            .setName(payload.callerName)
            .setKey(payload.callerUid.ifBlank { payload.callId })
            .setImportant(true)
            .build()

        val smallIcon = if (payload.callType == CallType.VIDEO) {
            R.drawable.ic_videocam_notification
        } else {
            R.drawable.ic_call_notification
        }
        val callLabel = if (payload.callType == CallType.VIDEO) {
            "Incoming video call"
        } else {
            "Incoming voice call"
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_INCOMING_CALLS)
            .setSmallIcon(smallIcon)
            .setContentTitle(payload.callerName)
            .setContentText(callLabel)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setContentIntent(fullScreenPi)
            .setFullScreenIntent(fullScreenPi, true)
            .setTimeoutAfter(50_000L)
            .addPerson(callerPerson)
            .setStyle(
                NotificationCompat.CallStyle.forIncomingCall(
                    callerPerson,
                    declinePi,
                    answerPi
                )
            )
            .build()

        NotificationManagerCompat.from(context).notify(notifId, notification)
    }

    fun cancelIncomingCallNotification(context: Context, callId: String) {
        if (callId.isBlank()) return
        NotificationManagerCompat.from(context).cancel(incomingNotificationId(callId))
    }

    fun showMissedCallNotification(context: Context, payload: CallPushPayload) {
        ensureChannels(context)
        cancelIncomingCallNotification(context, payload.callId)
        if (!CallPermissions.hasNotificationPermission(context)) return

        val historyIntent = Intent(context, MainActivity::class.java).apply {
            action = ACTION_OPEN_CALL_HISTORY
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_CALL_ID, payload.callId)
        }
        val historyPi = PendingIntent.getActivity(
            context,
            requestCodeFor(payload.callId, 4),
            historyIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val callbackIntent = Intent(context, MainActivity::class.java).apply {
            action = ACTION_CALLBACK
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_CALL_ID, payload.callId)
            putExtra(EXTRA_PEER_UID, payload.callerUid)
            putExtra(EXTRA_PEER_NAME, payload.callerName)
            putExtra(EXTRA_CALL_TYPE, payload.callType.name)
            putExtra(EXTRA_CONVERSATION_ID, payload.conversationId)
        }
        val callbackPi = PendingIntent.getActivity(
            context,
            requestCodeFor(payload.callId, 5),
            callbackIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val label = if (payload.callType == CallType.VIDEO) "Missed video call" else "Missed voice call"

        val notification = NotificationCompat.Builder(context, CHANNEL_MISSED_CALLS)
            .setSmallIcon(R.drawable.ic_call_missed_notification)
            .setContentTitle(label)
            .setContentText(payload.callerName)
            .setCategory(NotificationCompat.CATEGORY_MISSED_CALL)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(historyPi)
            .addAction(
                R.drawable.ic_call_notification,
                "Call back",
                callbackPi
            )
            .build()

        NotificationManagerCompat.from(context).notify(missedNotificationId(payload.callId), notification)
    }

    fun showCallEndedNotificationIfUseful(context: Context, payload: CallPushPayload) {
        cancelIncomingCallNotification(context, payload.callId)
        if (payload.endReason == "cancelled" || payload.endReason == "unanswered") {
            showMissedCallNotification(context, payload)
        }
    }

    fun buildActiveCallNotification(
        context: Context,
        callId: String,
        peerName: String,
        callType: CallType
    ): Notification {
        ensureChannels(context)

        val openCallIntent = Intent(context, MainActivity::class.java).apply {
            action = ACTION_OPEN_CALL
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_CALL_ID, callId)
            putExtra(EXTRA_CALL_TYPE, callType.name)
            putExtra(EXTRA_PEER_NAME, peerName)
        }
        val openCallPi = PendingIntent.getActivity(
            context,
            requestCodeFor(callId, 6),
            openCallIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val hangupIntent = Intent(context, CallNotificationActionReceiver::class.java).apply {
            action = ACTION_HANGUP_CALL
            putExtra(EXTRA_CALL_ID, callId)
        }
        val hangupPi = PendingIntent.getBroadcast(
            context,
            requestCodeFor(callId, 7),
            hangupIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val peerPerson = Person.Builder()
            .setName(peerName.ifBlank { "Postman Call" })
            .setImportant(true)
            .build()

        val smallIcon = if (callType == CallType.VIDEO) {
            R.drawable.ic_videocam_notification
        } else {
            R.drawable.ic_call_notification
        }
        val statusText = if (callType == CallType.VIDEO) {
            "Ongoing Postman video call"
        } else {
            "Ongoing Postman voice call"
        }

        return NotificationCompat.Builder(context, CHANNEL_ACTIVE_CALL)
            .setSmallIcon(smallIcon)
            .setContentTitle(peerName.ifBlank { "Postman Call" })
            .setContentText(statusText)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setUsesChronometer(true)
            .setContentIntent(openCallPi)
            .addPerson(peerPerson)
            .setStyle(
                NotificationCompat.CallStyle.forOngoingCall(
                    peerPerson,
                    hangupPi
                )
            )
            .build()
    }

    fun incomingNotificationId(callId: String): Int =
        10_000 + abs(callId.hashCode() % 10_000)

    fun missedNotificationId(callId: String): Int =
        25_000 + abs(callId.hashCode() % 10_000)

    private fun requestCodeFor(callId: String, salt: Int): Int =
        abs(callId.hashCode() * 31 + salt)
}
