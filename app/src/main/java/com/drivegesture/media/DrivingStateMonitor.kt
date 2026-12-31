package com.drivegesture.media

import android.content.Context
import java.util.concurrent.CopyOnWriteArraySet

/**
 * Lightweight in-memory state bus updated purely by OS event callbacks
 * (AudioDeviceCallback & MediaSessionManager) — zero polling, zero wake locks.
 */
object DrivingStateMonitor {
    data class State(
        val isBluetoothAudioConnected: Boolean = false,
        val isMediaPlaying: Boolean = false,
        val trackTitle: String = "",
        val trackArtist: String = "",
        val albumAccentColor: Int = 0,
        val isServiceRunning: Boolean = false
    ) {
        fun shouldActivate(context: Context): Boolean {
            if (!AppPrefs.isEnabled(context)) return false
            val onPlaying = AppPrefs.triggerOnPlaying(context) && isMediaPlaying
            val onBluetooth = AppPrefs.triggerOnBluetooth(context) && isBluetoothAudioConnected
            return onPlaying || onBluetooth
        }
    }

    private val listeners = CopyOnWriteArraySet<(State) -> Unit>()

    @Volatile
    var currentState: State = State()
        private set

    fun addListener(listener: (State) -> Unit) {
        listeners.add(listener)
        listener(currentState)
    }

    fun removeListener(listener: (State) -> Unit) {
        listeners.remove(listener)
    }

    fun updateBluetooth(connected: Boolean) {
        if (currentState.isBluetoothAudioConnected == connected) return
        currentState = currentState.copy(isBluetoothAudioConnected = connected)
        notifyListeners()
    }

    fun updatePlayback(
        isPlaying: Boolean,
        title: String? = null,
        artist: String? = null,
        albumAccentColor: Int? = null
    ) {
        val newTitle = title ?: currentState.trackTitle
        val newArtist = artist ?: currentState.trackArtist
        val newAccent = albumAccentColor ?: currentState.albumAccentColor
        if (currentState.isMediaPlaying == isPlaying &&
            currentState.trackTitle == newTitle &&
            currentState.trackArtist == newArtist &&
            currentState.albumAccentColor == newAccent
        ) return
        currentState = currentState.copy(
            isMediaPlaying = isPlaying,
            trackTitle = newTitle,
            trackArtist = newArtist,
            albumAccentColor = newAccent
        )
        notifyListeners()
    }

    fun updateServiceRunning(running: Boolean) {
        if (currentState.isServiceRunning == running) return
        currentState = currentState.copy(isServiceRunning = running)
        notifyListeners()
    }

    private fun notifyListeners() {
        val snapshot = currentState
        for (listener in listeners) {
            listener(snapshot)
        }
    }
}
