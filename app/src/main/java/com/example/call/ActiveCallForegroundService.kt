package com.example.call

import android.Manifest
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.data.CallType

/**
 * Native foreground service keeping active LiveKit voice/video streams and audio routing
 * alive reliably across backgrounding and locked screens on Android 8–16+.
 */
class ActiveCallForegroundService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        val callId = intent?.getStringExtra(CallNotificationHelper.EXTRA_CALL_ID).orEmpty()
        if (callId.isBlank()) {
            stopSelf()
            return START_NOT_STICKY
        }

        val hasMicPermission = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        if (!hasMicPermission) {
            Log.w(TAG, "Cannot start active call foreground service without RECORD_AUDIO")
            stopSelf()
            return START_NOT_STICKY
        }

        val peerName = intent?.getStringExtra(CallNotificationHelper.EXTRA_PEER_NAME).orEmpty()
        val callType = CallType.fromRaw(intent?.getStringExtra(CallNotificationHelper.EXTRA_CALL_TYPE))
        val notification = CallNotificationHelper.buildActiveCallNotification(
            context = this,
            callId = callId,
            peerName = peerName,
            callType = callType
        )

        val foregroundType = resolveForegroundServiceType(callType)

        try {
            ServiceCompat.startForeground(
                this,
                CallNotificationHelper.ACTIVE_CALL_NOTIFICATION_ID,
                notification,
                foregroundType
            )
        } catch (se: SecurityException) {
            Log.e(TAG, "SecurityException starting foreground call service", se)
            stopSelf()
        } catch (e: Exception) {
            Log.e(TAG, "Failed starting foreground call service", e)
            stopSelf()
        }

        return START_NOT_STICKY
    }

    private fun resolveForegroundServiceType(callType: CallType): Int {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            return 0
        }
        var types = ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        if (callType == CallType.VIDEO) {
            val hasCamera = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED
            if (hasCamera) {
                types = types or ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
            }
        }
        return types
    }

    companion object {
        private const val TAG = "ActiveCallFgService"
        private const val ACTION_START = "com.example.call.ACTION_START_ACTIVE_CALL"
        private const val ACTION_STOP = "com.example.call.ACTION_STOP_ACTIVE_CALL"

        fun start(context: Context, callId: String, peerName: String, callType: CallType) {
            if (callId.isBlank()) return
            val hasMic = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (!hasMic) return

            val intent = Intent(context, ActiveCallForegroundService::class.java).apply {
                action = ACTION_START
                putExtra(CallNotificationHelper.EXTRA_CALL_ID, callId)
                putExtra(CallNotificationHelper.EXTRA_PEER_NAME, peerName)
                putExtra(CallNotificationHelper.EXTRA_CALL_TYPE, callType.name)
            }
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (e: Exception) {
                Log.w(TAG, "Unable to start foreground service", e)
            }
        }

        fun stop(context: Context) {
            try {
                val intent = Intent(context, ActiveCallForegroundService::class.java).apply {
                    action = ACTION_STOP
                }
                context.stopService(intent)
            } catch (_: Exception) {
            }
        }
    }
}
