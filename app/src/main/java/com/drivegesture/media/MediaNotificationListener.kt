package com.drivegesture.media

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.provider.Settings
import android.service.notification.NotificationListenerService

/**
 * Listens to active MediaSessions (Spotify, YouTube Music, Apple Music, etc.)
 * purely via system callbacks to read playback state and send clean transport commands.
 */
class MediaNotificationListener : NotificationListenerService() {

    private var sessionManager: MediaSessionManager? = null
    private var trackedController: MediaController? = null

    private val sessionsChangedListener =
        MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
            updateTrackedController(controllers.orEmpty())
        }

    private val controllerCallback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) {
            pushState(trackedController)
        }

        override fun onMetadataChanged(metadata: MediaMetadata?) {
            pushState(trackedController)
        }

        override fun onSessionDestroyed() {
            trackedController = null
            MediaControlManager.activeController = null
            DrivingStateMonitor.updatePlayback(isPlaying = false, title = "", artist = "")
        }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        val manager = getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager ?: return
        sessionManager = manager
        val component = ComponentName(this, MediaNotificationListener::class.java)
        try {
            manager.addOnActiveSessionsChangedListener(sessionsChangedListener, component)
            updateTrackedController(manager.getActiveSessions(component))
        } catch (_: SecurityException) {
            // Notification access was revoked while connecting.
        }
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        cleanup()
    }

    override fun onDestroy() {
        cleanup()
        super.onDestroy()
    }

    private fun updateTrackedController(controllers: List<MediaController>) {
        // Prefer any session that is currently playing; otherwise take the most recent active one.
        val preferred = controllers.firstOrNull {
            it.playbackState?.state == PlaybackState.STATE_PLAYING
        } ?: controllers.firstOrNull()

        if (preferred?.sessionToken != trackedController?.sessionToken) {
            trackedController?.unregisterCallback(controllerCallback)
            trackedController = preferred
            preferred?.registerCallback(controllerCallback)
        }

        MediaControlManager.activeController = trackedController
        pushState(trackedController)
    }

    private fun pushState(controller: MediaController?) {
        if (controller == null) {
            DrivingStateMonitor.updatePlayback(
                isPlaying = false,
                title = "",
                artist = "",
                albumAccentColor = 0
            )
            return
        }
        val state = controller.playbackState?.state
        val isPlaying = state == PlaybackState.STATE_PLAYING || state == PlaybackState.STATE_BUFFERING
        val meta = controller.metadata
        val title = meta?.getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty()
        val artist = meta?.getString(MediaMetadata.METADATA_KEY_ARTIST).orEmpty()
        val artColor = if (AppPrefs.albumArtColorEnabled(this)) {
            extractVibrantColor(meta)
        } else {
            0
        }
        DrivingStateMonitor.updatePlayback(isPlaying, title, artist, artColor)
    }

    /** Samples a tiny downscaled bitmap once per metadata update — negligible CPU/battery. */
    private fun extractVibrantColor(meta: MediaMetadata?): Int {
        if (meta == null) return 0
        val bmp = meta.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: meta.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: meta.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
            ?: return 0
        return try {
            val tiny = Bitmap.createScaledBitmap(bmp, 8, 8, true)
            val hsv = FloatArray(3)
            var bestColor = 0
            var bestScore = -1f
            for (y in 0 until tiny.height) {
                for (x in 0 until tiny.width) {
                    val px = tiny.getPixel(x, y)
                    Color.colorToHSV(px, hsv)
                    val score = hsv[1] * hsv[2]
                    if (score > bestScore && hsv[2] > 0.25f) {
                        bestScore = score
                        hsv[1] = hsv[1].coerceIn(0.65f, 1.0f)
                        hsv[2] = hsv[2].coerceIn(0.85f, 1.0f)
                        bestColor = Color.HSVToColor(hsv)
                    }
                }
            }
            if (tiny !== bmp) tiny.recycle()
            bestColor
        } catch (_: Exception) {
            0
        }
    }

    private fun cleanup() {
        try {
            sessionManager?.removeOnActiveSessionsChangedListener(sessionsChangedListener)
        } catch (_: Exception) {
        }
        trackedController?.unregisterCallback(controllerCallback)
        trackedController = null
        MediaControlManager.activeController = null
    }

    companion object {
        fun isEnabled(context: Context): Boolean {
            val flat = Settings.Secure.getString(
                context.contentResolver,
                "enabled_notification_listeners"
            ) ?: return false
            val component = ComponentName(context, MediaNotificationListener::class.java).flattenToString()
            return flat.contains(component)
        }
    }
}
