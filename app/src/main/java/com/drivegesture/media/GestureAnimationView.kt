package com.drivegesture.media

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Pure Canvas AMOLED animation engine — zero external libraries.
 * Supports:
 *  - 10 animation styles (Neon Glow, Pulse Ring, Slide Shift, Wave Bars, Minimal Fade,
 *    Edge Light, Double Chevron, Galaxy Orbit, Warp Streaks, Liquid Bloom)
 *  - 4 finger trail styles (Ribbon, Laser, Stardust, Lightning)
 *  - Optional Edge-Light overlay, Album-Art color sync, Ambient Breathing Equalizer (all OFF by default)
 *  - Speed, Icon Size, Glow Intensity, and Trail Length multipliers
 */
class GestureAnimationView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    enum class Action { PREVIOUS, NEXT, PLAY, PAUSE }

    private data class TrailPoint(val x: Float, val y: Float, val timeMs: Long, val hueOffset: Float)

    private data class Spark(
        var x: Float,
        var y: Float,
        var vx: Float,
        var vy: Float,
        val size: Float,
        val bornMs: Long,
        val lifeMs: Float,
        val hueOffset: Float
    )

    private val trailPoints = ArrayList<TrailPoint>(130)
    private val sparks = ArrayList<Spark>(90)
    private var lastTrailCleanup = 0L
    private var lastTrailSparkMs = 0L
    private var lastTouchX = 0f
    private var lastTouchY = 0f

    private var currentAction: Action? = null
    private var currentStyle: AnimationStyle = AnimationStyle.NEON_GLOW
    private var currentGlow: GlowColor = GlowColor.CYAN
    private var currentTrailStyle: TrailStyle = TrailStyle.RIBBON
    private var showTrail: Boolean = true
    private var showActionLabel: Boolean = true
    private var useAlbumArtColor: Boolean = false
    private var edgeLightOverlay: Boolean = false
    private var ambientVisualizer: Boolean = false
    private var animSpeed: Float = 1.0f
    private var iconScale: Float = 1.0f
    private var glowIntensity: Float = 1.0f
    private var trailLength: Float = 1.0f

    private var animProgress: Float = 1f
    private var actionAnimator: ValueAnimator? = null
    private var ambientActive: Boolean = false

    private val density = resources.displayMetrics.density
    private val arcRect = RectF()
    private val iconPath = Path()
    private val tracedPath = Path()
    private val trailPath = Path()
    private val chevronPath = Path()
    private val pathMeasure = PathMeasure()
    private val hsvScratch = FloatArray(3)

    private val glowOuterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        maskFilter = BlurMaskFilter(20f * density, BlurMaskFilter.Blur.NORMAL)
    }

    private val glowMidPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        maskFilter = BlurMaskFilter(8f * density, BlurMaskFilter.Blur.NORMAL)
    }

    private val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private val sparkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        maskFilter = BlurMaskFilter(5f * density, BlurMaskFilter.Blur.NORMAL)
    }

    private val sparkCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        maskFilter = BlurMaskFilter(9f * density, BlurMaskFilter.Blur.NORMAL)
    }

    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        maskFilter = BlurMaskFilter(6f * density, BlurMaskFilter.Blur.NORMAL)
    }

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = 15f * density
        isFakeBoldText = true
        letterSpacing = 0.08f
    }

    init {
        setLayerType(LAYER_TYPE_SOFTWARE, null)
        reloadPreferences()
    }

    fun reloadPreferences() {
        currentStyle = AppPrefs.animationStyle(context)
        currentGlow = AppPrefs.glowColor(context)
        currentTrailStyle = AppPrefs.trailStyle(context)
        showTrail = AppPrefs.swipeTrailEnabled(context)
        showActionLabel = AppPrefs.showGestureText(context)
        useAlbumArtColor = AppPrefs.albumArtColorEnabled(context)
        edgeLightOverlay = AppPrefs.edgeLightOverlayEnabled(context)
        ambientVisualizer = AppPrefs.ambientVisualizerEnabled(context)
        animSpeed = AppPrefs.animationSpeed(context)
        iconScale = AppPrefs.iconScale(context)
        glowIntensity = AppPrefs.glowIntensity(context)
        trailLength = AppPrefs.trailLength(context)
        invalidate()
    }

    fun setAmbientPlaying(playing: Boolean) {
        if (ambientActive == playing) return
        ambientActive = playing
        if (playing && ambientVisualizer) {
            invalidate()
        }
    }

    fun handleTouchEvent(event: MotionEvent) {
        if (!showTrail) return
        val now = SystemClock.uptimeMillis()
        val hueOffset = (now % 3600L) / 10f

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                trailPoints.clear()
                lastTouchX = event.x
                lastTouchY = event.y
                trailPoints.add(TrailPoint(event.x, event.y, now, hueOffset))
                spawnTouchSparks(event.x, event.y, 0f, 0f, count = 4, now = now)
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = event.x - lastTouchX
                val dy = event.y - lastTouchY
                trailPoints.add(TrailPoint(event.x, event.y, now, hueOffset))
                val maxPts = (95 * trailLength).toInt().coerceIn(30, 160)
                while (trailPoints.size > maxPts) {
                    trailPoints.removeAt(0)
                }
                if (now - lastTrailSparkMs > 28L && (dx * dx + dy * dy) > 16f) {
                    val sparkCount = if (currentTrailStyle == TrailStyle.STARDUST) 4 else 2
                    spawnTouchSparks(event.x, event.y, dx, dy, count = sparkCount, now = now)
                    lastTrailSparkMs = now
                }
                lastTouchX = event.x
                lastTouchY = event.y
                invalidate()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                trailPoints.add(TrailPoint(event.x, event.y, now, hueOffset))
                spawnTouchSparks(event.x, event.y, 0f, 0f, count = 3, now = now)
                invalidate()
            }
        }
    }

    fun playAction(action: Action) {
        reloadPreferences()
        val baseDuration = if (currentStyle == AnimationStyle.MINIMAL_FADE) 700f else 1050f
        startActionAnimation(action, (baseDuration / animSpeed).toLong().coerceIn(350L, 2200L))
    }

    fun preview(style: AnimationStyle, color: GlowColor, action: Action = Action.NEXT) {
        reloadPreferences()
        currentStyle = style
        currentGlow = color
        val baseDuration = 1150f
        startActionAnimation(action, (baseDuration / animSpeed).toLong().coerceIn(400L, 2400L))
    }

    private fun startActionAnimation(action: Action, durationMs: Long) {
        currentAction = action
        val cx = width / 2f
        val cy = height / 2f
        if (width > 0 && height > 0 && currentStyle != AnimationStyle.MINIMAL_FADE) {
            spawnActionBurst(cx, cy, action, SystemClock.uptimeMillis())
        }
        actionAnimator?.cancel()
        actionAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = durationMs
            interpolator = LinearInterpolator()
            addUpdateListener { anim ->
                animProgress = anim.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val now = SystemClock.uptimeMillis()
        var needsNextFrame = false

        // 0. Optional Ambient Breathing Equalizer (OFF by default)
        if (ambientVisualizer && ambientActive) {
            drawAmbientVisualizer(canvas, now)
            needsNextFrame = true
        }

        // 1. Live glowing finger trail
        if (showTrail && trailPoints.isNotEmpty()) {
            val trailLife = 460f * trailLength
            if (now - lastTrailCleanup > 16L) {
                trailPoints.removeAll { now - it.timeMs > trailLife }
                lastTrailCleanup = now
            }
            if (trailPoints.size >= 2) {
                drawTrail(canvas, now, trailLife)
                needsNextFrame = true
            } else if (trailPoints.isNotEmpty()) {
                needsNextFrame = true
            }
        }

        // 2. Energy sparks
        if (sparks.isNotEmpty()) {
            drawSparks(canvas, now)
            needsNextFrame = true
        }

        // 3. Active swipe animation
        val action = currentAction
        if (action != null && animProgress < 1f) {
            if (edgeLightOverlay && currentStyle != AnimationStyle.EDGE_LIGHT) {
                drawEdgeLight(canvas, action, animProgress, now, strength = 0.72f)
            }
            when (currentStyle) {
                AnimationStyle.NEON_GLOW -> drawNeonGlow(canvas, action, animProgress, now)
                AnimationStyle.PULSE_RING -> drawPulseRing(canvas, action, animProgress, now)
                AnimationStyle.SLIDE_SHIFT -> drawSlideShift(canvas, action, animProgress, now)
                AnimationStyle.WAVE_BARS -> drawWaveBars(canvas, action, animProgress, now)
                AnimationStyle.MINIMAL_FADE -> drawMinimalFade(canvas, action, animProgress)
                AnimationStyle.EDGE_LIGHT -> drawEdgeLightStyle(canvas, action, animProgress, now)
                AnimationStyle.DOUBLE_CHEVRON -> drawDoubleChevron(canvas, action, animProgress, now)
                AnimationStyle.GALAXY_ORBIT -> drawGalaxyOrbit(canvas, action, animProgress, now)
                AnimationStyle.WARP_STREAKS -> drawWarpStreaks(canvas, action, animProgress, now)
                AnimationStyle.LIQUID_BLOOM -> drawLiquidBloom(canvas, action, animProgress, now)
            }
            needsNextFrame = true
        }

        if (needsNextFrame) {
            postInvalidateOnAnimation()
        }
    }

    private fun drawAmbientVisualizer(canvas: Canvas, now: Long) {
        val barCount = 18
        val totalW = width * 0.72f
        val startX = (width - totalW) / 2f
        val step = totalW / (barCount - 1)
        val baseY = height - 18f * density
        val maxH = 18f * density
        val color = resolveColor(now)
        val phase = now / 280.0

        barPaint.strokeWidth = 2.6f * density
        for (i in 0 until barCount) {
            val wave = 0.25f + 0.75f * abs(sin(phase + i * 0.55)).toFloat()
            val h = maxH * wave
            val x = startX + i * step
            barPaint.color = withAlpha(color, 0.22f * glowIntensity)
            canvas.drawLine(x, baseY, x, baseY - h, barPaint)
        }
    }

    private fun drawTrail(canvas: Canvas, now: Long, lifeMs: Float) {
        for (i in 1 until trailPoints.size) {
            val p0 = trailPoints[i - 1]
            val p1 = trailPoints[i]
            val age = (now - p1.timeMs).coerceAtLeast(0L)
            val lifeRatio = (1f - age / lifeMs).coerceIn(0f, 1f)
            val idxRatio = i.toFloat() / trailPoints.size.toFloat()
            val alpha = (lifeRatio * idxRatio).coerceIn(0f, 1f)
            if (alpha <= 0.02f) continue

            val segColor = resolveColor(now, extraHue = p1.hueOffset * 0.4f)
            val g = glowIntensity

            when (currentTrailStyle) {
                TrailStyle.RIBBON -> {
                    trailPath.reset()
                    trailPath.moveTo(p0.x, p0.y)
                    trailPath.quadTo(p0.x, p0.y, (p0.x + p1.x) * 0.5f, (p0.y + p1.y) * 0.5f)
                    trailPath.lineTo(p1.x, p1.y)

                    glowOuterPaint.color = withAlpha(segColor, alpha * 0.65f * g)
                    glowOuterPaint.strokeWidth = 15f * density * idxRatio + 2.5f * density
                    canvas.drawPath(trailPath, glowOuterPaint)

                    glowMidPaint.color = withAlpha(segColor, alpha * 0.92f * g)
                    glowMidPaint.strokeWidth = 6.5f * density * idxRatio + 1.5f * density
                    canvas.drawPath(trailPath, glowMidPaint)

                    corePaint.color = withAlpha(Color.WHITE, alpha * 0.95f)
                    corePaint.strokeWidth = 2.6f * density * idxRatio + 0.9f * density
                    canvas.drawPath(trailPath, corePaint)
                }
                TrailStyle.LASER -> {
                    glowMidPaint.color = withAlpha(segColor, alpha * 0.85f * g)
                    glowMidPaint.strokeWidth = 3.2f * density * idxRatio + 0.8f * density
                    canvas.drawLine(p0.x, p0.y, p1.x, p1.y, glowMidPaint)

                    corePaint.color = withAlpha(Color.WHITE, alpha)
                    corePaint.strokeWidth = 1.4f * density
                    canvas.drawLine(p0.x, p0.y, p1.x, p1.y, corePaint)
                }
                TrailStyle.STARDUST -> {
                    val r = (1.8f + 3.2f * idxRatio) * density
                    sparkPaint.color = withAlpha(segColor, alpha * 0.85f * g)
                    canvas.drawCircle(p1.x, p1.y, r * 1.9f, sparkPaint)
                    sparkCorePaint.color = withAlpha(Color.WHITE, alpha * 0.95f)
                    canvas.drawCircle(p1.x, p1.y, r * 0.65f, sparkCorePaint)
                }
                TrailStyle.LIGHTNING -> {
                    val jitter = 5.5f * density
                    val jx = (p0.x + p1.x) * 0.5f + (Random.nextFloat() - 0.5f) * jitter * 2f
                    val jy = (p0.y + p1.y) * 0.5f + (Random.nextFloat() - 0.5f) * jitter * 2f
                    trailPath.reset()
                    trailPath.moveTo(p0.x, p0.y)
                    trailPath.lineTo(jx, jy)
                    trailPath.lineTo(p1.x, p1.y)

                    glowMidPaint.color = withAlpha(segColor, alpha * 0.9f * g)
                    glowMidPaint.strokeWidth = 5f * density * idxRatio + 1f * density
                    canvas.drawPath(trailPath, glowMidPaint)

                    corePaint.color = withAlpha(Color.WHITE, alpha)
                    corePaint.strokeWidth = 2f * density
                    canvas.drawPath(trailPath, corePaint)
                }
            }
        }
    }

    private fun drawSparks(canvas: Canvas, now: Long) {
        val it = sparks.iterator()
        while (it.hasNext()) {
            val s = it.next()
            val elapsed = (now - s.bornMs).toFloat()
            if (elapsed >= s.lifeMs) {
                it.remove()
                continue
            }
            val t = elapsed / s.lifeMs
            val ease = 1f - t
            val px = s.x + s.vx * (elapsed / 1000f) * (1f - t * 0.35f)
            val py = s.y + s.vy * (elapsed / 1000f) * (1f - t * 0.35f)
            val color = resolveColor(now, extraHue = s.hueOffset)
            val r = s.size * (0.4f + 0.6f * ease)

            sparkPaint.color = withAlpha(color, ease * 0.85f * glowIntensity)
            canvas.drawCircle(px, py, r * 2.1f, sparkPaint)

            sparkCorePaint.color = withAlpha(Color.WHITE, ease * 0.95f)
            canvas.drawCircle(px, py, r * 0.75f, sparkCorePaint)
        }
    }

    private fun drawNeonGlow(canvas: Canvas, action: Action, p: Float, now: Long) {
        val cx = width / 2f
        val cy = height / 2f
        val size = baseIconSize() * 0.23f
        val alpha = computeFadeAlpha(p)
        val color = resolveColor(now)
        val secondary = resolveColor(now, extraHue = 45f)

        val scale = springScale(p) * (1f + 0.03f * sin(p * PI * 4.0).toFloat())
        val haloRadius = size * (0.72f + 0.10f * sin(p * PI).toFloat())
        arcRect.set(cx - haloRadius, cy - haloRadius, cx + haloRadius, cy + haloRadius)
        val rot = p * 220f
        ringPaint.strokeWidth = 3.2f * density
        ringPaint.color = withAlpha(color, alpha * 0.58f * glowIntensity)
        canvas.drawArc(arcRect, rot, 105f, false, ringPaint)
        ringPaint.color = withAlpha(secondary, alpha * 0.48f * glowIntensity)
        canvas.drawArc(arcRect, rot + 180f, 105f, false, ringPaint)

        val traceProgress = (p / 0.34f).coerceIn(0f, 1f)
        canvas.save()
        canvas.translate(cx, cy)
        canvas.scale(scale, scale)
        buildIconPath(action, size)
        if (traceProgress < 0.99f) {
            tracedPath.reset()
            pathMeasure.setPath(iconPath, false)
            var remaining = pathMeasure.length * traceProgress
            do {
                val len = pathMeasure.length
                if (remaining <= 0f) break
                val drawLen = minOf(len, remaining)
                pathMeasure.getSegment(0f, drawLen, tracedPath, true)
                remaining -= drawLen
            } while (pathMeasure.nextContour())
            drawNeonPath(canvas, tracedPath, color, alpha, glowScale = 1.05f)
        } else {
            drawNeonPath(canvas, iconPath, color, alpha, glowScale = 1.05f + 0.22f * sin(p * PI * 3.0).toFloat())
        }
        canvas.restore()

        drawActionLabel(canvas, action, cx, cy + size * 1.12f, alpha, color, p)
    }

    private fun drawPulseRing(canvas: Canvas, action: Action, p: Float, now: Long) {
        val cx = width / 2f
        val cy = height / 2f
        val size = baseIconSize() * 0.20f
        val alpha = computeFadeAlpha(p)
        val color = resolveColor(now)

        for (i in 0..2) {
            val rp = ((p - i * 0.14f) / 0.72f).coerceIn(0f, 1f)
            if (rp <= 0f) continue
            val radius = size * (0.45f + easeOutCubic(rp) * 1.85f)
            val rAlpha = ((1f - rp) * 0.78f * glowIntensity).coerceIn(0f, 1f)
            ringPaint.color = withAlpha(resolveColor(now, extraHue = i * 28f), rAlpha)
            ringPaint.strokeWidth = (4.8f - rp * 3.0f) * density
            canvas.drawCircle(cx, cy, radius, ringPaint)
        }

        val scale = springScale(p)
        canvas.save()
        canvas.translate(cx, cy)
        canvas.scale(scale, scale)
        buildIconPath(action, size)
        drawNeonPath(canvas, iconPath, color, alpha, glowScale = 1.0f)
        canvas.restore()

        drawActionLabel(canvas, action, cx, cy + size * 1.15f, alpha, color, p)
    }

    private fun drawSlideShift(canvas: Canvas, action: Action, p: Float, now: Long) {
        val cx = width / 2f
        val cy = height / 2f
        val size = baseIconSize() * 0.21f
        val alpha = computeFadeAlpha(p)
        val color = resolveColor(now)

        val sweep = easeOutCubic(p) * 95f * density - 42f * density
        val dirX = when (action) {
            Action.PREVIOUS -> -1f
            Action.NEXT -> 1f
            else -> 0f
        }
        val dirY = when (action) {
            Action.PAUSE -> -1f
            Action.PLAY -> 1f
            else -> 0f
        }

        buildIconPath(action, size)
        for (echo in 2 downTo 1) {
            val lag = echo * 18f * density
            canvas.save()
            canvas.translate(cx + dirX * (sweep - lag), cy + dirY * (sweep - lag))
            drawNeonPath(canvas, iconPath, resolveColor(now, extraHue = echo * 30f), alpha * (0.34f / echo), 0.85f)
            canvas.restore()
        }

        canvas.save()
        canvas.translate(cx + dirX * sweep, cy + dirY * sweep)
        val scale = 0.9f + 0.14f * sin(p * PI).toFloat()
        canvas.scale(scale, scale)
        drawNeonPath(canvas, iconPath, color, alpha, glowScale = 1.05f)
        canvas.restore()

        drawActionLabel(canvas, action, cx, cy + size * 1.12f, alpha, color, p)
    }

    private fun drawWaveBars(canvas: Canvas, action: Action, p: Float, now: Long) {
        val cx = width / 2f
        val cy = height / 2f
        val size = baseIconSize() * 0.18f
        val alpha = computeFadeAlpha(p)
        val color = resolveColor(now)

        val barCount = 8
        val spacing = 10f * density
        barPaint.strokeWidth = 4.2f * density
        for (side in listOf(-1, 1)) {
            for (i in 0 until barCount) {
                val x = cx + side * (size * 0.78f + i * spacing)
                val wave = 0.25f + 0.75f * abs(sin(p * 11f + i * 0.62f)).toFloat()
                val taper = (1f - i * 0.085f).coerceAtLeast(0.25f)
                val halfH = size * 0.56f * wave * taper * (0.65f + 0.35f * sin(p * PI).toFloat())
                barPaint.color = withAlpha(resolveColor(now, extraHue = i * 16f), alpha * 0.88f * glowIntensity)
                canvas.drawLine(x, cy - halfH, x, cy + halfH, barPaint)
            }
        }

        val scale = springScale(p)
        canvas.save()
        canvas.translate(cx, cy)
        canvas.scale(scale, scale)
        buildIconPath(action, size)
        drawNeonPath(canvas, iconPath, color, alpha, glowScale = 0.95f)
        canvas.restore()

        drawActionLabel(canvas, action, cx, cy + size * 1.15f, alpha, color, p)
    }

    private fun drawMinimalFade(canvas: Canvas, action: Action, p: Float) {
        val cx = width / 2f
        val cy = height / 2f
        val size = baseIconSize() * 0.18f
        val alpha = computeFadeAlpha(p) * 0.6f
        val lift = (1f - easeOutCubic(p)) * 12f * density

        canvas.save()
        canvas.translate(cx, cy + lift)
        buildIconPath(action, size)
        corePaint.color = withAlpha(Color.WHITE, alpha)
        corePaint.strokeWidth = 2.6f * density
        canvas.drawPath(iconPath, corePaint)
        canvas.restore()

        drawActionLabel(canvas, action, cx, cy + size * 1.05f, alpha, Color.WHITE, p)
    }

    private fun drawEdgeLightStyle(canvas: Canvas, action: Action, p: Float, now: Long) {
        drawEdgeLight(canvas, action, p, now, strength = 1.0f)
        val cx = width / 2f
        val cy = height / 2f
        val size = baseIconSize() * 0.18f
        val alpha = computeFadeAlpha(p) * 0.85f
        val color = resolveColor(now)
        canvas.save()
        canvas.translate(cx, cy)
        buildIconPath(action, size)
        drawNeonPath(canvas, iconPath, color, alpha, glowScale = 0.85f)
        canvas.restore()
        drawActionLabel(canvas, action, cx, cy + size * 1.08f, alpha, color, p)
    }

    private fun drawEdgeLight(canvas: Canvas, action: Action, p: Float, now: Long, strength: Float) {
        val alpha = computeFadeAlpha(p) * strength * glowIntensity
        val color = resolveColor(now)
        val band = minOf(width, height) * 0.16f

        val shader = when (action) {
            Action.NEXT -> LinearGradient(
                width.toFloat(), 0f, width - band, 0f,
                withAlpha(color, alpha * 0.85f), Color.TRANSPARENT, Shader.TileMode.CLAMP
            )
            Action.PREVIOUS -> LinearGradient(
                0f, 0f, band, 0f,
                withAlpha(color, alpha * 0.85f), Color.TRANSPARENT, Shader.TileMode.CLAMP
            )
            Action.PAUSE -> LinearGradient(
                0f, 0f, 0f, band,
                withAlpha(color, alpha * 0.85f), Color.TRANSPARENT, Shader.TileMode.CLAMP
            )
            Action.PLAY -> LinearGradient(
                0f, height.toFloat(), 0f, height - band,
                withAlpha(color, alpha * 0.85f), Color.TRANSPARENT, Shader.TileMode.CLAMP
            )
        }
        fillPaint.shader = shader
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fillPaint)
        fillPaint.shader = null
    }

    private fun drawDoubleChevron(canvas: Canvas, action: Action, p: Float, now: Long) {
        val cx = width / 2f
        val cy = height / 2f
        val size = baseIconSize() * 0.18f
        val alpha = computeFadeAlpha(p)
        val dirX = when (action) {
            Action.PREVIOUS -> -1f
            Action.NEXT -> 1f
            else -> 0f
        }
        val dirY = when (action) {
            Action.PAUSE -> -1f
            Action.PLAY -> 1f
            else -> 0f
        }

        for (i in 0..2) {
            val offset = ((p * 2.2f - i * 0.35f) * 58f * density) - 24f * density
            val waveAlpha = (alpha * (0.45f + 0.55f * abs(sin(p * PI * 2.0 - i * 0.7)).toFloat())).coerceIn(0f, 1f)
            val color = resolveColor(now, extraHue = i * 26f)
            val r = size * 0.42f

            chevronPath.reset()
            when (action) {
                Action.NEXT -> {
                    chevronPath.moveTo(-r * 0.45f, -r * 0.75f)
                    chevronPath.lineTo(r * 0.45f, 0f)
                    chevronPath.lineTo(-r * 0.45f, r * 0.75f)
                }
                Action.PREVIOUS -> {
                    chevronPath.moveTo(r * 0.45f, -r * 0.75f)
                    chevronPath.lineTo(-r * 0.45f, 0f)
                    chevronPath.lineTo(r * 0.45f, r * 0.75f)
                }
                Action.PAUSE -> {
                    chevronPath.moveTo(-r * 0.75f, r * 0.45f)
                    chevronPath.lineTo(0f, -r * 0.45f)
                    chevronPath.lineTo(r * 0.75f, r * 0.45f)
                }
                Action.PLAY -> {
                    chevronPath.moveTo(-r * 0.75f, -r * 0.45f)
                    chevronPath.lineTo(0f, r * 0.45f)
                    chevronPath.lineTo(r * 0.75f, -r * 0.45f)
                }
            }
            canvas.save()
            canvas.translate(cx + dirX * offset, cy + dirY * offset)
            drawNeonPath(canvas, chevronPath, color, waveAlpha, glowScale = 0.9f)
            canvas.restore()
        }

        drawActionLabel(canvas, action, cx, cy + size * 1.35f, alpha, resolveColor(now), p)
    }

    private fun drawGalaxyOrbit(canvas: Canvas, action: Action, p: Float, now: Long) {
        val cx = width / 2f
        val cy = height / 2f
        val size = baseIconSize() * 0.20f
        val alpha = computeFadeAlpha(p)
        val color = resolveColor(now)

        val orbitA = size * 1.05f
        val orbitB = size * 0.48f
        val count = 12
        for (i in 0 until count) {
            val angle = p * 2.0 * PI * 1.5 + i * (2.0 * PI / count)
            val px = cx + (cos(angle) * orbitA).toFloat()
            val py = cy + (sin(angle) * orbitB).toFloat()
            val depth = (0.45f + 0.55f * ((sin(angle) + 1.0) * 0.5)).toFloat()
            val r = (2.4f + 2.8f * depth) * density
            val pColor = resolveColor(now, extraHue = i * 25f)
            sparkPaint.color = withAlpha(pColor, alpha * depth * 0.9f * glowIntensity)
            canvas.drawCircle(px, py, r * 2.0f, sparkPaint)
            sparkCorePaint.color = withAlpha(Color.WHITE, alpha * depth)
            canvas.drawCircle(px, py, r * 0.6f, sparkCorePaint)
        }

        val scale = springScale(p)
        canvas.save()
        canvas.translate(cx, cy)
        canvas.scale(scale, scale)
        buildIconPath(action, size)
        drawNeonPath(canvas, iconPath, color, alpha, glowScale = 1.0f)
        canvas.restore()

        drawActionLabel(canvas, action, cx, cy + size * 1.15f, alpha, color, p)
    }

    private fun drawWarpStreaks(canvas: Canvas, action: Action, p: Float, now: Long) {
        val cx = width / 2f
        val cy = height / 2f
        val size = baseIconSize() * 0.19f
        val alpha = computeFadeAlpha(p)
        val color = resolveColor(now)
        val maxR = minOf(width, height) * 0.48f

        barPaint.strokeWidth = 2.6f * density
        for (i in 0 until 16) {
            val angle = i * (2.0 * PI / 16.0) + p * 0.4
            val inner = size * 0.55f + easeOutCubic(p) * maxR * 0.45f
            val outer = inner + (18f + 38f * sin(p * PI).toFloat()) * density
            val x1 = cx + (cos(angle) * inner).toFloat()
            val y1 = cy + (sin(angle) * inner).toFloat()
            val x2 = cx + (cos(angle) * outer).toFloat()
            val y2 = cy + (sin(angle) * outer).toFloat()
            barPaint.color = withAlpha(resolveColor(now, extraHue = i * 20f), alpha * 0.72f * glowIntensity)
            canvas.drawLine(x1, y1, x2, y2, barPaint)
        }

        val scale = springScale(p)
        canvas.save()
        canvas.translate(cx, cy)
        canvas.scale(scale, scale)
        buildIconPath(action, size)
        drawNeonPath(canvas, iconPath, color, alpha, glowScale = 1.0f)
        canvas.restore()

        drawActionLabel(canvas, action, cx, cy + size * 1.12f, alpha, color, p)
    }

    private fun drawLiquidBloom(canvas: Canvas, action: Action, p: Float, now: Long) {
        val cx = width / 2f
        val cy = height / 2f
        val size = baseIconSize() * 0.21f
        val alpha = computeFadeAlpha(p)
        val color = resolveColor(now)

        val bloomR = size * (0.85f + easeOutCubic(p) * 1.45f)
        fillPaint.shader = RadialGradient(
            cx, cy, bloomR,
            withAlpha(color, alpha * 0.42f * glowIntensity),
            Color.TRANSPARENT,
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, bloomR, fillPaint)
        fillPaint.shader = null

        val scale = springScale(p)
        canvas.save()
        canvas.translate(cx, cy)
        canvas.scale(scale, scale)
        buildIconPath(action, size)
        drawNeonPath(canvas, iconPath, color, alpha, glowScale = 1.1f)
        canvas.restore()

        drawActionLabel(canvas, action, cx, cy + size * 1.15f, alpha, color, p)
    }

    private fun drawNeonPath(
        canvas: Canvas,
        path: Path,
        color: Int,
        alpha: Float,
        glowScale: Float
    ) {
        val g = glowIntensity
        glowOuterPaint.color = withAlpha(color, alpha * 0.78f * g)
        glowOuterPaint.strokeWidth = 11f * density * glowScale
        canvas.drawPath(path, glowOuterPaint)

        glowMidPaint.color = withAlpha(color, alpha * 0.96f * g)
        glowMidPaint.strokeWidth = 5.5f * density * glowScale
        canvas.drawPath(path, glowMidPaint)

        corePaint.color = withAlpha(Color.WHITE, alpha * 0.95f)
        corePaint.strokeWidth = 2.6f * density
        canvas.drawPath(path, corePaint)
    }

    private fun drawActionLabel(
        canvas: Canvas,
        action: Action,
        x: Float,
        y: Float,
        alpha: Float,
        color: Int,
        p: Float
    ) {
        if (!showActionLabel) return
        val resId = when (action) {
            Action.PREVIOUS -> R.string.gesture_previous
            Action.NEXT -> R.string.gesture_next
            Action.PAUSE -> R.string.gesture_pause
            Action.PLAY -> R.string.gesture_play
        }
        val rise = (1f - easeOutCubic((p / 0.35f).coerceIn(0f, 1f))) * 10f * density
        labelPaint.color = withAlpha(color, alpha * 0.9f)
        canvas.drawText(context.getString(resId).uppercase(), x, y + rise, labelPaint)
    }

    private fun buildIconPath(action: Action, size: Float) {
        val r = size * 0.42f
        iconPath.reset()
        when (action) {
            Action.PLAY -> {
                iconPath.moveTo(-r * 0.55f, -r * 0.85f)
                iconPath.lineTo(r * 0.85f, 0f)
                iconPath.lineTo(-r * 0.55f, r * 0.85f)
                iconPath.close()
            }
            Action.PAUSE -> {
                val barW = r * 0.34f
                val gap = r * 0.22f
                iconPath.addRect(-gap - barW, -r * 0.82f, -gap, r * 0.82f, Path.Direction.CW)
                iconPath.addRect(gap, -r * 0.82f, gap + barW, r * 0.82f, Path.Direction.CW)
            }
            Action.NEXT -> {
                iconPath.moveTo(-r * 0.85f, -r * 0.78f)
                iconPath.lineTo(r * 0.30f, 0f)
                iconPath.lineTo(-r * 0.85f, r * 0.78f)
                iconPath.close()
                iconPath.addRect(r * 0.48f, -r * 0.78f, r * 0.78f, r * 0.78f, Path.Direction.CW)
            }
            Action.PREVIOUS -> {
                iconPath.addRect(-r * 0.78f, -r * 0.78f, -r * 0.48f, r * 0.78f, Path.Direction.CW)
                iconPath.moveTo(r * 0.85f, -r * 0.78f)
                iconPath.lineTo(-r * 0.30f, 0f)
                iconPath.lineTo(r * 0.85f, r * 0.78f)
                iconPath.close()
            }
        }
    }

    private fun spawnActionBurst(cx: Float, cy: Float, action: Action, now: Long) {
        val baseAngle = when (action) {
            Action.NEXT -> 0.0
            Action.PREVIOUS -> PI
            Action.PAUSE -> -PI / 2.0
            Action.PLAY -> PI / 2.0
        }
        repeat(18) { i ->
            val spread = if (i < 10) (Random.nextDouble() - 0.5) * 1.4 else Random.nextDouble() * 2.0 * PI
            val angle = if (i < 10) baseAngle + spread else spread
            val speed = (85f + Random.nextFloat() * 165f) * density
            sparks.add(
                Spark(
                    x = cx,
                    y = cy,
                    vx = (cos(angle) * speed).toFloat(),
                    vy = (sin(angle) * speed).toFloat(),
                    size = (1.6f + Random.nextFloat() * 2.6f) * density,
                    bornMs = now,
                    lifeMs = 450f + Random.nextFloat() * 380f,
                    hueOffset = Random.nextFloat() * 60f
                )
            )
        }
        trimSparks()
    }

    private fun spawnTouchSparks(x: Float, y: Float, dx: Float, dy: Float, count: Int, now: Long) {
        repeat(count) {
            val speed = (30f + Random.nextFloat() * 75f) * density
            val angle = Random.nextDouble() * 2.0 * PI
            sparks.add(
                Spark(
                    x = x,
                    y = y,
                    vx = (cos(angle) * speed - dx * 2f).toFloat(),
                    vy = (sin(angle) * speed - dy * 2f).toFloat(),
                    size = (1.2f + Random.nextFloat() * 1.8f) * density,
                    bornMs = now,
                    lifeMs = 260f + Random.nextFloat() * 240f,
                    hueOffset = Random.nextFloat() * 45f
                )
            )
        }
        trimSparks()
    }

    private fun trimSparks() {
        while (sparks.size > 85) {
            sparks.removeAt(0)
        }
    }

    private fun baseIconSize(): Float = minOf(width, height).coerceAtLeast(1) * iconScale

    private fun resolveColor(nowMs: Long, extraHue: Float = 0f): Int {
        if (useAlbumArtColor) {
            val albumColor = DrivingStateMonitor.currentState.albumAccentColor
            if (albumColor != 0) return albumColor
        }
        if (!currentGlow.isRainbow) return currentGlow.colorHex
        val hue = ((nowMs % 4000L) / 4000f * 360f + extraHue) % 360f
        hsvScratch[0] = if (hue < 0f) hue + 360f else hue
        hsvScratch[1] = 0.88f
        hsvScratch[2] = 1f
        return Color.HSVToColor(hsvScratch)
    }

    private fun springScale(p: Float): Float {
        if (p < 0.28f) {
            val t = p / 0.28f
            val c = 1.9f
            val tm = t - 1f
            return (0.62f + 0.42f * (1f + (c + 1f) * tm * tm * tm + c * tm * tm)).coerceIn(0.6f, 1.18f)
        }
        return 1.04f - ((p - 0.28f) / 0.72f) * 0.08f
    }

    private fun easeOutCubic(t: Float): Float {
        val inv = 1f - t.coerceIn(0f, 1f)
        return 1f - inv * inv * inv
    }

    private fun computeFadeAlpha(p: Float): Float = when {
        p < 0.12f -> (p / 0.12f).coerceIn(0f, 1f)
        p < 0.68f -> 1f
        else -> (1f - (p - 0.68f) / 0.32f).coerceIn(0f, 1f)
    }

    private fun withAlpha(color: Int, alpha: Float): Int {
        val a = (alpha.coerceIn(0f, 1f) * 255).toInt()
        return (color and 0x00FFFFFF) or (a shl 24)
    }
}
