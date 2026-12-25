package com.sahl.recorder

import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.media.MediaPlayer
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.io.File
import java.util.UUID
import kotlin.concurrent.thread

/**
 * Lossless AAC/M4A trim editor using pure MediaExtractor + MediaMuxer.
 * Supports draggable emerald/gold handles, bookmark preview, fine-nudge chips,
 * live range preview playback, Save as Copy, and Replace Original.
 */
class TrimActivity : Activity() {
    private lateinit var p: SahlUi.Palette
    private var fileName: String = ""
    private var item: RecordingItem? = null
    private var durationMs: Long = 0L
    private var startMs: Long = 0L
    private var endMs: Long = 0L
    private var busy = false

    private var player: MediaPlayer? = null
    private var prepared = false
    private val handler = Handler(Looper.getMainLooper())

    private lateinit var trimView: TrimWaveformView
    private lateinit var startReadout: TextView
    private lateinit var endReadout: TextView
    private lateinit var durationReadout: TextView
    private lateinit var keptMarksHint: TextView
    private lateinit var previewIcon: ImageView
    private lateinit var copyBtn: TextView
    private lateinit var replaceBtn: TextView

    private val previewTick = object : Runnable {
        override fun run() {
            val mp = player
            if (mp != null && prepared && mp.isPlaying) {
                val pos = mp.currentPosition.toLong()
                trimView.setPlayhead(pos)
                if (pos >= endMs) {
                    mp.pause()
                    mp.seekTo(startMs.toInt())
                    previewIcon.setImageResource(R.drawable.ic_play)
                    trimView.setPlayhead(startMs)
                    return
                }
                handler.postDelayed(this, 50L)
            }
        }
    }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(SahlUi.localize(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        fileName = intent.getStringExtra(EXTRA_FILE_NAME).orEmpty()
        item = RecordingStore.getRecording(this, fileName)
        if (item == null) {
            android.widget.Toast.makeText(this, R.string.player_load_error, android.widget.Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        durationMs = item!!.meta.durationMs.takeIf { it > 0L } ?: RecordingStore.readDurationMs(item!!.file)
        if (durationMs < TrimRangeValidator.MIN_TRIM_DURATION_MS) {
            android.widget.Toast.makeText(this, R.string.trim_too_short, android.widget.Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        startMs = 0L
        endMs = durationMs

        SahlUi.edgeToEdge(this)
        buildUi()
        SahlUi.applySystemBarAppearance(this, p)
        SahlUi.applyFont(window)
        initPreviewPlayer(item!!)
        updateReadouts()
    }

    private fun buildUi() {
        p = SahlUi.palette(this)
        val rec = item!!

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(p.bg)
        }
        SahlUi.applyInsets(root)

        // Header
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(SahlUi.dp(this@TrimActivity, 8), SahlUi.dp(this@TrimActivity, 10), SahlUi.dp(this@TrimActivity, 16), SahlUi.dp(this@TrimActivity, 6))
        }
        header.addView(SahlUi.iconButton(this, R.drawable.ic_back, getString(R.string.back), p) { finish() })
        header.addView(SahlUi.label(this, getString(R.string.trim_title), p, 19f, bold = true), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply {
            marginStart = SahlUi.dp(this@TrimActivity, 6)
        })
        root.addView(header)

        val scroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false }
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(SahlUi.dp(this@TrimActivity, 18), SahlUi.dp(this@TrimActivity, 8), SahlUi.dp(this@TrimActivity, 18), SahlUi.dp(this@TrimActivity, 24))
        }

        body.addView(SahlUi.label(this, rec.meta.title, p, 17f, bold = true))
        body.addView(
            SahlUi.label(this, getString(R.string.trim_subtitle), p, 13f, color = p.muted),
            LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
                topMargin = SahlUi.dp(this@TrimActivity, 3)
                bottomMargin = SahlUi.dp(this@TrimActivity, 16)
            },
        )

        // Waveform Trim Card
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(SahlUi.dp(this@TrimActivity, 12), SahlUi.dp(this@TrimActivity, 16), SahlUi.dp(this@TrimActivity, 12), SahlUi.dp(this@TrimActivity, 14))
            background = SahlUi.shape(p.surface, SahlUi.dp(this@TrimActivity, 22), SahlUi.dp(this@TrimActivity, 1), p.ring)
        }
        trimView = TrimWaveformView(this).apply {
            applyPalette(p)
            setData(rec.meta.peaks, durationMs, rec.meta.bookmarks)
            onRangeChanged = { s, e ->
                startMs = s
                endMs = e
                updateReadouts()
            }
        }
        card.addView(trimView, LinearLayout.LayoutParams(MATCH_PARENT, SahlUi.dp(this, 164)))

