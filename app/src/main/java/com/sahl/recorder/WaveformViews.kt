package com.sahl.recorder

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import kotlin.math.max
import kotlin.math.min

/**
 * Smooth live Canvas amplitude visualizer displayed during active recording.
 * Scrolling bars rendered in Sahl Gold with subtle emerald baseline.
 */
class LiveWaveformView(context: Context) : View(context) {
    private val maxBars = 48
    private val levels = FloatArray(maxBars) { 0f }
    private var head = 0
    private var count = 0
    private var recording = false
    private var paused = false

    private var activeColor = SahlUi.GOLD
    private var idleColor = 0xFF1F4B3E.toInt()
    private var centerLineColor = 0x44E5BC54.toInt()
    private var pausedColor = 0x88E5BC54.toInt()

    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val rect = RectF()

    fun applyPalette(p: SahlUi.Palette) {
        activeColor = p.goldFill
        idleColor = p.ring
        centerLineColor = p.goldBorder
        pausedColor = if (p.dark) 0x88E5BC54.toInt() else 0x88B88922.toInt()
        invalidate()
    }

    fun setState(isRecording: Boolean, isPaused: Boolean) {
        recording = isRecording
        paused = isPaused
        invalidate()
    }

    fun pushAmplitude(normalized: Float) {
        levels[head] = normalized.coerceIn(0.05f, 1f)
        head = (head + 1) % maxBars
        if (count < maxBars) count++
        invalidate()
    }

    fun reset() {
        levels.fill(0f)
        head = 0
        count = 0
        recording = false
        paused = false
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val midY = h / 2f

        // Center baseline
        linePaint.color = centerLineColor
        linePaint.strokeWidth = SahlUi.dpF(context, 1f)
        canvas.drawLine(0f, midY, w, midY, linePaint)

        val totalSlot = w / maxBars
        val barWidth = max(SahlUi.dpF(context, 2.5f), totalSlot * 0.56f)
        val corner = barWidth / 2f
        val maxHalfHeight = (h * 0.44f)
        val minHalfHeight = SahlUi.dpF(context, 2.5f)

        for (i in 0 until maxBars) {
            val sampleIndexFromEnd = maxBars - 1 - i
            val level = if (sampleIndexFromEnd < count) {
                val idx = (head - 1 - sampleIndexFromEnd + maxBars * 2) % maxBars
                levels[idx]
            } else {
                0f
            }

            val cx = i * totalSlot + totalSlot / 2f
            val halfH = if (level > 0f) {
                max(minHalfHeight, level * maxHalfHeight)
            } else {
                minHalfHeight
            }

            barPaint.color = when {
                level <= 0f -> idleColor
                paused -> pausedColor
                recording -> activeColor
                else -> idleColor
            }
            rect.set(cx - barWidth / 2f, midY - halfH, cx + barWidth / 2f, midY + halfH)
            canvas.drawRoundRect(rect, corner, corner, barPaint)
        }
    }
}

/**
 * Interactive custom Canvas waveform scrubber for playback (zero stock SeekBar).
 * Renders Sahl Gold played bars, bookmark marker pins, and supports tap + drag scrubbing.
 */
class WaveformScrubberView(context: Context) : View(context) {
    private var peaks: List<Float> = List(72) { 0.16f }
    private var progress: Float = 0f
    private var durationMs: Long = 0L
    private var bookmarks: List<RecordingBookmark> = emptyList()
    private var dragging = false

    private var playedColor = SahlUi.GOLD
    private var unplayedColor = 0xFF28594B.toInt()
    private var markerColor = SahlUi.GOLD
    private var thumbColor = 0xFFF7D36A.toInt()

    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val markerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val rect = RectF()

    var onSeek: ((positionMs: Long, fromUser: Boolean) -> Unit)? = null

    fun applyPalette(p: SahlUi.Palette) {
        playedColor = p.goldFill
        unplayedColor = if (p.dark) 0xFF235244.toInt() else 0xFFC5CFC9.toInt()
        markerColor = if (p.dark) 0xFFF7D36A.toInt() else 0xFF0B5D4B.toInt()
        thumbColor = if (p.dark) 0xFFFFF3CC.toInt() else 0xFF0B5D4B.toInt()
        invalidate()
    }

    fun setData(peaks: List<Float>, durationMs: Long, bookmarks: List<RecordingBookmark>) {
        this.peaks = if (peaks.isEmpty()) List(72) { 0.16f } else peaks
        this.durationMs = durationMs.coerceAtLeast(0L)
        this.bookmarks = bookmarks
        invalidate()
    }

