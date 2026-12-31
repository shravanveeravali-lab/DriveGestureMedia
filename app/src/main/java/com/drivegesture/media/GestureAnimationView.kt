package com.drivegesture.media

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RectF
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
 * Pure Canvas AMOLED animation engine — silky smooth, lively, zero external libraries.
 * Features:
 *  - Self-tracing glowing neon outline icons (Play / Pause / Next / Previous)
 *  - Rotating neon halo arcs + elastic spring physics + breathing glow
 *  - Energy spark particle bursts radiating along the swipe direction
 *  - Butter-smooth quadratic Bézier finger trail with fingertip sparks
 *  - 10 vivid OLED neon colors + dynamic Prism Rainbow hue cycling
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

    private val trailPoints = ArrayList<TrailPoint>(110)
    private val sparks = ArrayList<Spark>(80)
    private var lastTrailCleanup = 0L
    private var lastTrailSparkMs = 0L
    private var lastTouchX = 0f
    private var lastTouchY = 0f

    private var currentAction: Action? = null
    private var currentStyle: AnimationStyle = AnimationStyle.NEON_GLOW
    private var currentGlow: GlowColor = GlowColor.CYAN
    private var showTrail: Boolean = true
    private var showActionLabel: Boolean = true
    private var animProgress: Float = 1f
    private var actionAnimator: ValueAnimator? = null

    private val density = resources.displayMetrics.density
    private val arcRect = RectF()
    private val iconPath = Path()
    private val tracedPath = Path()
    private val trailPath = Path()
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
        showTrail = AppPrefs.swipeTrailEnabled(context)
        showActionLabel = AppPrefs.showGestureText(context)
    }

    /** Renders the silky Bézier glowing finger trail + drifting fingertip sparks. */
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
                if (trailPoints.size > 95) {
                    trailPoints.removeAt(0)
                }
                if (now - lastTrailSparkMs > 28L && (dx * dx + dy * dy) > 16f) {
                    spawnTouchSparks(event.x, event.y, dx, dy, count = 2, now = now)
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

    /** Triggers the lively swipe animation + directional spark burst. */
    fun playAction(action: Action) {
        reloadPreferences()
        startActionAnimation(action, durationMs = if (currentStyle == AnimationStyle.MINIMAL_FADE) 700L else 1050L)
    }

    /** In-settings live preview for the chosen style and color. */
    fun preview(style: AnimationStyle, color: GlowColor, action: Action = Action.NEXT) {
        currentStyle = style
        currentGlow = color
        startActionAnimation(action, durationMs = 1150L)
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

        // 1. Draw silky fading neon finger trail
        if (showTrail && trailPoints.isNotEmpty()) {
            val trailLife = 460f
            if (now - lastTrailCleanup > 16L) {
                trailPoints.removeAll { now - it.timeMs > trailLife }
                lastTrailCleanup = now
            }
            if (trailPoints.size >= 2) {
                drawSmoothTrail(canvas, now, trailLife)
                needsNextFrame = true
            } else if (trailPoints.isNotEmpty()) {
                needsNextFrame = true
            }
        }

        // 2. Draw floating energy sparks
        if (sparks.isNotEmpty()) {
            drawSparks(canvas, now)
            needsNextFrame = true
        }

        // 3. Draw active icon animation
        val action = currentAction
        if (action != null && animProgress < 1f) {
            when (currentStyle) {
                AnimationStyle.NEON_GLOW -> drawNeonGlow(canvas, action, animProgress, now)
                AnimationStyle.PULSE_RING -> drawPulseRing(canvas, action, animProgress, now)
                AnimationStyle.SLIDE_SHIFT -> drawSlideShift(canvas, action, animProgress, now)
                AnimationStyle.WAVE_BARS -> drawWaveBars(canvas, action, animProgress, now)
                AnimationStyle.MINIMAL_FADE -> drawMinimalFade(canvas, action, animProgress)
            }
            needsNextFrame = true
        }

        if (needsNextFrame) {
            postInvalidateOnAnimation()
        }
    }

    private fun drawSmoothTrail(canvas: Canvas, now: Long, lifeMs: Float) {
        for (i in 1 until trailPoints.size) {
            val p0 = trailPoints[i - 1]
            val p1 = trailPoints[i]
            val age = (now - p1.timeMs).coerceAtLeast(0L)
            val lifeRatio = (1f - age / lifeMs).coerceIn(0f, 1f)
            val idxRatio = i.toFloat() / trailPoints.size.toFloat()
            val alpha = (lifeRatio * idxRatio).coerceIn(0f, 1f)
            if (alpha <= 0.02f) continue

            val segColor = resolveColor(now, extraHue = p1.hueOffset * 0.4f)

            trailPath.reset()
            trailPath.moveTo(p0.x, p0.y)
            val midX = (p0.x + p1.x) * 0.5f
            val midY = (p0.y + p1.y) * 0.5f
            trailPath.quadTo(p0.x, p0.y, midX, midY)
            trailPath.lineTo(p1.x, p1.y)

            glowOuterPaint.color = withAlpha(segColor, alpha * 0.65f)
            glowOuterPaint.strokeWidth = 15f * density * idxRatio + 2.5f * density
            canvas.drawPath(trailPath, glowOuterPaint)

            glowMidPaint.color = withAlpha(segColor, alpha * 0.92f)
            glowMidPaint.strokeWidth = 6.5f * density * idxRatio + 1.5f * density
            canvas.drawPath(trailPath, glowMidPaint)

            corePaint.color = withAlpha(Color.WHITE, alpha * 0.95f)
            corePaint.strokeWidth = 2.6f * density * idxRatio + 0.9f * density
            canvas.drawPath(trailPath, corePaint)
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

            sparkPaint.color = withAlpha(color, ease * 0.85f)
            canvas.drawCircle(px, py, r * 2.1f, sparkPaint)

            sparkCorePaint.color = withAlpha(Color.WHITE, ease * 0.95f)
            canvas.drawCircle(px, py, r * 0.75f, sparkCorePaint)
        }
    }

    /** Lively Neon Glow: self-tracing icon outline + rotating neon halo arcs + spring pop. */
    private fun drawNeonGlow(canvas: Canvas, action: Action, p: Float, now: Long) {
        val cx = width / 2f
        val cy = height / 2f
        val size = minOf(width, height).coerceAtLeast(1) * 0.23f
        val alpha = computeFadeAlpha(p)
        val color = resolveColor(now)
        val secondary = resolveColor(now, extraHue = 45f)

        // Elastic overshoot entry + gentle breathing pulse
        val scale = springScale(p) * (1f + 0.03f * sin(p * PI * 4.0).toFloat())

        // Dual rotating glowing halo arcs around the icon
        val haloRadius = size * (0.72f + 0.10f * sin(p * PI).toFloat())
        arcRect.set(cx - haloRadius, cy - haloRadius, cx + haloRadius, cy + haloRadius)
        val rot = p * 220f
        ringPaint.strokeWidth = 3.2f * density
        ringPaint.color = withAlpha(color, alpha * 0.58f)
        canvas.drawArc(arcRect, rot, 105f, false, ringPaint)
        ringPaint.color = withAlpha(secondary, alpha * 0.48f)
        canvas.drawArc(arcRect, rot + 180f, 105f, false, ringPaint)

        // Trace the neon tube outline smoothly from 0 -> 100% during first 35% of the animation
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
            drawNeonPath(canvas, iconPath, color, alpha, glowScale = 1.05f + 0.25f * sin(p * PI * 3.0).toFloat())
        }
        canvas.restore()

        drawActionLabel(canvas, action, cx, cy + size * 1.12f, alpha, color, p)
    }

    /** Triple staggered sonar shockwave rings + springy glowing icon. */
    private fun drawPulseRing(canvas: Canvas, action: Action, p: Float, now: Long) {
        val cx = width / 2f
        val cy = height / 2f
        val size = minOf(width, height).coerceAtLeast(1) * 0.20f
        val alpha = computeFadeAlpha(p)
        val color = resolveColor(now)

        for (i in 0..2) {
            val rp = ((p - i * 0.14f) / 0.72f).coerceIn(0f, 1f)
            if (rp <= 0f) continue
            val radius = size * (0.45f + easeOutCubic(rp) * 1.85f)
            val rAlpha = ((1f - rp) * 0.78f).coerceIn(0f, 1f)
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

    /** Sweeping directional launch with triple fading neon motion echoes. */
    private fun drawSlideShift(canvas: Canvas, action: Action, p: Float, now: Long) {
        val cx = width / 2f
        val cy = height / 2f
        val size = minOf(width, height).coerceAtLeast(1) * 0.21f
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
            val echoColor = resolveColor(now, extraHue = echo * 30f)
            drawNeonPath(canvas, iconPath, echoColor, alpha * (0.34f / echo), glowScale = 0.85f)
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

    /** Organic flowing multi-frequency equalizer spectrum flanking the icon. */
    private fun drawWaveBars(canvas: Canvas, action: Action, p: Float, now: Long) {
        val cx = width / 2f
        val cy = height / 2f
        val size = minOf(width, height).coerceAtLeast(1) * 0.18f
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
                barPaint.color = withAlpha(resolveColor(now, extraHue = i * 16f), alpha * 0.88f)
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

    /** Sleek minimal outline fade with delicate ring for lowest AMOLED battery drain. */
    private fun drawMinimalFade(canvas: Canvas, action: Action, p: Float) {
        val cx = width / 2f
        val cy = height / 2f
        val size = minOf(width, height).coerceAtLeast(1) * 0.18f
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

    private fun drawNeonPath(
        canvas: Canvas,
        path: Path,
        color: Int,
        alpha: Float,
        glowScale: Float
    ) {
        glowOuterPaint.color = withAlpha(color, alpha * 0.78f)
        glowOuterPaint.strokeWidth = 11f * density * glowScale
        canvas.drawPath(path, glowOuterPaint)

        glowMidPaint.color = withAlpha(color, alpha * 0.96f)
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
        while (sparks.size > 75) {
            sparks.removeAt(0)
        }
    }

    private fun resolveColor(nowMs: Long, extraHue: Float = 0f): Int {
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
