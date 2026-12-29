package com.example.calls

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.example.R

/**
 * Foreground service keeping voice/video calls alive with microphone|camera FGS types,
 * ongoing call notification, and proximity screen-off wake lock for earpiece voice calls.
 */
class ActiveCallForegroundService : Service() {

    private var proximityWakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                val fromNotification = intent.getBooleanExtra("from_notification", false)
                if (fromNotification) {
                    runCatching {
                        sendBroadcast(Intent(ACTION_END_CALL_BROADCAST).setPackage(packageName))
                    }
                }
                releaseProximityLock()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_UPDATE_PROXIMITY -> {
                val enable = intent.getBooleanExtra(EXTRA_ENABLE_PROXIMITY, false)
                updateProximityLock(enable)
                return START_STICKY
            }
        }

        val peerName = intent?.getStringExtra(EXTRA_PEER_NAME)?.ifBlank { "Social India Call" } ?: "Social India Call"
        val isVideo = intent?.getBooleanExtra(EXTRA_IS_VIDEO, false) ?: false
        val statusLabel = intent?.getStringExtra(EXTRA_STATUS)?.ifBlank { "In call" } ?: "In call"
        val enableProximity = intent?.getBooleanExtra(EXTRA_ENABLE_PROXIMITY, !isVideo) ?: !isVideo

        createChannel()
        val notif = buildNotification(peerName, isVideo, statusLabel)

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val fgsTypes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    var types = 0
                    val hasMic = checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) ==
                        android.content.pm.PackageManager.PERMISSION_GRANTED
                    val hasCam = checkSelfPermission(android.Manifest.permission.CAMERA) ==
                        android.content.pm.PackageManager.PERMISSION_GRANTED
                    if (hasMic) types = types or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                    if (isVideo && hasCam) types = types or ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
                    types
                } else {
                    0
                }
                if (fgsTypes != 0) {
                    startForeground(NOTIFICATION_ID, notif, fgsTypes)
                } else if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    startForeground(NOTIFICATION_ID, notif)
                } else {
                    android.util.Log.w("ActiveCallFGS", "Skipping typed FGS start on API 34+ until mic/camera permission granted")
                    stopSelf()
                    return START_NOT_STICKY
                }
            } else {
                startForeground(NOTIFICATION_ID, notif)
            }
        } catch (se: SecurityException) {
            android.util.Log.w("ActiveCallFGS", "FGS start blocked: ${se.message}")
            stopSelf()
            return START_NOT_STICKY
        }

        updateProximityLock(enableProximity)
        return START_STICKY
    }

    private fun updateProximityLock(enable: Boolean) {
        if (!enable) {
            releaseProximityLock()
            return
        }
        try {
            if (proximityWakeLock == null) {
                val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
                if (pm.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK)) {
                    proximityWakeLock = pm.newWakeLock(
                        PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK,
                        "socialindia:CallProximityLock"
                    )
                }
            }
            proximityWakeLock?.let { wl ->
                if (!wl.isHeld) wl.acquire(2 * 60 * 60 * 1000L)
            }
        } catch (_: Throwable) {}
    }

    private fun releaseProximityLock() {
        try {
            proximityWakeLock?.let { if (it.isHeld) it.release() }
            proximityWakeLock = null
        } catch (_: Throwable) {}
    }

    override fun onDestroy() {
        releaseProximityLock()
        super.onDestroy()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val mgr = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val existing = mgr.getNotificationChannel(CHANNEL_ID)
            if (existing == null) {
                val ch = NotificationChannel(
                    CHANNEL_ID,
                    "Active Calls",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Keeps ongoing voice and video calls connected"
                    setSound(null, null)
                }
                mgr.createNotificationChannel(ch)
            }
        }
    }

    private fun buildNotification(peerName: String, isVideo: Boolean, statusLabel: String): Notification {
        val openIntent = Intent(this, Class.forName("com.example.MainActivity")).apply {
            this.flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val piFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val openPending = PendingIntent.getActivity(this, 1001, openIntent, piFlags)

        val endIntent = Intent(this, ActiveCallForegroundService::class.java).apply {
            action = ACTION_STOP
            putExtra("from_notification", true)
        }
        val endPending = PendingIntent.getService(this, 1002, endIntent, piFlags)

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(com.example.R.drawable.ic_notification)
            .setContentTitle(peerName)
            .setContentText("${if (isVideo) "Video Call" else "Voice Call"} • $statusLabel")
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openPending)
            .addAction(0, "Return", openPending)
            .addAction(0, "End Call", endPending)
            .build()
    }

    companion object {
        const val CHANNEL_ID = "social_india_active_call"
        const val NOTIFICATION_ID = 49101
        const val ACTION_START = "com.example.calls.ACTION_START"
        const val ACTION_STOP = "com.example.calls.ACTION_STOP"
        const val ACTION_END_CALL_BROADCAST = "com.example.calls.ACTION_END_CALL"
        const val ACTION_UPDATE_PROXIMITY = "com.example.calls.ACTION_UPDATE_PROXIMITY"
        const val EXTRA_PEER_NAME = "peer_name"
        const val EXTRA_IS_VIDEO = "is_video"
        const val EXTRA_STATUS = "status"
        const val EXTRA_ENABLE_PROXIMITY = "enable_proximity"

        fun start(context: Context, peerName: String, isVideo: Boolean, status: String = "Connected") {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val hasMic = context.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) ==
                    android.content.pm.PackageManager.PERMISSION_GRANTED
                val hasCam = context.checkSelfPermission(android.Manifest.permission.CAMERA) ==
                    android.content.pm.PackageManager.PERMISSION_GRANTED
                if (!hasMic && !(isVideo && hasCam)) {
                    android.util.Log.w("ActiveCallFGS", "Deferring FGS start until mic/camera permission granted")
                    return
                }
            }
            runCatching {
                val intent = Intent(context, ActiveCallForegroundService::class.java).apply {
                    action = ACTION_START
                    putExtra(EXTRA_PEER_NAME, peerName)
                    putExtra(EXTRA_IS_VIDEO, isVideo)
                    putExtra(EXTRA_STATUS, status)
                    putExtra(EXTRA_ENABLE_PROXIMITY, !isVideo)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }
        }

        fun updateProximity(context: Context, enableProximity: Boolean) {
            runCatching {
                val intent = Intent(context, ActiveCallForegroundService::class.java).apply {
                    action = ACTION_UPDATE_PROXIMITY
                    putExtra(EXTRA_ENABLE_PROXIMITY, enableProximity)
                }
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            runCatching {
                val intent = Intent(context, ActiveCallForegroundService::class.java).apply {
                    action = ACTION_STOP
                }
                context.startService(intent)
            }
        }
    }
}