    fun setProgress(positionMs: Long, totalMs: Long) {
        if (dragging) return
        durationMs = totalMs.coerceAtLeast(0L)
        progress = if (durationMs > 0L) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val padH = SahlUi.dpF(context, 8f)
        val w = width.toFloat() - padH * 2f
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val topPad = SahlUi.dpF(context, 14f)
        val bottomPad = SahlUi.dpF(context, 6f)
        val usableH = h - topPad - bottomPad
        val midY = topPad + usableH / 2f

        val n = peaks.size
        val slot = w / n
        val barW = max(SahlUi.dpF(context, 2.2f), slot * 0.58f)
        val corner = barW / 2f
        val maxHalf = usableH * 0.48f
        val minHalf = SahlUi.dpF(context, 2.5f)

        for (i in 0 until n) {
            val frac = i.toFloat() / max(1, n - 1)
            val amp = peaks[i].coerceIn(0.08f, 1f)
            val halfH = max(minHalf, amp * maxHalf)
            val cx = padH + i * slot + slot / 2f
            barPaint.color = if (frac <= progress) playedColor else unplayedColor
            rect.set(cx - barW / 2f, midY - halfH, cx + barW / 2f, midY + halfH)
            canvas.drawRoundRect(rect, corner, corner, barPaint)
        }

        // Bookmark pins
        if (durationMs > 0L) {
            markerPaint.color = markerColor
            markerPaint.strokeWidth = SahlUi.dpF(context, 1.5f)
            dotPaint.color = markerColor
            val dotR = SahlUi.dpF(context, 3.8f)
            for (b in bookmarks) {
                val frac = (b.positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
                val x = padH + frac * w
                canvas.drawLine(x, topPad - SahlUi.dpF(context, 4f), x, h - bottomPad, markerPaint)
                canvas.drawCircle(x, topPad - SahlUi.dpF(context, 7f), dotR, dotPaint)
            }
        }

        // Playhead line + thumb dot
        val playX = padH + progress * w
        markerPaint.color = thumbColor
        markerPaint.strokeWidth = SahlUi.dpF(context, 2.2f)
        canvas.drawLine(playX, topPad, playX, h - bottomPad, markerPaint)
        dotPaint.color = thumbColor
        canvas.drawCircle(playX, midY, SahlUi.dpF(context, 5.5f), dotPaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (durationMs <= 0L) return false
        val padH = SahlUi.dpF(context, 8f)
        val w = (width.toFloat() - padH * 2f).coerceAtLeast(1f)
        val frac = ((event.x - padH) / w).coerceIn(0f, 1f)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                dragging = true
                progress = frac
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                progress = frac
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                dragging = false
                progress = frac
                invalidate()
                onSeek?.invoke((frac * durationMs).toLong(), true)
                performClick()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }
}

/** Custom pure-platform Sahl pill toggle switch (zero stock Switch). */
class SahlToggleView(context: Context) : View(context) {
    var checked: Boolean = false
        set(value) {
            field = value
            invalidate()
        }
    var onToggle: ((Boolean) -> Unit)? = null

    private var onTrack = SahlUi.GOLD
    private var offTrack = 0xFF1F4B3E.toInt()
    private var thumbOn = SahlUi.EMERALD_BG
    private var thumbOff = 0xFFD9E0DC.toInt()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()

    init {
        isClickable = true
        isFocusable = true
        setOnClickListener {
            checked = !checked
            onToggle?.invoke(checked)
        }
    }

    fun applyPalette(p: SahlUi.Palette) {
        onTrack = p.goldFill
        offTrack = p.ring
        thumbOn = p.onGold
        thumbOff = if (p.dark) 0xFFE9EEEB.toInt() else 0xFFFFFFFF.toInt()
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(SahlUi.dp(context, 48), SahlUi.dp(context, 28))
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        val r = h / 2f
        paint.color = if (checked) onTrack else offTrack
        rect.set(0f, 0f, w, h)
        canvas.drawRoundRect(rect, r, r, paint)

        val pad = SahlUi.dpF(context, 3.5f)
        val thumbR = (h - pad * 2f) / 2f
        val isRtl = layoutDirection == LAYOUT_DIRECTION_RTL
        val cx = if (checked != isRtl) w - pad - thumbR else pad + thumbR
        paint.color = if (checked) thumbOn else thumbOff
        canvas.drawCircle(cx, h / 2f, thumbR, paint)
    }
}
