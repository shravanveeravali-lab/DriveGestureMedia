package com.drivegesture.media

import android.content.Context
import android.content.SharedPreferences

enum class AnimationStyle(val id: String) {
    NEON_GLOW("neon_glow"),
    PULSE_RING("pulse_ring"),
    SLIDE_SHIFT("slide_shift"),
    WAVE_BARS("wave_bars"),
    MINIMAL_FADE("minimal_fade");

    companion object {
        fun fromId(id: String?): AnimationStyle =
            entries.firstOrNull { it.id == id } ?: NEON_GLOW
    }
}

enum class GlowColor(val id: String, val colorHex: Int, val isRainbow: Boolean = false) {
    CYAN("cyan", 0xFF00E5FF.toInt()),
    ELECTRIC_BLUE("electric_blue", 0xFF2979FF.toInt()),
    ULTRAVIOLET("ultraviolet", 0xFFB388FF.toInt()),
    MAGENTA("magenta", 0xFFFF4081.toInt()),
    CRIMSON("crimson", 0xFFFF1744.toInt()),
    SUNSET_ORANGE("sunset_orange", 0xFFFF6D00.toInt()),
    AMBER("amber", 0xFFFFC400.toInt()),
    EMERALD("emerald", 0xFF00E676.toInt()),
    ACID_LIME("acid_lime", 0xFFAEEA00.toInt()),
    WHITE("white", 0xFFE8EEF7.toInt()),
    RAINBOW("rainbow", 0xFF00E5FF.toInt(), isRainbow = true);

    companion object {
        fun fromId(id: String?): GlowColor =
            entries.firstOrNull { it.id == id } ?: CYAN
    }
}

object AppPrefs {
    private const val PREFS_NAME = "drive_gesture_prefs"

    private const val KEY_ENABLED = "enabled"
    private const val KEY_TRIGGER_PLAYING = "trigger_playing"
    private const val KEY_TRIGGER_BLUETOOTH = "trigger_bluetooth"
    private const val KEY_PAD_BRIGHTNESS = "pad_brightness"
    private const val KEY_HAPTIC = "haptic"
    private const val KEY_SHOW_TRACK = "show_track"
    private const val KEY_SHOW_GESTURE_TEXT = "show_gesture_text"
    private const val KEY_ANIM_STYLE = "anim_style"
    private const val KEY_GLOW_COLOR = "glow_color"
    private const val KEY_SWIPE_TRAIL = "swipe_trail"

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_ENABLED, false)
    fun setEnabled(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean(KEY_ENABLED, value).apply()
    }

    fun triggerOnPlaying(context: Context): Boolean =
        prefs(context).getBoolean(KEY_TRIGGER_PLAYING, true)
    fun setTriggerOnPlaying(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean(KEY_TRIGGER_PLAYING, value).apply()
    }

    fun triggerOnBluetooth(context: Context): Boolean =
        prefs(context).getBoolean(KEY_TRIGGER_BLUETOOTH, true)
    fun setTriggerOnBluetooth(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean(KEY_TRIGGER_BLUETOOTH, value).apply()
    }

    /** Screen brightness for the AMOLED black gesture pad (0.01f to 0.50f). */
    fun padBrightness(context: Context): Float =
        prefs(context).getFloat(KEY_PAD_BRIGHTNESS, 0.08f).coerceIn(0.01f, 0.5f)
    fun setPadBrightness(context: Context, value: Float) {
        prefs(context).edit().putFloat(KEY_PAD_BRIGHTNESS, value.coerceIn(0.01f, 0.5f)).apply()
    }

    fun hapticEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_HAPTIC, true)
    fun setHapticEnabled(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean(KEY_HAPTIC, value).apply()
    }

    fun showTrackInfo(context: Context): Boolean = prefs(context).getBoolean(KEY_SHOW_TRACK, true)
    fun setShowTrackInfo(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean(KEY_SHOW_TRACK, value).apply()
    }

    fun showGestureText(context: Context): Boolean =
        prefs(context).getBoolean(KEY_SHOW_GESTURE_TEXT, true)
    fun setShowGestureText(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean(KEY_SHOW_GESTURE_TEXT, value).apply()
    }

    fun animationStyle(context: Context): AnimationStyle =
        AnimationStyle.fromId(prefs(context).getString(KEY_ANIM_STYLE, AnimationStyle.NEON_GLOW.id))
    fun setAnimationStyle(context: Context, style: AnimationStyle) {
        prefs(context).edit().putString(KEY_ANIM_STYLE, style.id).apply()
    }

    fun glowColor(context: Context): GlowColor =
        GlowColor.fromId(prefs(context).getString(KEY_GLOW_COLOR, GlowColor.CYAN.id))
    fun setGlowColor(context: Context, color: GlowColor) {
        prefs(context).edit().putString(KEY_GLOW_COLOR, color.id).apply()
    }

    fun swipeTrailEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_SWIPE_TRAIL, true)
    fun setSwipeTrailEnabled(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean(KEY_SWIPE_TRAIL, value).apply()
    }
}
