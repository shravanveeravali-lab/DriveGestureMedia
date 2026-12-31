package com.drivegesture.media

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.switchmaterial.SwitchMaterial

class MainActivity : AppCompatActivity() {

    private lateinit var masterSwitch: SwitchMaterial
    private lateinit var triggerPlayingSwitch: SwitchMaterial
    private lateinit var triggerBluetoothSwitch: SwitchMaterial
    private lateinit var hapticSwitch: SwitchMaterial
    private lateinit var showTrackSwitch: SwitchMaterial
    private lateinit var showGestureTextSwitch: SwitchMaterial
    private lateinit var swipeTrailSwitch: SwitchMaterial
    private lateinit var brightnessSeek: SeekBar
    private lateinit var brightnessValue: TextView

    private lateinit var previewView: GestureAnimationView
    private lateinit var btnAnimStyle: Button
    private lateinit var btnGlowColor: Button

    private lateinit var statusBt: TextView
    private lateinit var statusMedia: TextView
    private lateinit var statusNotifAccess: TextView
    private lateinit var statusOverlay: TextView

    private var previewActionIndex = 0
    private val previewActions = listOf(
        GestureAnimationView.Action.NEXT,
        GestureAnimationView.Action.PAUSE,
        GestureAnimationView.Action.PLAY,
        GestureAnimationView.Action.PREVIOUS
    )

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val denied = results.filterValues { !it }.keys
        if (denied.isNotEmpty()) {
            Toast.makeText(
                this,
                getString(R.string.toast_permissions_needed),
                Toast.LENGTH_SHORT
            ).show()
        } else if (AppPrefs.isEnabled(this)) {
            DrivingMonitorService.start(this)
        }
        updatePermissionStatus()
    }

    private val stateListener: (DrivingStateMonitor.State) -> Unit = { state ->
        runOnUiThread {
            statusBt.text = getString(
                if (state.isBluetoothAudioConnected) R.string.status_bt_connected
                else R.string.status_bt_disconnected
            )
            statusMedia.text = when {
                state.isMediaPlaying && state.trackTitle.isNotBlank() ->
                    getString(R.string.status_media_playing_track, state.trackTitle)
                state.isMediaPlaying -> getString(R.string.status_media_playing)
                else -> getString(R.string.status_media_idle)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        masterSwitch = findViewById(R.id.switch_master)
        triggerPlayingSwitch = findViewById(R.id.switch_trigger_playing)
        triggerBluetoothSwitch = findViewById(R.id.switch_trigger_bluetooth)
        hapticSwitch = findViewById(R.id.switch_haptic)
        showTrackSwitch = findViewById(R.id.switch_show_track)
        showGestureTextSwitch = findViewById(R.id.switch_show_gesture_text)
        swipeTrailSwitch = findViewById(R.id.switch_swipe_trail)
        brightnessSeek = findViewById(R.id.seek_brightness)
        brightnessValue = findViewById(R.id.text_brightness_value)

        previewView = findViewById(R.id.preview_animation_view)
        btnAnimStyle = findViewById(R.id.btn_anim_style)
        btnGlowColor = findViewById(R.id.btn_glow_color)

        statusBt = findViewById(R.id.status_bt)
        statusMedia = findViewById(R.id.status_media)
        statusNotifAccess = findViewById(R.id.status_notif_access)
        statusOverlay = findViewById(R.id.status_overlay)

        loadPrefsIntoUi()
        wireControls()
        DrivingStateMonitor.addListener(stateListener)

        previewView.post { playCurrentPreview() }
    }

    override fun onResume() {
        super.onResume()
        masterSwitch.isChecked = AppPrefs.isEnabled(this)
        updatePermissionStatus()
    }

    override fun onDestroy() {
        DrivingStateMonitor.removeListener(stateListener)
        super.onDestroy()
    }

    private fun loadPrefsIntoUi() {
        masterSwitch.isChecked = AppPrefs.isEnabled(this)
        triggerPlayingSwitch.isChecked = AppPrefs.triggerOnPlaying(this)
        triggerBluetoothSwitch.isChecked = AppPrefs.triggerOnBluetooth(this)
        hapticSwitch.isChecked = AppPrefs.hapticEnabled(this)
        showTrackSwitch.isChecked = AppPrefs.showTrackInfo(this)
        showGestureTextSwitch.isChecked = AppPrefs.showGestureText(this)
        swipeTrailSwitch.isChecked = AppPrefs.swipeTrailEnabled(this)

        val percent = (AppPrefs.padBrightness(this) * 100).toInt().coerceIn(1, 50)
        brightnessSeek.progress = percent
        brightnessValue.text = "$percent%"

        updateAnimationLabels()
    }

    private fun wireControls() {
        masterSwitch.setOnCheckedChangeListener { _, isChecked ->
            AppPrefs.setEnabled(this, isChecked)
            if (isChecked) {
                if (ensureRuntimePermissions()) {
                    DrivingMonitorService.start(this)
                }
            } else {
                DrivingMonitorService.stop(this)
            }
        }

        triggerPlayingSwitch.setOnCheckedChangeListener { _, isChecked ->
            AppPrefs.setTriggerOnPlaying(this, isChecked)
        }

        triggerBluetoothSwitch.setOnCheckedChangeListener { _, isChecked ->
            AppPrefs.setTriggerOnBluetooth(this, isChecked)
        }

        hapticSwitch.setOnCheckedChangeListener { _, isChecked ->
            AppPrefs.setHapticEnabled(this, isChecked)
        }

        showTrackSwitch.setOnCheckedChangeListener { _, isChecked ->
            AppPrefs.setShowTrackInfo(this, isChecked)
        }

        showGestureTextSwitch.setOnCheckedChangeListener { _, isChecked ->
            AppPrefs.setShowGestureText(this, isChecked)
            previewView.reloadPreferences()
            playCurrentPreview()
        }

        swipeTrailSwitch.setOnCheckedChangeListener { _, isChecked ->
            AppPrefs.setSwipeTrailEnabled(this, isChecked)
        }

        brightnessSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                val clamped = progress.coerceIn(1, 50)
                brightnessValue.text = "$clamped%"
                AppPrefs.setPadBrightness(this@MainActivity, clamped / 100f)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        previewView.setOnClickListener { playCurrentPreview() }

        btnAnimStyle.setOnClickListener { showAnimationStylePicker() }
        btnGlowColor.setOnClickListener { showGlowColorPicker() }

        findViewById<Button>(R.id.btn_test_pad).setOnClickListener {
            startActivity(
                Intent(this, GesturePadActivity::class.java)
                    .putExtra(GesturePadActivity.EXTRA_TEST_MODE, true)
            )
        }

        findViewById<Button>(R.id.btn_notif_access).setOnClickListener {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }

        findViewById<Button>(R.id.btn_overlay_access).setOnClickListener {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            startActivity(intent)
        }

        findViewById<Button>(R.id.btn_battery_settings).setOnClickListener {
            startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }
    }

    private fun showAnimationStylePicker() {
        val styles = AnimationStyle.entries
        val labels = styles.map { styleDisplayName(it) }.toTypedArray()
        val currentIdx = styles.indexOf(AppPrefs.animationStyle(this)).coerceAtLeast(0)

        AlertDialog.Builder(this)
            .setTitle(R.string.dialog_anim_style_title)
            .setSingleChoiceItems(labels, currentIdx) { dialog, which ->
                AppPrefs.setAnimationStyle(this, styles[which])
                updateAnimationLabels()
                playCurrentPreview()
                dialog.dismiss()
            }
            .show()
    }

    private fun showGlowColorPicker() {
        val colors = GlowColor.entries
        val labels = colors.map { colorDisplayName(it) }.toTypedArray()
        val currentIdx = colors.indexOf(AppPrefs.glowColor(this)).coerceAtLeast(0)

        AlertDialog.Builder(this)
            .setTitle(R.string.dialog_glow_color_title)
            .setSingleChoiceItems(labels, currentIdx) { dialog, which ->
                AppPrefs.setGlowColor(this, colors[which])
                updateAnimationLabels()
                playCurrentPreview()
                dialog.dismiss()
            }
            .show()
    }

    private fun playCurrentPreview() {
        val action = previewActions[previewActionIndex % previewActions.size]
        previewActionIndex++
        previewView.preview(
            style = AppPrefs.animationStyle(this),
            color = AppPrefs.glowColor(this),
            action = action
        )
    }

    private fun updateAnimationLabels() {
        val styleName = styleDisplayName(AppPrefs.animationStyle(this))
        val colorName = colorDisplayName(AppPrefs.glowColor(this))
        btnAnimStyle.text = getString(R.string.btn_anim_style_format, styleName)
        btnGlowColor.text = getString(R.string.btn_glow_color_format, colorName)
    }

    private fun styleDisplayName(style: AnimationStyle): String = when (style) {
        AnimationStyle.NEON_GLOW -> getString(R.string.anim_neon_glow)
        AnimationStyle.PULSE_RING -> getString(R.string.anim_pulse_ring)
        AnimationStyle.SLIDE_SHIFT -> getString(R.string.anim_slide_shift)
        AnimationStyle.WAVE_BARS -> getString(R.string.anim_wave_bars)
        AnimationStyle.MINIMAL_FADE -> getString(R.string.anim_minimal_fade)
    }

    private fun colorDisplayName(color: GlowColor): String = when (color) {
        GlowColor.CYAN -> getString(R.string.color_cyan)
        GlowColor.ELECTRIC_BLUE -> getString(R.string.color_electric_blue)
        GlowColor.ULTRAVIOLET -> getString(R.string.color_ultraviolet)
        GlowColor.MAGENTA -> getString(R.string.color_magenta)
        GlowColor.CRIMSON -> getString(R.string.color_crimson)
        GlowColor.SUNSET_ORANGE -> getString(R.string.color_sunset_orange)
        GlowColor.AMBER -> getString(R.string.color_amber)
        GlowColor.EMERALD -> getString(R.string.color_emerald)
        GlowColor.ACID_LIME -> getString(R.string.color_acid_lime)
        GlowColor.WHITE -> getString(R.string.color_white)
        GlowColor.RAINBOW -> getString(R.string.color_rainbow)
    }

    private fun ensureRuntimePermissions(): Boolean {
        val needed = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT)
                != PackageManager.PERMISSION_GRANTED
            ) {
                needed.add(Manifest.permission.BLUETOOTH_CONNECT)
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                needed.add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        return if (needed.isEmpty()) {
            true
        } else {
            permissionLauncher.launch(needed.toTypedArray())
            false
        }
    }

    private fun updatePermissionStatus() {
        val notifGranted = MediaNotificationListener.isEnabled(this)
        statusNotifAccess.text = getString(
            if (notifGranted) R.string.status_notif_granted else R.string.status_notif_missing
        )

        val overlayGranted = Settings.canDrawOverlays(this)
        statusOverlay.text = getString(
            if (overlayGranted) R.string.status_overlay_granted else R.string.status_overlay_optional
        )
    }
}
