package com.sahl.recorder

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.widget.RemoteViews
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.sqrt

/**
 * Foreground microphone service managing AAC/M4A recording with pause/resume,
 * live waveform amplitude sampling, 1-tap bookmarks, WakeLock safety, and
 * a Sahl emerald/gold notification card with Pause/Resume and Stop controls.
 */
class RecordingService : Service() {
    enum class State { IDLE, RECORDING, PAUSED }

    data class Snapshot(
        val state: State,
        val elapsedMs: Long,
        val amplitude: Float,
        val quality: RecordingQuality,
        val bookmarks: List<RecordingBookmark>,
        val lastSavedFileName: String? = null,
        val errorMessage: String? = null,
    )

    interface Listener {
        fun onSnapshot(snapshot: Snapshot)
        fun onRecordingSaved(fileName: String)
        fun onRecordingError(message: String)
    }

    private val handler = Handler(Looper.getMainLooper())
    private var recorder: MediaRecorder? = null
    private var enhancedRecorder: EnhancedAacRecorder? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var state: State = State.IDLE
    private var currentQuality: RecordingQuality = RecordingQuality.HIGH
    private var currentId: String = ""
    private var currentFile: File? = null
    private var createdAtMs: Long = 0L
    private var segmentStartElapsed: Long = 0L
    private var accumulatedMs: Long = 0L
    private val bookmarks = mutableListOf<RecordingBookmark>()
    private val amplitudeSamples = mutableListOf<Float>()
    private var lastNotifSec: Long = -1L

