package com.drivegesture.media

import android.content.Context
import android.media.AudioManager
import android.media.session.MediaController
import android.os.SystemClock
import android.view.KeyEvent

/**
 * Controls the active media app via MediaSession transport controls when
 * Notification Access is granted, falling back to AudioManager media key events.
 */
object MediaControlManager {

    @Volatile
    var activeController: MediaController? = null

    fun next(context: Context) {
        val controller = activeController
        if (controller != null) {
            controller.transportControls.skipToNext()
        } else {
            dispatchKey(context, KeyEvent.KEYCODE_MEDIA_NEXT)
        }
    }

    fun previous(context: Context) {
        val controller = activeController
        if (controller != null) {
            controller.transportControls.skipToPrevious()
        } else {
            dispatchKey(context, KeyEvent.KEYCODE_MEDIA_PREVIOUS)
        }
    }

    fun play(context: Context) {
        val controller = activeController
        if (controller != null) {
            controller.transportControls.play()
        } else {
            dispatchKey(context, KeyEvent.KEYCODE_MEDIA_PLAY)
        }
    }

    fun pause(context: Context) {
        val controller = activeController
        if (controller != null) {
            controller.transportControls.pause()
        } else {
            dispatchKey(context, KeyEvent.KEYCODE_MEDIA_PAUSE)
        }
    }

    private fun dispatchKey(context: Context, keyCode: Int) {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val now = SystemClock.uptimeMillis()
        audioManager.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
        audioManager.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0))
    }
}
