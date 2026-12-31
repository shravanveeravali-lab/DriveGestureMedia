package com.drivegesture.media

import android.content.Context
import android.content.SharedPreferences

enum class AnimationStyle(val id: String) {
    NEON_GLOW("neon_glow"),
    PULSE_RING("pulse_ring"),
    SLIDE_SHIFT("slide_shift"),
    WAVE_BARS("wave_bars"),
    MINIMAL_FADE("minimal_fade"),
    EDGE_LIGHT("edge_light"),
    DOUBLE_CHEVRON("double_chevron"),
    GALAXY_ORBIT("galaxy_orbit"),
    WARP_STREAKS("warp_streaks"),
    LIQUID_BLOOM("liquid_bloom");

    companion object {
        fun fromId(id: String?): AnimationStyle =
            entries.firstOrNull { it.id == id } ?: NEON_GLOW
    }
}

enum class TrailStyle(val id: String) {
    RIBBON("ribbon"),
    LASER("laser"),
    STARDUST("stardust"),
    LIGHTNING("lightning");

    companion object {
        fun fromId(id: String?): TrailStyle =
            entries.firstOrNull { it.id == id } ?: RIBBON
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
    private const val KEY_TRAIL_STYLE = "trail_style"
    private const val KEY_SWIPE_TRAIL = "swipe_trail"

    // Optional extras — ALL OFF by default for minimal battery usage
    private const val KEY_ALBUM_ART_COLOR = "album_art_color"
    private const val KEY_EDGE_LIGHT_OVERLAY = "edge_light_overlay"
    private const val KEY_AMBIENT_VISUALIZER = "ambient_visualizer"

    // Customization multipliers (defaults = 1.0f / original look)
    private const val KEY_ANIM_SPEED = "anim_speed"
    private const val KEY_ICON_SCALE = "icon_scale"
    private const val KEY_GLOW_INTENSITY = "glow_intensity"
    private const val KEY_TRAIL_LENGTH = "trail_length"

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

    fun trailStyle(context: Context): TrailStyle =
        TrailStyle.fromId(prefs(context).getString(KEY_TRAIL_STYLE, TrailStyle.RIBBON.id))
    fun setTrailStyle(context: Context, style: TrailStyle) {
        prefs(context).edit().putString(KEY_TRAIL_STYLE, style.id).apply()
    }

    fun swipeTrailEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_SWIPE_TRAIL, true)
    fun setSwipeTrailEnabled(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean(KEY_SWIPE_TRAIL, value).apply()
    }

    fun albumArtColorEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_ALBUM_ART_COLOR, false)
    fun setAlbumArtColorEnabled(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean(KEY_ALBUM_ART_COLOR, value).apply()
    }

    fun edgeLightOverlayEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_EDGE_LIGHT_OVERLAY, false)
    fun setEdgeLightOverlayEnabled(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean(KEY_EDGE_LIGHT_OVERLAY, value).apply()
    }

    fun ambientVisualizerEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_AMBIENT_VISUALIZER, false)
    fun setAmbientVisualizerEnabled(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean(KEY_AMBIENT_VISUALIZER, value).apply()
    }

    fun animationSpeed(context: Context): Float =
        prefs(context).getFloat(KEY_ANIM_SPEED, 1.0f).coerceIn(0.5f, 1.8f)
    fun setAnimationSpeed(context: Context, value: Float) {
        prefs(context).edit().putFloat(KEY_ANIM_SPEED, value.coerceIn(0.5f, 1.8f)).apply()
    }

    fun iconScale(context: Context): Float =
        prefs(context).getFloat(KEY_ICON_SCALE, 1.0f).coerceIn(0.7f, 1.5f)
    fun setIconScale(context: Context, value: Float) {
        prefs(context).edit().putFloat(KEY_ICON_SCALE, value.coerceIn(0.7f, 1.5f)).apply()
    }

    fun glowIntensity(context: Context): Float =
        prefs(context).getFloat(KEY_GLOW_INTENSITY, 1.0f).coerceIn(0.3f, 1.5f)
    fun setGlowIntensity(context: Context, value: Float) {
        prefs(context).edit().putFloat(KEY_GLOW_INTENSITY, value.coerceIn(0.3f, 1.5f)).apply()
    }

    fun trailLength(context: Context): Float =
        prefs(context).getFloat(KEY_TRAIL_LENGTH, 1.0f).coerceIn(0.4f, 2.0f)
    fun setTrailLength(context: Context, value: Float) {
        prefs(context).edit().putFloat(KEY_TRAIL_LENGTH, value.coerceIn(0.4f, 2.0f)).apply()
    }
}
