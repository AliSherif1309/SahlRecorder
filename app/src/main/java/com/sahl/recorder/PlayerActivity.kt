package com.sahl.recorder

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date

class PlayerActivity : Activity() {
    private lateinit var p: SahlUi.Palette
    private var fileName: String = ""
    private var item: RecordingItem? = null
    private var player: MediaPlayer? = null
    private var prepared = false
    private var speed = 1.0f
    private val handler = Handler(Looper.getMainLooper())

    private lateinit var titleView: TextView
    private lateinit var metaView: TextView
    private lateinit var scrubber: WaveformScrubberView
    private lateinit var currentTimeView: TextView
    private lateinit var totalTimeView: TextView
    private lateinit var playBtnIcon: ImageView
    private lateinit var speedPill: TextView
    private lateinit var bookmarksList: LinearLayout

    private val progressTick = object : Runnable {
        override fun run() {
            val mp = player
            if (mp != null && prepared) {
                val pos = mp.currentPosition.toLong()
                val dur = mp.duration.toLong()
                val style = SahlUi.numeralStylePref(this@PlayerActivity)
                currentTimeView.text = TimeFormatter.formatDuration(pos, style)
                scrubber.setProgress(pos, dur)
                if (mp.isPlaying) {
                    handler.postDelayed(this, 60L)
                }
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
        SahlUi.edgeToEdge(this)
        buildUi()
        SahlUi.applySystemBarAppearance(this, p)
        SahlUi.applyFont(window)
        initPlayer(item!!)
    }

    private fun buildUi() {
        p = SahlUi.palette(this)
        val rec = item!!
        val style = SahlUi.numeralStylePref(this)
        val arabic = SahlUi.isArabic(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(p.bg)
        }
        SahlUi.applyInsets(root)

        // Header
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(SahlUi.dp(this@PlayerActivity, 8), SahlUi.dp(this@PlayerActivity, 10), SahlUi.dp(this@PlayerActivity, 8), SahlUi.dp(this@PlayerActivity, 6))
        }
        header.addView(SahlUi.iconButton(this, R.drawable.ic_back, getString(R.string.back), p) { finish() })
        header.addView(SahlUi.label(this, getString(R.string.player_title), p, 18f, bold = true), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply {
            marginStart = SahlUi.dp(this@PlayerActivity, 6)
        })
        header.addView(SahlUi.iconButton(this, R.drawable.ic_share, getString(R.string.share), p, tint = p.green) { shareCurrent() })
        header.addView(SahlUi.iconButton(this, R.drawable.ic_more, getString(R.string.more), p) { showMoreSheet() })
        root.addView(header)

        val scroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false }
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(SahlUi.dp(this@PlayerActivity, 20), SahlUi.dp(this@PlayerActivity, 10), SahlUi.dp(this@PlayerActivity, 20), SahlUi.dp(this@PlayerActivity, 24))
        }

        // Title & metadata
        titleView = SahlUi.label(this, rec.meta.title, p, 22f, bold = true).apply {
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }
        body.addView(titleView)