enum class CallAudioRoute { EARPIECE, SPEAKER, BLUETOOTH }

object CallAudioRouter {
    fun isBluetoothAvailable(context: Context): Boolean {
        return try {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val hasBtPermission = androidx.core.content.ContextCompat.checkSelfPermission(
                    context,
                    android.Manifest.permission.BLUETOOTH_CONNECT
                ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                if (!hasBtPermission) return false
                am.availableCommunicationDevices.any {
                    it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                        it.type == AudioDeviceInfo.TYPE_BLE_HEADSET
                }
            } else {
                @Suppress("DEPRECATION")
                am.isBluetoothScoAvailableOffCall &&
                    BluetoothAdapter.getDefaultAdapter()?.getProfileConnectionState(BluetoothProfile.HEADSET) == BluetoothAdapter.STATE_CONNECTED
            }
        } catch (_: Throwable) {
            false
        }
    }

    fun applyRoute(context: Context, route: CallAudioRoute) {
        try {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
            am.mode = AudioManager.MODE_IN_COMMUNICATION
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val desiredType = when (route) {
                    CallAudioRoute.SPEAKER -> AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                    CallAudioRoute.EARPIECE -> AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
                    CallAudioRoute.BLUETOOTH -> AudioDeviceInfo.TYPE_BLUETOOTH_SCO
                }
                val device = am.availableCommunicationDevices.firstOrNull { it.type == desiredType }
                    ?: if (route == CallAudioRoute.BLUETOOTH) {
                        am.availableCommunicationDevices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BLE_HEADSET }
                    } else null
                if (device != null) {
                    am.setCommunicationDevice(device)
                }
            }
            @Suppress("DEPRECATION")
            when (route) {
                CallAudioRoute.SPEAKER -> {
                    am.isBluetoothScoOn = false
                    am.isSpeakerphoneOn = true
                }
                CallAudioRoute.EARPIECE -> {
                    am.isBluetoothScoOn = false
                    am.isSpeakerphoneOn = false
                }
                CallAudioRoute.BLUETOOTH -> {
                    am.isSpeakerphoneOn = false
                    am.isBluetoothScoOn = true
                    runCatching { am.startBluetoothSco() }
                }
            }
        } catch (_: Throwable) {}
    }

    fun restoreNormal(context: Context) {
        try {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                runCatching { am.clearCommunicationDevice() }
            }
            @Suppress("DEPRECATION")
            runCatching { am.stopBluetoothSco() }
            @Suppress("DEPRECATION")
            am.isBluetoothScoOn = false
            @Suppress("DEPRECATION")
            am.isSpeakerphoneOn = false
            am.isMicrophoneMute = false
            am.mode = AudioManager.MODE_NORMAL
        } catch (_: Throwable) {}
    }
}
