package com.example.call

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.example.data.CallType

/**
 * Runtime permission helpers for LiveKit voice & video calls, Bluetooth audio routing,
 * Android 13+ notifications, and Android 14+ full-screen incoming call intents.
 */
object CallPermissions {

    fun requiredCallPermissions(callType: CallType): List<String> {
        val required = mutableListOf(Manifest.permission.RECORD_AUDIO)
        if (callType == CallType.VIDEO) {
            required.add(Manifest.permission.CAMERA)
        }
        return required
    }

    fun optionalRecommendedPermissions(): List<String> {
        val optional = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            optional.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            optional.add(Manifest.permission.BLUETOOTH_CONNECT)
        }
        return optional
    }

    fun allPermissionsToRequest(callType: CallType): Array<String> =
        (requiredCallPermissions(callType) + optionalRecommendedPermissions())
            .distinct()
            .toTypedArray()

    fun missingRequiredPermissions(context: Context, callType: CallType): List<String> =
        requiredCallPermissions(callType).filter { permission ->
            ContextCompat.checkSelfPermission(context, permission) != PackageManager.PERMISSION_GRANTED
        }

    fun hasRequiredCallPermissions(context: Context, callType: CallType): Boolean =
        missingRequiredPermissions(context, callType).isEmpty()

    fun hasNotificationPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun hasBluetoothConnectPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.BLUETOOTH_CONNECT
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun canUseFullScreenIntent(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return true
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return false
        return nm.canUseFullScreenIntent()
    }

    fun buildFullScreenIntentSettingsIntent(context: Context): Intent? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return null
        return Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
}