        val dateFmt = SimpleDateFormat("dd MMM yyyy · HH:mm", resources.configuration.locales[0])
        val metaLine = "${NumeralFormatter.format(dateFmt.format(Date(rec.meta.createdAtMs)), style)} · " +
            "${FileSizeFormatter.format(rec.sizeBytes, arabic, style)} · " +
            getString(R.string.bitrate_kbps, NumeralFormatter.format(BitrateHelper.toKbps(rec.meta.bitrateBps), style))
        metaView = SahlUi.label(this, metaLine, p, 12.5f, color = p.muted)
        body.addView(metaView, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
            topMargin = SahlUi.dp(this@PlayerActivity, 4)
            bottomMargin = SahlUi.dp(this@PlayerActivity, 22)
        })

        // Waveform Scrubber Card
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(SahlUi.dp(this@PlayerActivity, 14), SahlUi.dp(this@PlayerActivity, 18), SahlUi.dp(this@PlayerActivity, 14), SahlUi.dp(this@PlayerActivity, 14))
            background = SahlUi.shape(p.surface, SahlUi.dp(this@PlayerActivity, 22), SahlUi.dp(this@PlayerActivity, 1), p.ring)
        }
        scrubber = WaveformScrubberView(this).apply {
            applyPalette(p)
            setData(rec.meta.peaks, rec.meta.durationMs, rec.meta.bookmarks)
            onSeek = { posMs, fromUser ->
                if (fromUser) seekTo(posMs)
            }
        }
        card.addView(scrubber, LinearLayout.LayoutParams(MATCH_PARENT, SahlUi.dp(this, 128)))

        val timeRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        currentTimeView = SahlUi.label(this, TimeFormatter.formatDuration(0L, style), p, 13f, bold = true, color = p.green)
        totalTimeView = SahlUi.label(this, TimeFormatter.formatDuration(rec.meta.durationMs, style), p, 13f, color = p.muted).apply {
            gravity = Gravity.END
            textAlignment = View.TEXT_ALIGNMENT_VIEW_END
        }
        timeRow.addView(currentTimeView, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        timeRow.addView(totalTimeView, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        card.addView(timeRow, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = SahlUi.dp(this@PlayerActivity, 8) })
        body.addView(card)

        // Speed pill centered
        val speedRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        speedPill = TextView(this).apply {
            text = "${getString(R.string.playback_speed)}: ${PlaybackSpeedHelper.format(speed, style)}"
            textSize = 13f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(p.green)
            setPadding(SahlUi.dp(this@PlayerActivity, 16), SahlUi.dp(this@PlayerActivity, 8), SahlUi.dp(this@PlayerActivity, 16), SahlUi.dp(this@PlayerActivity, 8))
            val r = SahlUi.dp(this@PlayerActivity, 16)
            background = SahlUi.ripple(SahlUi.shape(p.greenSoft, r, SahlUi.dp(this@PlayerActivity, 1), p.greenBorder), p.green, r)
            setOnClickListener { cycleSpeed() }
        }
        speedRow.addView(speedPill)
        body.addView(speedRow, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
            topMargin = SahlUi.dp(this@PlayerActivity, 20)
            bottomMargin = SahlUi.dp(this@PlayerActivity, 18)
        })

        // Transport controls: -10s  [Play/Pause]  +10s
        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        controls.addView(
            SahlUi.iconButton(this, R.drawable.ic_replay_10, getString(R.string.skip_back_10), p, tint = p.ink, bgColor = p.surface, sizeDp = 56) {
                skipBy(-10_000L)
            }
        )
        val playBtn = FrameLayout(this).apply {
            val sz = SahlUi.dp(this@PlayerActivity, 74)
            background = SahlUi.ripple(SahlUi.oval(p.primaryFill), p.onPrimary, sz / 2)
            isClickable = true
            isFocusable = true
            contentDescription = getString(R.string.play)
            setOnClickListener { togglePlayPause() }
            playBtnIcon = ImageView(this@PlayerActivity).apply {
                setImageResource(R.drawable.ic_play)
                imageTintList = ColorStateList.valueOf(p.onPrimary)
            }
            addView(playBtnIcon, FrameLayout.LayoutParams(SahlUi.dp(this@PlayerActivity, 34), SahlUi.dp(this@PlayerActivity, 34), Gravity.CENTER))
        }
        controls.addView(playBtn, LinearLayout.LayoutParams(SahlUi.dp(this, 74), SahlUi.dp(this, 74)).apply {
            marginStart = SahlUi.dp(this@PlayerActivity, 26)
            marginEnd = SahlUi.dp(this@PlayerActivity, 26)
        })
        controls.addView(
            SahlUi.iconButton(this, R.drawable.ic_forward_10, getString(R.string.skip_forward_10), p, tint = p.ink, bgColor = p.surface, sizeDp = 56) {
                skipBy(10_000L)
            }
        )
        body.addView(controls, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
            bottomMargin = SahlUi.dp(this@PlayerActivity, 26)
        })

        // Bookmarks header + add button
        val bmHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        bmHeader.addView(SahlUi.icon(this, R.drawable.ic_bookmark, p.gold, 18))
        bmHeader.addView(SahlUi.label(this, getString(R.string.bookmarks_section), p, 16f, bold = true), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply {
            marginStart = SahlUi.dp(this@PlayerActivity, 8)
        })
        bmHeader.addView(SahlUi.iconButton(this, R.drawable.ic_add, getString(R.string.add_bookmark_title), p, tint = p.green, bgColor = p.greenSoft, sizeDp = 38) {
            promptAddBookmarkAtCurrentPosition()
        })
        body.addView(bmHeader, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
            bottomMargin = SahlUi.dp(this@PlayerActivity, 10)
        })

        bookmarksList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        body.addView(bookmarksList, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

        scroll.addView(body)
        root.addView(scroll, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        setContentView(root)
        renderBookmarks()
    }

    private fun initPlayer(rec: RecordingItem) {
        releasePlayer()
        runCatching {
            val mp = MediaPlayer()
            mp.setDataSource(rec.file.absolutePath)
            mp.setOnPreparedListener {
                prepared = true
                val dur = it.duration.toLong()
                totalTimeView.text = TimeFormatter.formatDuration(dur, SahlUi.numeralStylePref(this))
                scrubber.setData(rec.meta.peaks, dur, rec.meta.bookmarks)
                applySpeed(speed)
            }
            mp.setOnCompletionListener {
                handler.removeCallbacks(progressTick)
                playBtnIcon.setImageResource(R.drawable.ic_play)
                val dur = it.duration.toLong()
                currentTimeView.text = TimeFormatter.formatDuration(dur, SahlUi.numeralStylePref(this))
                scrubber.setProgress(dur, dur)
            }
            mp.prepareAsync()
            player = mp
        }.onFailure {
            SahlUi.toast(titleView, getString(R.string.player_load_error))
        }
    }

    private fun togglePlayPause() {
        val mp = player ?: return
        if (!prepared) return
        if (mp.isPlaying) {
            mp.pause()
            playBtnIcon.setImageResource(R.drawable.ic_play)
            handler.removeCallbacks(progressTick)
        } else {
            if (mp.currentPosition >= mp.duration - 100) mp.seekTo(0)
            mp.start()
            applySpeed(speed)
            playBtnIcon.setImageResource(R.drawable.ic_pause)
            handler.post(progressTick)
        }
    }

    private fun seekTo(posMs: Long) {
        val mp = player ?: return
        if (!prepared) return
        val clamped = posMs.coerceIn(0L, mp.duration.toLong())
        mp.seekTo(clamped.toInt())
        currentTimeView.text = TimeFormatter.formatDuration(clamped, SahlUi.numeralStylePref(this))
        scrubber.setProgress(clamped, mp.duration.toLong())
    }

    private fun skipBy(deltaMs: Long) {
        val mp = player ?: return
        if (!prepared) return
        seekTo(mp.currentPosition.toLong() + deltaMs)
    }

    private fun cycleSpeed() {
        speed = PlaybackSpeedHelper.nextSpeed(speed)
        applySpeed(speed)
        speedPill.text = "${getString(R.string.playback_speed)}: ${PlaybackSpeedHelper.format(speed, SahlUi.numeralStylePref(this))}"
    }

    private fun applySpeed(newSpeed: Float) {
        val mp = player ?: return
        if (!prepared) return
        runCatching {
            val wasPlaying = mp.isPlaying
            val params = PlaybackParams().setSpeed(newSpeed)
            mp.playbackParams = params
            if (!wasPlaying && mp.isPlaying) {
                mp.pause()
            }
        }
    }

    private fun promptAddBookmarkAtCurrentPosition() {
        val rec = item ?: return
        val pos = if (prepared) player?.currentPosition?.toLong() ?: 0L else 0L
        val style = SahlUi.numeralStylePref(this)
        val defaultLabel = getString(R.string.bookmark_default_label, NumeralFormatter.format(rec.meta.bookmarks.size + 1, style))
        SahlUi.showInputSheet(
            activity = this,
            title = getString(R.string.add_bookmark_title),
            hint = getString(R.string.bookmark_label_hint),
            initialText = defaultLabel,
            confirmLabel = getString(R.string.save),
        ) { label ->
            val updatedMarks = BookmarkHelper.add(rec.meta.bookmarks, pos, label.ifBlank { defaultLabel }, rec.meta.durationMs)
            val saved = RecordingStore.updateBookmarks(this, rec.meta.fileName, updatedMarks)
            if (saved != null) {
                item = saved
                scrubber.setData(saved.meta.peaks, if (prepared) player?.duration?.toLong() ?: saved.meta.durationMs else saved.meta.durationMs, saved.meta.bookmarks)
                renderBookmarks()
            }
        }
    }

    private fun renderBookmarks() {
        bookmarksList.removeAllViews()
        val rec = item ?: return
        val style = SahlUi.numeralStylePref(this)
        if (rec.meta.bookmarks.isEmpty()) {
            bookmarksList.addView(
                SahlUi.label(this, getString(R.string.no_bookmarks), p, 13.5f, color = p.muted).apply {
                    setPadding(SahlUi.dp(this@PlayerActivity, 14), SahlUi.dp(this@PlayerActivity, 16), SahlUi.dp(this@PlayerActivity, 14), SahlUi.dp(this@PlayerActivity, 16))
                    background = SahlUi.shape(p.surface, SahlUi.dp(this@PlayerActivity, 16), SahlUi.dp(this@PlayerActivity, 1), p.ring)
                }
            )
            return
        }

        for (bm in rec.meta.bookmarks) {
            val r = SahlUi.dp(this, 14)
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(SahlUi.dp(this@PlayerActivity, 12), SahlUi.dp(this@PlayerActivity, 10), SahlUi.dp(this@PlayerActivity, 8), SahlUi.dp(this@PlayerActivity, 10))
                background = SahlUi.ripple(SahlUi.shape(p.surface, r, SahlUi.dp(this@PlayerActivity, 1), p.ring), p.green, r)
                isClickable = true
                isFocusable = true
                setOnClickListener { seekTo(bm.positionMs) }
            }
            row.addView(SahlUi.badge(this, TimeFormatter.formatBookmark(bm.positionMs, style), p, accent = true))
            row.addView(SahlUi.label(this, bm.label, p, 14.5f, bold = true).apply {
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginStart = SahlUi.dp(this@PlayerActivity, 10) })
            row.addView(
                SahlUi.iconButton(this, R.drawable.ic_more, getString(R.string.more), p, tint = p.muted, sizeDp = 36) {
                    SahlUi.showOptionsSheet(
                        activity = this,
                        title = "${TimeFormatter.formatBookmark(bm.positionMs, style)} · ${bm.label}",
                        options = listOf(
                            SahlUi.SheetOption(getString(R.string.edit_bookmark_title), iconRes = R.drawable.ic_edit) {
                                SahlUi.showInputSheet(
                                    activity = this,
                                    title = getString(R.string.edit_bookmark_title),
                                    hint = getString(R.string.bookmark_label_hint),
                                    initialText = bm.label,
                                    confirmLabel = getString(R.string.save),
                                ) { newLabel ->
                                    val updated = BookmarkHelper.updateLabel(rec.meta.bookmarks, bm.id, newLabel.ifBlank { bm.label })
                                    RecordingStore.updateBookmarks(this, rec.meta.fileName, updated)?.let {
                                        item = it
                                        scrubber.setData(it.meta.peaks, it.meta.durationMs, it.meta.bookmarks)
                                        renderBookmarks()
                                    }
                                }
                            },
                            SahlUi.SheetOption(getString(R.string.delete_bookmark), iconRes = R.drawable.ic_delete, tint = p.red) {
                                val updated = BookmarkHelper.remove(rec.meta.bookmarks, bm.id)
                                RecordingStore.updateBookmarks(this, rec.meta.fileName, updated)?.let {
                                    item = it
                                    scrubber.setData(it.meta.peaks, it.meta.durationMs, it.meta.bookmarks)
                                    renderBookmarks()
                                }
                            },
                        ),
                    )
                }
            )
            bookmarksList.addView(row, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
                bottomMargin = SahlUi.dp(this@PlayerActivity, 8)
            })
        }
    }

    private fun showMoreSheet() {
        val rec = item ?: return
        SahlUi.showOptionsSheet(
            activity = this,
            title = rec.meta.title,
            options = listOf(
                SahlUi.SheetOption(getString(R.string.rename), iconRes = R.drawable.ic_edit) {
                    SahlUi.showInputSheet(
                        activity = this,
                        title = getString(R.string.rename_title),
                        hint = getString(R.string.rename_hint),
                        initialText = rec.meta.title,
                        confirmLabel = getString(R.string.save),
                    ) { newTitle ->
                        RecordingStore.rename(this, rec.meta.fileName, newTitle)?.let {
                            item = it
                            titleView.text = it.meta.title
                        }
                    }
                },
                SahlUi.SheetOption(getString(R.string.delete), iconRes = R.drawable.ic_delete, tint = p.red) {
                    SahlUi.showSheet(
                        activity = this,
                        title = getString(R.string.delete_title),
                        body = getString(R.string.delete_body, rec.meta.title),
                        actions = listOf(
                            SahlUi.SheetAction(getString(R.string.cancel)),
                            SahlUi.SheetAction(getString(R.string.delete), primary = true, danger = true) {
                                releasePlayer()
                                RecordingStore.delete(this, rec.meta.fileName)
                                finish()
                            },
                        ),
                    )
                },
            ),
        )
    }

    private fun shareCurrent() {
        val rec = item ?: return
        val uri = RecordingFileProvider.uriFor(packageName, rec.meta.fileName)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "audio/mp4"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TITLE, rec.meta.title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(intent, getString(R.string.share_chooser)))
    }

    private fun releasePlayer() {
        handler.removeCallbacks(progressTick)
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
                playBtnIcon.setImageResource(R.drawable.ic_play)
                handler.removeCallbacks(progressTick)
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