    private val tickRunnable = object : Runnable {
        override fun run() {
            if (state == State.IDLE) return
            val elapsed = currentElapsedMs()
            val normAmp = if (state == State.RECORDING) {
                val normalized = enhancedRecorder?.currentAmplitude ?: run {
                    val raw = runCatching { recorder?.maxAmplitude ?: 0 }.getOrDefault(0)
                    sqrt((raw.coerceIn(0, 32767) / 32767.0)).toFloat().coerceIn(0.05f, 1f)
                }
                amplitudeSamples.add(normalized)
                if (amplitudeSamples.size > MAX_STORED_SAMPLES) {
                    amplitudeSamples.removeAt(0)
                }
                normalized
            } else {
                0f
            }

            dispatchSnapshot(normAmp)

            val sec = elapsed / 1000L
            if (sec != lastNotifSec) {
                lastNotifSec = sec
                updateNotification()
            }
            handler.postDelayed(this, SAMPLE_INTERVAL_MS)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                if (state == State.IDLE) {
                    val quality = RecordingQuality.fromName(intent.getStringExtra(EXTRA_QUALITY))
                    startRecording(quality)
                }
            }
            ACTION_PAUSE_RESUME -> {
                when (state) {
                    State.RECORDING -> pauseRecording()
                    State.PAUSED -> resumeRecording()
                    State.IDLE -> Unit
                }
            }
            ACTION_STOP -> stopRecording(save = true)
            ACTION_MARK -> {
                val label = intent.getStringExtra(EXTRA_LABEL)
                addBookmark(label)
            }
        }
        return START_NOT_STICKY
    }

    private fun currentElapsedMs(): Long = when (state) {
        State.RECORDING -> accumulatedMs + (SystemClock.elapsedRealtime() - segmentStartElapsed).coerceAtLeast(0L)
        State.PAUSED -> accumulatedMs
        State.IDLE -> 0L
    }

    private fun startRecording(quality: RecordingQuality) {
        val localized = SahlUi.localize(this)
        currentQuality = quality
        currentId = UUID.randomUUID().toString()
        createdAtMs = System.currentTimeMillis()
        val fileName = FilenameHelper.generateAudioFileName(createdAtMs, currentId)
        val outFile = RecordingStore.audioFile(this, fileName)
        currentFile = outFile
        bookmarks.clear()
        amplitudeSamples.clear()
        accumulatedMs = 0L
        lastNotifSec = -1L

        try {
            val useEnhanced = SahlUi.enhancePref(this) && AudioEnhancement.isAnyAvailable()
            var startedEnhanced = false
            if (useEnhanced) {
                startedEnhanced = runCatching {
                    val er = EnhancedAacRecorder(outFile, quality)
                    er.start()
                    enhancedRecorder = er
                    true
                }.getOrDefault(false)
                if (!startedEnhanced) {
                    enhancedRecorder = null
                    runCatching { if (outFile.exists()) outFile.delete() }
                }
            }
            if (!startedEnhanced) {
                val mr = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(this) else @Suppress("DEPRECATION") MediaRecorder()
                mr.setAudioSource(
                    if (SahlUi.enhancePref(this)) MediaRecorder.AudioSource.VOICE_COMMUNICATION
                    else MediaRecorder.AudioSource.MIC
                )
                mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                mr.setAudioChannels(1)
                mr.setAudioSamplingRate(quality.sampleRateHz)
                mr.setAudioEncodingBitRate(quality.bitrateBps)
                mr.setOutputFile(outFile.absolutePath)
                mr.prepare()
                mr.start()
                recorder = mr
            }
            state = State.RECORDING
            segmentStartElapsed = SystemClock.elapsedRealtime()
            acquireWakeLock()

            val notif = buildNotification()
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
            } else {
                startForeground(NOTIF_ID, notif)
            }

            currentSnapshot = snapshot(0f)
            dispatchSnapshot(0f)
            handler.removeCallbacks(tickRunnable)
            handler.post(tickRunnable)
        } catch (e: Exception) {
            releaseRecorder()
            releaseWakeLock()
            outFile.delete()
            currentFile = null
            state = State.IDLE
            val msg = localized.getString(R.string.recording_error)
            dispatchError(msg)
            stopSelf()
        }
    }

    private fun pauseRecording() {
        val er = enhancedRecorder
        if (er != null) {
            er.pause()
            accumulatedMs += (SystemClock.elapsedRealtime() - segmentStartElapsed).coerceAtLeast(0L)
            state = State.PAUSED
            updateNotification()
            dispatchSnapshot(0f)
            return
        }
        val mr = recorder ?: return
        runCatching {
            mr.pause()
            accumulatedMs += (SystemClock.elapsedRealtime() - segmentStartElapsed).coerceAtLeast(0L)
            state = State.PAUSED
            updateNotification()
            dispatchSnapshot(0f)
        }
    }

    private fun resumeRecording() {
        val er = enhancedRecorder
        if (er != null) {
            er.resume()
            segmentStartElapsed = SystemClock.elapsedRealtime()
            state = State.RECORDING
            updateNotification()
            dispatchSnapshot(0f)
            return
        }
        val mr = recorder ?: return
        runCatching {
            mr.resume()
            segmentStartElapsed = SystemClock.elapsedRealtime()
            state = State.RECORDING
            updateNotification()
            dispatchSnapshot(0f)
        }
    }

    private fun addBookmark(customLabel: String?) {
        if (state == State.IDLE) return
        val localized = SahlUi.localize(this)
        val style = SahlUi.numeralStylePref(this)
        val pos = currentElapsedMs()
        val label = customLabel?.trim()?.takeIf { it.isNotEmpty() }
            ?: localized.getString(R.string.bookmark_default_label, NumeralFormatter.format(bookmarks.size + 1, style))
        val updated = BookmarkHelper.add(bookmarks, pos, label)
        bookmarks.clear()
        bookmarks.addAll(updated)
        dispatchSnapshot(0f)
    }

    private fun stopRecording(save: Boolean) {
        handler.removeCallbacks(tickRunnable)
        val elapsed = currentElapsedMs()
        val file = currentFile
        val quality = currentQuality
        val id = currentId
        val created = createdAtMs
        val marks = BookmarkHelper.sort(bookmarks.toList())
        val peaks = MetadataCodec.downsamplePeaks(amplitudeSamples.toList(), 72)

        val stoppedCleanly = if (enhancedRecorder != null) {
            runCatching {
                enhancedRecorder?.stopAndRelease()
                enhancedRecorder = null
                true
            }.getOrDefault(false)
        } else {
            runCatching {
                recorder?.stop()
                true
            }.getOrDefault(false)
        }

        releaseRecorder()
        releaseWakeLock()
        state = State.IDLE
        currentFile = null

        var savedName: String? = null
        if (save && stoppedCleanly && file != null && file.isFile && file.length() > 0L && elapsed >= 500L) {
            val localized = SahlUi.localize(this)
            val style = SahlUi.numeralStylePref(this)
            val dateFmt = SimpleDateFormat("dd MMM · HH:mm", localized.resources.configuration.locales[0])
            val formattedDate = NumeralFormatter.format(dateFmt.format(Date(created)), style)
            val defaultTitle = localized.getString(R.string.default_recording_title, formattedDate)
            val measuredDuration = RecordingStore.readDurationMs(file).takeIf { it > 0L } ?: elapsed
            val meta = RecordingMeta(
                id = id,
                title = defaultTitle,
                fileName = file.name,
                createdAtMs = created,
                durationMs = measuredDuration,
                bitrateBps = quality.bitrateBps,
                sampleRateHz = quality.sampleRateHz,
                bookmarks = marks,
                peaks = peaks,
            )
            RecordingStore.saveMeta(this, meta)
            savedName = file.name
        } else {
            file?.delete()
            if (save && elapsed < 500L) {
                dispatchError(SahlUi.localize(this).getString(R.string.recording_too_short))
            }
        }

        currentSnapshot = Snapshot(State.IDLE, 0L, 0f, quality, emptyList(), lastSavedFileName = savedName)
        listeners.forEach { l ->
            l.onSnapshot(currentSnapshot)
            if (savedName != null) l.onRecordingSaved(savedName)
        }

        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun releaseRecorder() {
        val er = enhancedRecorder
        enhancedRecorder = null
        if (er != null) {
            runCatching { er.stopAndRelease() }
        }
        val mr = recorder
        recorder = null
        if (mr != null) {
            runCatching { mr.reset() }
            runCatching { mr.release() }
        }
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "SahlRecorder::RecordingLock").apply {
            setReferenceCounted(false)
            acquire(MAX_WAKELOCK_MS)
        }
    }

    private fun releaseWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
        wakeLock = null
    }

    private fun ensureChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val localized = SahlUi.localize(this)
        val ch = NotificationChannel(
            CHANNEL_ID,
            localized.getString(R.string.notif_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = localized.getString(R.string.notif_channel_desc)
            setShowBadge(false)
            setSound(null, null)
            enableVibration(false)
        }
        nm.createNotificationChannel(ch)
    }

    private fun buildNotification(): Notification {
        val localized = SahlUi.localize(this)
        val style = SahlUi.numeralStylePref(this)
        val isPaused = state == State.PAUSED
        val elapsedStr = TimeFormatter.formatDuration(currentElapsedMs(), style)
        val qualityStr = localized.getString(R.string.bitrate_kbps, NumeralFormatter.format(currentQuality.kbps, style))

        val openAppIntent = PendingIntent.getActivity(
            this,
            10,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val pauseResumeIntent = PendingIntent.getService(
            this,
            11,
            Intent(this, RecordingService::class.java).setAction(ACTION_PAUSE_RESUME),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stopIntent = PendingIntent.getService(
            this,
            12,
            Intent(this, RecordingService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val remote = RemoteViews(packageName, R.layout.notif_recording).apply {
            setImageViewResource(R.id.notif_status_dot, if (isPaused) R.drawable.dot_paused else R.drawable.dot_recording)
            setTextViewText(
                R.id.notif_title,
                localized.getString(if (isPaused) R.string.notif_paused_title else R.string.notif_recording_title),
            )
            setTextViewText(R.id.notif_subtitle, "$elapsedStr  ·  $qualityStr")
            setTextViewText(
                R.id.notif_btn_pause_resume,
                localized.getString(if (isPaused) R.string.action_resume else R.string.action_pause),
            )
            setTextViewText(R.id.notif_btn_stop, localized.getString(R.string.action_stop))
            setOnClickPendingIntent(R.id.notif_btn_pause_resume, pauseResumeIntent)
            setOnClickPendingIntent(R.id.notif_btn_stop, stopIntent)
        }

        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_sahl_notif)
            .setColor(SahlUi.GOLD)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAppIntent)
            .setCustomContentView(remote)
            .setCustomBigContentView(remote)
            .setStyle(Notification.DecoratedCustomViewStyle())
            .build()
    }

    private fun updateNotification() {
        if (state == State.IDLE) return
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIF_ID, buildNotification())
    }

    private fun snapshot(amp: Float) = Snapshot(
        state = state,
        elapsedMs = currentElapsedMs(),
        amplitude = amp,
        quality = currentQuality,
        bookmarks = bookmarks.toList(),
    )

    private fun dispatchSnapshot(amp: Float) {
        val prevState = currentSnapshot.state
        val snap = snapshot(amp)
        currentSnapshot = snap
        listeners.forEach { it.onSnapshot(snap) }
        if (snap.state != prevState) {
            SahlRecorderTileService.refresh(this)
            RecorderWidgetProvider.refreshAll(this)
        }
    }

    private fun dispatchError(message: String) {
        listeners.forEach { it.onRecordingError(message) }
    }

    override fun onDestroy() {
        handler.removeCallbacks(tickRunnable)
        if (state != State.IDLE) {
            stopRecording(save = true)
        } else {
            releaseRecorder()
            releaseWakeLock()
        }
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.sahl.recorder.action.START"
        const val ACTION_PAUSE_RESUME = "com.sahl.recorder.action.PAUSE_RESUME"
        const val ACTION_STOP = "com.sahl.recorder.action.STOP"
        const val ACTION_MARK = "com.sahl.recorder.action.MARK"
        const val EXTRA_QUALITY = "extra_quality"
        const val EXTRA_LABEL = "extra_label"

        private const val CHANNEL_ID = "sahl_recording_channel"
        private const val NOTIF_ID = 4101
        private const val SAMPLE_INTERVAL_MS = 65L
        private const val MAX_STORED_SAMPLES = 18_000
        private const val MAX_WAKELOCK_MS = 6L * 60 * 60 * 1000L // 6h safety ceiling

        private val listeners = LinkedHashSet<Listener>()
        @Volatile var currentSnapshot: Snapshot = Snapshot(State.IDLE, 0L, 0f, RecordingQuality.HIGH, emptyList())
            private set

        fun addListener(l: Listener) {
            listeners.add(l)
            l.onSnapshot(currentSnapshot)
        }

        fun removeListener(l: Listener) {
            listeners.remove(l)
        }

        fun start(context: Context, quality: RecordingQuality) {
            val intent = Intent(context, RecordingService::class.java)
                .setAction(ACTION_START)
                .putExtra(EXTRA_QUALITY, quality.name)
            context.startForegroundService(intent)
        }

        fun pauseOrResume(context: Context) {
            val intent = Intent(context, RecordingService::class.java).setAction(ACTION_PAUSE_RESUME)
            context.startService(intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, RecordingService::class.java).setAction(ACTION_STOP)
            context.startService(intent)
        }

        fun mark(context: Context, label: String? = null) {
            val intent = Intent(context, RecordingService::class.java)
                .setAction(ACTION_MARK)
                .putExtra(EXTRA_LABEL, label)
            context.startService(intent)
        }
    }
}
