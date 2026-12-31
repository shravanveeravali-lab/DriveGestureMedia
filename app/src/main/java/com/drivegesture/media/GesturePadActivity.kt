package com.drivegesture.media

import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import kotlin.math.abs

/**
 * True AMOLED black (#000000) lock-screen gesture pad.
 * Does NOT unlock the device — only captures directional swipes and renders
 * the selected neon glow animation + live finger trail:
 *   - Swipe Left   -> Previous track
 *   - Swipe Right  -> Next track
 *   - Swipe Up     -> Pause / Stop
 *   - Swipe Down   -> Play / Resume
 *   - Double Tap   -> Dismiss immediately to show the real Android Lock Screen
 */
class GesturePadActivity : AppCompatActivity() {

    private lateinit var rootPad: View
    private lateinit var animationView: GestureAnimationView
    private lateinit var trackTitleText: TextView
    private lateinit var trackArtistText: TextView
    private lateinit var hintText: TextView
    private lateinit var closePadButton: TextView
    private lateinit var gestureDetector: GestureDetector

    private var isTestLaunch: Boolean = false
    private var pausedByUserGesture: Boolean = false

    private val stateListener: (DrivingStateMonitor.State) -> Unit = { state ->
        runOnUiThread {
            updateTrackDisplay(state)
            animationView.setAmbientPlaying(state.isMediaPlaying)
            if (state.isMediaPlaying) {
                pausedByUserGesture = false
            }
            // Do NOT dismiss if the user paused via Swipe Up — so Swipe Down can resume!
            if (!isTestLaunch && !pausedByUserGesture && !state.shouldActivate(this)) {
                closeInstantly()
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Clear any fallback full-screen notification immediately.
        (getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager)
            ?.cancel(DrivingMonitorService.NOTIFICATION_ID_PAD)

        isTestLaunch = intent?.getBooleanExtra(EXTRA_TEST_MODE, false) == true

        configureLockScreenWindow()
        setContentView(R.layout.activity_gesture_pad)
        hideSystemBars()

        rootPad = findViewById(R.id.pad_root)
        animationView = findViewById(R.id.pad_animation_view)
        trackTitleText = findViewById(R.id.pad_track_title)
        trackArtistText = findViewById(R.id.pad_track_artist)
        hintText = findViewById(R.id.pad_hint_text)
        closePadButton = findViewById(R.id.pad_close_button)
        updateHintVisibility()

        closePadButton.setOnClickListener { closeInstantly() }

        gestureDetector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean = true

            override fun onDoubleTap(e: MotionEvent): Boolean {
                // Double-tap anywhere instantly reveals the real lock screen.
                closeInstantly()
                return true
            }

            override fun onFling(
                e1: MotionEvent?,
                e2: MotionEvent,
                velocityX: Float,
                velocityY: Float
            ): Boolean {
                if (e1 == null) return false
                val diffX = e2.x - e1.x
                val diffY = e2.y - e1.y

                return if (abs(diffX) > abs(diffY)) {
                    if (abs(diffX) > SWIPE_DISTANCE_THRESHOLD && abs(velocityX) > SWIPE_VELOCITY_THRESHOLD) {
                        if (diffX < 0) onSwipeLeft() else onSwipeRight()
                        true
                    } else false
                } else {
                    if (abs(diffY) > SWIPE_DISTANCE_THRESHOLD && abs(velocityY) > SWIPE_VELOCITY_THRESHOLD) {
                        if (diffY < 0) onSwipeUp() else onSwipeDown()
                        true
                    } else false
                }
            }
        })

        rootPad.setOnTouchListener { _, event ->
            animationView.handleTouchEvent(event)
            gestureDetector.onTouchEvent(event)
            true
        }

        DrivingStateMonitor.addListener(stateListener)
    }

    override fun onResume() {
        super.onResume()
        isVisible = true
        (getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager)
            ?.cancel(DrivingMonitorService.NOTIFICATION_ID_PAD)
        animationView.reloadPreferences()
        updateHintVisibility()
    }

    override fun onPause() {
        isVisible = false
        super.onPause()
    }

    private fun updateHintVisibility() {
        val visible = if (AppPrefs.showGestureText(this)) View.VISIBLE else View.INVISIBLE
        hintText.visibility = visible
        closePadButton.visibility = visible
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            hideSystemBars()
        }
    }

    override fun onDestroy() {
        DrivingStateMonitor.removeListener(stateListener)
        super.onDestroy()
    }

    private fun closeInstantly() {
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    private fun onSwipeLeft() {
        MediaControlManager.previous(this)
        triggerHaptic()
        animationView.playAction(GestureAnimationView.Action.PREVIOUS)
    }

    private fun onSwipeRight() {
        MediaControlManager.next(this)
        triggerHaptic()
        animationView.playAction(GestureAnimationView.Action.NEXT)
    }

    private fun onSwipeUp() {
        pausedByUserGesture = true
        MediaControlManager.pause(this)
        triggerHaptic()
        animationView.playAction(GestureAnimationView.Action.PAUSE)
    }

    private fun onSwipeDown() {
        pausedByUserGesture = false
        MediaControlManager.play(this)
        triggerHaptic()
        animationView.playAction(GestureAnimationView.Action.PLAY)
    }

    private fun updateTrackDisplay(state: DrivingStateMonitor.State) {
        val show = AppPrefs.showTrackInfo(this)
        if (!show || state.trackTitle.isBlank()) {
            trackTitleText.visibility = View.INVISIBLE
            trackArtistText.visibility = View.INVISIBLE
            return
        }
        trackTitleText.visibility = View.VISIBLE
        trackArtistText.visibility = if (state.trackArtist.isBlank()) View.INVISIBLE else View.VISIBLE
        trackTitleText.text = state.trackTitle
        trackArtistText.text = state.trackArtist
    }

    private fun configureLockScreenWindow() {
        // Keep the AMOLED black pad ready for instant swipe controls with zero tap needed.
        // Pressing Power while already on the pad is handled safely by DrivingMonitorService cooldown.
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }

        val attrs = window.attributes
        attrs.screenBrightness = AppPrefs.padBrightness(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            attrs.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        window.attributes = attrs
        @Suppress("DEPRECATION")
        window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)

        val keyguard = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        keyguard?.let { /* intentionally keep keyguard locked */ }
    }

    private fun hideSystemBars() {
        if (window.peekDecorView() == null) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.setDecorFitsSystemWindows(false)
            window.insetsController?.let { controller ->
                controller.hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
                controller.systemBarsBehavior =
                    WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = (
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                    View.SYSTEM_UI_FLAG_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                )
        }
    }

    private fun triggerHaptic() {
        if (!AppPrefs.hapticEnabled(this)) return
        val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
        vibrator?.vibrate(VibrationEffect.createOneShot(40, VibrationEffect.DEFAULT_AMPLITUDE))
    }

    companion object {
        const val EXTRA_TEST_MODE = "extra_test_mode"
        const val EXTRA_FROM_LOCK = "extra_from_lock"
        @Volatile
        var isVisible: Boolean = false
        private const val SWIPE_DISTANCE_THRESHOLD = 90
        private const val SWIPE_VELOCITY_THRESHOLD = 120
    }
}
