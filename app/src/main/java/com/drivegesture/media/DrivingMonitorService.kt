package com.drivegesture.media

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import androidx.core.app.NotificationCompat

/**
 * Low-power, event-driven foreground service.
 * Sleeps at ~0% CPU and reacts immediately to:
 *  - AudioDeviceCallback (Bluetooth audio connect/disconnect)
 *  - DrivingStateMonitor updates (media playback state from MediaNotificationListener)
 *  - ACTION_SCREEN_OFF (instantly launches the AMOLED GesturePadActivity with zero popup notification)
 */
class DrivingMonitorService : Service() {

    private lateinit var audioManager: AudioManager
    private lateinit var notificationManager: NotificationManager

    private val audioDeviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            refreshBluetoothAudioState()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            refreshBluetoothAudioState()
        }
    }

    private var lastAutoWakeMs: Long = 0L

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_USER_PRESENT -> {
                    lastAutoWakeMs = 0L
                }
                Intent.ACTION_SCREEN_OFF -> {
                    if (!AppPrefs.isEnabled(context)) return
                    val now = android.os.SystemClock.elapsedRealtime()

                    // If the user pressed Power while ALREADY on the Gesture Pad (or within 2.5s of auto-launch),
                    // let the screen turn completely off cleanly without waking it back up!
                    if (GesturePadActivity.isVisible || (now - lastAutoWakeMs) < 2500L) {
                        return
                    }

                    // Refresh live hardware state right before deciding (never miss active playback!).
                    refreshBluetoothAudioState()
                    val liveState = DrivingStateMonitor.currentState
                    val playing = (AppPrefs.triggerOnPlaying(context) &&
                        (liveState.isMediaPlaying || audioManager.isMusicActive))
                    val bluetooth = (AppPrefs.triggerOnBluetooth(context) &&
                        liveState.isBluetoothAudioConnected)

                    if (playing || bluetooth) {
                        lastAutoWakeMs = now
                        launchGesturePad()
                    }
                }
            }
        }
    }

    private val stateListener: (DrivingStateMonitor.State) -> Unit = { state ->
        updateOngoingNotification(state)
    }

    override fun onCreate() {
        super.onCreate()
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        createChannels()

        val ongoing = buildOngoingNotification(DrivingStateMonitor.currentState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID_MONITOR,
                ongoing,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
            )
        } else {
            startForeground(NOTIFICATION_ID_MONITOR, ongoing)
        }

        audioManager.registerAudioDeviceCallback(audioDeviceCallback, null)
        refreshBluetoothAudioState()

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        registerReceiver(screenReceiver, filter)

        DrivingStateMonitor.addListener(stateListener)
        DrivingStateMonitor.updateServiceRunning(true)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            AppPrefs.setEnabled(this, false)
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onDestroy() {
        DrivingStateMonitor.removeListener(stateListener)
        DrivingStateMonitor.updateServiceRunning(false)
        try {
            audioManager.unregisterAudioDeviceCallback(audioDeviceCallback)
        } catch (_: Exception) {
        }
        try {
            unregisterReceiver(screenReceiver)
        } catch (_: Exception) {
        }
        notificationManager.cancel(NOTIFICATION_ID_PAD)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun refreshBluetoothAudioState() {
        val outputs = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val btConnected = outputs.any { device ->
            when (device.type) {
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> true
                else -> Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && (
                    device.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                    device.type == AudioDeviceInfo.TYPE_BLE_SPEAKER ||
                    device.type == AudioDeviceInfo.TYPE_BLE_BROADCAST
                )
            }
        }
        DrivingStateMonitor.updateBluetooth(btConnected)
    }

    private fun launchGesturePad() {
        val padIntent = Intent(this, GesturePadActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS or
                Intent.FLAG_ACTIVITY_NO_ANIMATION or
                Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
            )
            putExtra(GesturePadActivity.EXTRA_FROM_LOCK, true)
        }

        // Instant zero-notification launch when "Display over other apps" is granted.
        if (Settings.canDrawOverlays(this)) {
            try {
                notificationManager.cancel(NOTIFICATION_ID_PAD)
                startActivity(padIntent)
                return
            } catch (_: Exception) {
                // Fall back to full-screen intent below if blocked.
            }
        }

        // Fallback for devices without overlay permission.
        val fullScreenPending = PendingIntent.getActivity(
            this,
            101,
            padIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val padNotification = NotificationCompat.Builder(this, CHANNEL_PAD)
            .setSmallIcon(R.drawable.ic_tile_gesture)
            .setContentTitle(getString(R.string.pad_notification_title))
            .setContentText(getString(R.string.pad_notification_text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setSilent(true)
            .setAutoCancel(true)
            .setFullScreenIntent(fullScreenPending, true)
            .setContentIntent(fullScreenPending)
            .build()

        notificationManager.notify(NOTIFICATION_ID_PAD, padNotification)
    }

    private fun createChannels() {
        // IMPORTANCE_MIN keeps the required foreground notification completely quiet & tucked away.
        val monitorChannel = NotificationChannel(
            CHANNEL_MONITOR,
            getString(R.string.channel_monitor_name),
            NotificationManager.IMPORTANCE_MIN
        ).apply {
            description = getString(R.string.channel_monitor_desc)
            setShowBadge(false)
            setSound(null, null)
            enableVibration(false)
            enableLights(false)
        }

        val padChannel = NotificationChannel(
            CHANNEL_PAD,
            getString(R.string.channel_pad_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = getString(R.string.channel_pad_desc)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            setShowBadge(false)
            setSound(null, null)
            enableVibration(false)
            enableLights(false)
        }

        notificationManager.createNotificationChannel(monitorChannel)
        notificationManager.createNotificationChannel(padChannel)
    }

    private fun buildOngoingNotification(state: DrivingStateMonitor.State): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            1,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val status = when {
            state.shouldActivate(this) -> getString(R.string.notif_status_armed)
            else -> getString(R.string.notif_status_standby)
        }

        return NotificationCompat.Builder(this, CHANNEL_MONITOR)
            .setSmallIcon(R.drawable.ic_tile_gesture)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(status)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setOngoing(true)
            .setSilent(true)
            .setShowWhen(false)
            .setContentIntent(openIntent)
            .build()
    }

    private fun updateOngoingNotification(state: DrivingStateMonitor.State) {
        notificationManager.notify(NOTIFICATION_ID_MONITOR, buildOngoingNotification(state))
    }

    companion object {
        private const val CHANNEL_MONITOR = "drive_gesture_monitor_silent"
        private const val CHANNEL_PAD = "drive_gesture_pad"
        const val NOTIFICATION_ID_MONITOR = 1001
        const val NOTIFICATION_ID_PAD = 1002
        const val ACTION_STOP = "com.drivegesture.media.ACTION_STOP"

        fun start(context: Context) {
            val intent = Intent(context, DrivingMonitorService::class.java)
            context.startForegroundService(intent)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, DrivingMonitorService::class.java))
        }
    }
}