        // Start / Duration / End readout row
        val readoutRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        startReadout = readoutChip(getString(R.string.trim_start_label), p.green)
        durationReadout = readoutChip(getString(R.string.trim_duration_label), p.ink)
        endReadout = readoutChip(getString(R.string.trim_end_label), p.gold)
        readoutRow.addView(startReadout, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginEnd = SahlUi.dp(this@TrimActivity, 6) })
        readoutRow.addView(durationReadout, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginEnd = SahlUi.dp(this@TrimActivity, 6) })
        readoutRow.addView(endReadout, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        card.addView(readoutRow, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = SahlUi.dp(this@TrimActivity, 12) })

        // Fine nudge row
        val nudgeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        nudgeRow.addView(nudgeChip("-1s") { nudgeStart(-1000L) }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginEnd = SahlUi.dp(this@TrimActivity, 6) })
        nudgeRow.addView(nudgeChip("+1s") { nudgeStart(1000L) }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginEnd = SahlUi.dp(this@TrimActivity, 14) })
        nudgeRow.addView(nudgeChip("-1s") { nudgeEnd(-1000L) }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginEnd = SahlUi.dp(this@TrimActivity, 6) })
        nudgeRow.addView(nudgeChip("+1s") { nudgeEnd(1000L) })
        card.addView(nudgeRow, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = SahlUi.dp(this@TrimActivity, 10) })

        val autoTrimChip = SahlUi.chip(this, getString(R.string.trim_auto_silence), p, selected = false, iconRes = R.drawable.ic_silence) {
            val bounds = SilenceSkipper.speechBoundsMs(rec.meta.peaks, durationMs)
            if (bounds != null && TrimRangeValidator.isMeaningfulCut(bounds.startMs, bounds.endMs, durationMs)) {
                startMs = bounds.startMs
                endMs = bounds.endMs
                trimView.setRange(startMs, endMs)
                updateReadouts()
                trimView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            } else {
                SahlUi.toast(trimView, getString(R.string.trim_auto_silence_none))
            }
        }
        card.addView(autoTrimChip, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            topMargin = SahlUi.dp(this@TrimActivity, 10)
        })

        body.addView(card)

        // Kept bookmarks hint
        keptMarksHint = SahlUi.label(this, "", p, 12.5f, color = p.muted).apply {
            gravity = Gravity.CENTER
            textAlignment = View.TEXT_ALIGNMENT_CENTER
        }
        body.addView(keptMarksHint, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
            topMargin = SahlUi.dp(this@TrimActivity, 12)
            bottomMargin = SahlUi.dp(this@TrimActivity, 18)
        })

        // Preview play/pause button centered
        val previewBtn = FrameLayout(this).apply {
            val sz = SahlUi.dp(this@TrimActivity, 62)
            background = SahlUi.ripple(SahlUi.oval(p.greenSoft, SahlUi.dp(this@TrimActivity, 1), p.greenBorder), p.green, sz / 2)
            isClickable = true
            isFocusable = true
            contentDescription = getString(R.string.trim_preview)
            setOnClickListener { togglePreview() }
            previewIcon = ImageView(this@TrimActivity).apply {
                setImageResource(R.drawable.ic_play)
                imageTintList = ColorStateList.valueOf(p.green)
            }
            addView(previewIcon, FrameLayout.LayoutParams(SahlUi.dp(this@TrimActivity, 28), SahlUi.dp(this@TrimActivity, 28), Gravity.CENTER))
        }
        body.addView(previewBtn, LinearLayout.LayoutParams(SahlUi.dp(this, 62), SahlUi.dp(this, 62)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            bottomMargin = SahlUi.dp(this@TrimActivity, 24)
        })

        // Action buttons
        copyBtn = SahlUi.pillButton(this, getString(R.string.trim_save_copy), p, primary = true) {
            executeTrim(replaceOriginal = false)
        }
        body.addView(copyBtn, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
            bottomMargin = SahlUi.dp(this@TrimActivity, 10)
        })

        replaceBtn = SahlUi.pillButton(this, getString(R.string.trim_replace_original), p, primary = false, danger = true) {
            if (!TrimRangeValidator.isMeaningfulCut(startMs, endMs, durationMs)) {
                SahlUi.toast(trimView, getString(R.string.trim_no_change))
                return@pillButton
            }
            SahlUi.showSheet(
                activity = this,
                title = getString(R.string.trim_replace_confirm_title),
                body = getString(R.string.trim_replace_confirm_body),
                actions = listOf(
                    SahlUi.SheetAction(getString(R.string.cancel)),
                    SahlUi.SheetAction(getString(R.string.trim_replace_original), primary = true, danger = true) {
                        executeTrim(replaceOriginal = true)
                    },
                ),
            )
        }
        body.addView(replaceBtn, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

        scroll.addView(body)
        root.addView(scroll, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        setContentView(root)
    }

    private fun readoutChip(caption: String, accentColor: Int): TextView = TextView(this).apply {
        gravity = Gravity.CENTER
        textAlignment = View.TEXT_ALIGNMENT_CENTER
        textSize = 12.5f
        setTextColor(accentColor)
        setPadding(SahlUi.dp(this@TrimActivity, 8), SahlUi.dp(this@TrimActivity, 8), SahlUi.dp(this@TrimActivity, 8), SahlUi.dp(this@TrimActivity, 8))
        background = SahlUi.shape(p.surfaceAlt, SahlUi.dp(this@TrimActivity, 12), SahlUi.dp(this@TrimActivity, 1), p.ring)
        tag = caption
    }

    private fun nudgeChip(text: String, onClick: () -> Unit): TextView = TextView(this).apply {
        val style = SahlUi.numeralStylePref(this@TrimActivity)
        this.text = NumeralFormatter.format(text, style)
        textSize = 12f
        setTextColor(p.ink)
        gravity = Gravity.CENTER
        setPadding(SahlUi.dp(this@TrimActivity, 12), SahlUi.dp(this@TrimActivity, 6), SahlUi.dp(this@TrimActivity, 12), SahlUi.dp(this@TrimActivity, 6))
        val r = SahlUi.dp(this@TrimActivity, 12)
        background = SahlUi.ripple(SahlUi.shape(p.surfaceAlt, r, SahlUi.dp(this@TrimActivity, 1), p.ring), p.green, r)
        setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            onClick()
        }
    }

    private fun nudgeStart(deltaMs: Long) {
        val target = (startMs + deltaMs).coerceIn(0L, (endMs - TrimRangeValidator.MIN_TRIM_DURATION_MS).coerceAtLeast(0L))
        startMs = target
        trimView.setRange(startMs, endMs)
        updateReadouts()
    }

    private fun nudgeEnd(deltaMs: Long) {
        val target = (endMs + deltaMs).coerceIn((startMs + TrimRangeValidator.MIN_TRIM_DURATION_MS).coerceAtMost(durationMs), durationMs)
        endMs = target
        trimView.setRange(startMs, endMs)
        updateReadouts()
    }

    private fun updateReadouts() {
        val style = SahlUi.numeralStylePref(this)
        startReadout.text = "${startReadout.tag}\n${TimeFormatter.formatDuration(startMs, style)}"
        durationReadout.text = "${durationReadout.tag}\n${TimeFormatter.formatDuration((endMs - startMs).coerceAtLeast(0L), style)}"
        endReadout.text = "${endReadout.tag}\n${TimeFormatter.formatDuration(endMs, style)}"

        val rec = item ?: return
        if (rec.meta.bookmarks.isEmpty()) {
            keptMarksHint.visibility = View.GONE
        } else {
            val kept = rec.meta.bookmarks.count { it.positionMs in startMs..endMs }
            keptMarksHint.visibility = View.VISIBLE
            keptMarksHint.text = getString(
                R.string.trim_bookmarks_kept,
                NumeralFormatter.format(kept, style),
                NumeralFormatter.format(rec.meta.bookmarks.size, style),
            )
        }
    }

    private fun initPreviewPlayer(rec: RecordingItem) {
        releasePlayer()
        runCatching {
            val mp = MediaPlayer()
            mp.setDataSource(rec.file.absolutePath)
            mp.setOnPreparedListener {
                prepared = true
                val actual = it.duration.toLong()
                if (actual > 0L) {
                    durationMs = actual
                    endMs = actual
                    trimView.setData(rec.meta.peaks, durationMs, rec.meta.bookmarks)
                    updateReadouts()
                }
            }
            mp.setOnCompletionListener {
                handler.removeCallbacks(previewTick)
                previewIcon.setImageResource(R.drawable.ic_play)
            }
            mp.prepareAsync()
            player = mp
        }
    }

    private fun togglePreview() {
        val mp = player ?: return
        if (!prepared) return
        if (mp.isPlaying) {
            mp.pause()
            handler.removeCallbacks(previewTick)
            previewIcon.setImageResource(R.drawable.ic_play)
        } else {
            val cur = mp.currentPosition.toLong()
            if (cur < startMs || cur >= endMs - 100L) {
                mp.seekTo(startMs.toInt())
            }
            mp.start()
            previewIcon.setImageResource(R.drawable.ic_pause)
            handler.post(previewTick)
        }
    }

    private fun executeTrim(replaceOriginal: Boolean) {
        if (busy) return
        val rec = item ?: return
        if (!TrimRangeValidator.isMeaningfulCut(startMs, endMs, durationMs)) {
            SahlUi.toast(trimView, getString(R.string.trim_no_change))
            return
        }
        val valid = TrimRangeValidator.validate(startMs, endMs, durationMs) ?: run {
            SahlUi.toast(trimView, getString(R.string.trim_too_short))
            return
        }

        busy = true
        copyBtn.isEnabled = false
        replaceBtn.isEnabled = false
        copyBtn.alpha = 0.5f
        replaceBtn.alpha = 0.5f
        releasePlayer()

        val sMs = valid.startMs
        val eMs = valid.endMs
        SahlUi.toast(trimView, getString(R.string.trim_in_progress))

        thread(name = "SahlAudioTrimmer") {
            val newId = UUID.randomUUID().toString()
            val outFileName = if (replaceOriginal) {
                "${rec.meta.fileName}.trim.tmp.m4a"
            } else {
                FilenameHelper.generateAudioFileName(System.currentTimeMillis(), newId)
            }
            val outFile = RecordingStore.audioFile(this, outFileName)
            val result = AudioTrimmer.trimM4a(rec.file, outFile, sMs, eMs)

            runOnUiThread {
                busy = false
                if (result.isFailure) {
                    runCatching { if (outFile.exists()) outFile.delete() }
                    copyBtn.isEnabled = true
                    replaceBtn.isEnabled = true
                    copyBtn.alpha = 1f
                    replaceBtn.alpha = 1f
                    SahlUi.toast(trimView, getString(R.string.trim_failed))
                    initPreviewPlayer(rec)
                    return@runOnUiThread
                }

                val actualDur = RecordingStore.readDurationMs(outFile).takeIf { it > 0L } ?: result.getOrDefault(valid.durationMs)
                val shiftedMarks = TrimRangeValidator.shiftBookmarksAfterTrim(rec.meta.bookmarks, sMs, eMs)
                val slicedPeaks = TrimRangeValidator.slicePeaksForTrim(rec.meta.peaks, sMs, eMs, durationMs, 72)

                if (replaceOriginal) {
                    val replaced = runCatching {
                        val backup = File(rec.file.parentFile, "${rec.file.name}.bak")
                        if (backup.exists()) backup.delete()
                        val movedOld = rec.file.renameTo(backup)
                        if (outFile.renameTo(rec.file)) {
                            backup.delete()
                            true
                        } else {
                            if (movedOld) backup.renameTo(rec.file)
                            outFile.delete()
                            false
                        }
                    }.getOrDefault(false)
                    if (replaced) {
                        val updatedMeta = rec.meta.copy(
                            durationMs = actualDur,
                            bookmarks = shiftedMarks,
                            peaks = slicedPeaks,
                        )
                        RecordingStore.saveMeta(this, updatedMeta)
                        setResult(RESULT_OK)
                        SahlUi.toast(trimView, getString(R.string.trim_done))
                        finish()
                    } else {
                        copyBtn.isEnabled = true
                        replaceBtn.isEnabled = true
                        copyBtn.alpha = 1f
                        replaceBtn.alpha = 1f
                        SahlUi.toast(trimView, getString(R.string.trim_failed))
                    }
                } else {
                    val copyTitle = getString(R.string.trim_copy_title, rec.meta.title)
                    val newMeta = rec.meta.copy(
                        id = newId,
                        title = FilenameHelper.sanitizeTitle(copyTitle, rec.meta.title),
                        fileName = outFileName,
                        createdAtMs = System.currentTimeMillis(),
                        durationMs = actualDur,
                        bookmarks = shiftedMarks,
                        peaks = slicedPeaks,
                    )
                    RecordingStore.saveMeta(this, newMeta)
                    setResult(RESULT_OK)
                    SahlUi.toast(trimView, getString(R.string.trim_copy_saved))
                    finish()
                }
            }
        }
    }

    private fun releasePlayer() {
        handler.removeCallbacks(previewTick)
        prepared = false
        val mp = player
        player = null
        if (mp != null) {
            runCatching { if (mp.isPlaying) mp.stop() }
            runCatching { mp.release() }
        }
    }

    override fun onPause() {
        super.onPause()
        player?.let {
            if (prepared && it.isPlaying) {
                it.pause()
                handler.removeCallbacks(previewTick)
                previewIcon.setImageResource(R.drawable.ic_play)
            }
        }
    }

    override fun onDestroy() {
        releasePlayer()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_FILE_NAME = "extra_file_name"
    }
}
