package com.sahl.recorder

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/** Configurable AAC encoding quality presets. */
enum class RecordingQuality(val bitrateBps: Int, val sampleRateHz: Int, val kbps: Int) {
    STANDARD(64_000, 44_100, 64),
    HIGH(128_000, 44_100, 128);

    companion object {
        fun fromName(name: String?): RecordingQuality =
            entries.firstOrNull { it.name == name } ?: HIGH
    }
}

/** Numeral display style preference (Western 123 vs Arabic-Indic ١٢٣). */
enum class NumeralStyle {
    WESTERN,
    ARABIC_INDIC;

    companion object {
        fun fromName(name: String?): NumeralStyle =
            entries.firstOrNull { it.name == name } ?: WESTERN
    }
}

/** Timestamp bookmark placed during recording or playback. */
data class RecordingBookmark(
    val id: String = UUID.randomUUID().toString(),
    val positionMs: Long,
    val label: String,
    val createdAtMs: Long = System.currentTimeMillis(),
)

/** Recording category for Library organization & filtering. */
enum class RecordingCategory {
    NONE,
    WORK,
    MEETINGS,
    PERSONAL;

    companion object {
        fun fromName(name: String?): RecordingCategory =
            entries.firstOrNull { it.name == name } ?: NONE
    }
}

/** Library filter chip selection. */
enum class RecordingFilter {
    ALL,
    STARRED,
    WORK,
    MEETINGS,
    PERSONAL;
}

/** Sidecar JSON metadata stored next to each .m4a recording. */
data class RecordingMeta(
    val id: String,
    val title: String,
    val fileName: String,
    val createdAtMs: Long,
    val durationMs: Long,
    val bitrateBps: Int = RecordingQuality.HIGH.bitrateBps,
    val sampleRateHz: Int = RecordingQuality.HIGH.sampleRateHz,
    val bookmarks: List<RecordingBookmark> = emptyList(),
    val peaks: List<Float> = emptyList(),
    val category: RecordingCategory = RecordingCategory.NONE,
    val starred: Boolean = false,
    val note: String = "",
)

/** Combined metadata + file info displayed in Library & Player. */
data class RecordingItem(
    val meta: RecordingMeta,
    val file: File,
    val sizeBytes: Long,
)

object NumeralFormatter {
    private val ARABIC_DIGITS = charArrayOf('٠', '١', '٢', '٣', '٤', '٥', '٦', '٧', '٨', '٩')

    fun format(input: String, style: NumeralStyle): String {
        if (style == NumeralStyle.WESTERN) return input
        val sb = StringBuilder(input.length)
        for (ch in input) {
            if (ch in '0'..'9') {
                sb.append(ARABIC_DIGITS[ch - '0'])
            } else {
                sb.append(ch)
            }
        }
        return sb.toString()
    }

    fun format(number: Long, style: NumeralStyle): String = format(number.toString(), style)
    fun format(number: Int, style: NumeralStyle): String = format(number.toString(), style)
}

object TimeFormatter {
    /** Formats duration as MM:SS or H:MM:SS for recordings >= 1 hour. */
    fun formatDuration(ms: Long, style: NumeralStyle = NumeralStyle.WESTERN): String {
        val totalSeconds = (ms.coerceAtLeast(0L) / 1000L)
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        val raw = if (hours > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
        return NumeralFormatter.format(raw, style)
    }

    /** Formats a bookmark timestamp compactly (M:SS or H:MM:SS). */
    fun formatBookmark(ms: Long, style: NumeralStyle = NumeralStyle.WESTERN): String {
        val totalSeconds = (ms.coerceAtLeast(0L) / 1000L)
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        val raw = if (hours > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%d:%02d", minutes, seconds)
        }
        return NumeralFormatter.format(raw, style)
    }
}

object FileSizeFormatter {
    fun format(bytes: Long, arabic: Boolean, style: NumeralStyle): String {
        val safe = bytes.coerceAtLeast(0L)
        val (value, unit) = when {
            safe < 1024L -> safe.toString() to (if (arabic) "بايت" else "B")
            safe < 1024L * 1024L -> {
                val kb = safe / 1024.0
                String.format(Locale.US, if (kb < 10.0) "%.1f" else "%.0f", kb) to (if (arabic) "ك.ب" else "KB")
            }
            safe < 1024L * 1024L * 1024L -> {
                val mb = safe / (1024.0 * 1024.0)
                String.format(Locale.US, "%.1f", mb) to (if (arabic) "م.ب" else "MB")
            }
            else -> {
                val gb = safe / (1024.0 * 1024.0 * 1024.0)
                String.format(Locale.US, "%.2f", gb) to (if (arabic) "ج.ب" else "GB")
            }
        }
        return "${NumeralFormatter.format(value, style)} $unit"
    }
}

object BitrateHelper {
    fun toKbps(bitrateBps: Int): Int = (bitrateBps.coerceAtLeast(0)) / 1000

    /** Estimates approximate bytes needed for a given duration at bitrate. */
    fun estimateBytes(durationMs: Long, bitrateBps: Int): Long {
        if (durationMs <= 0L || bitrateBps <= 0) return 0L
        return ((durationMs / 1000.0) * (bitrateBps / 8.0)).toLong()
    }
}

object FilenameHelper {
    private val INVALID_CHARS = Regex("""[\\/:*?"<>|\u0000-\u001F]""")
    private val MULTI_SPACE = Regex("""\s+""")

    fun generateAudioFileName(createdAtMs: Long, id: String): String {
        val fmt = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
        val suffix = id.replace("-", "").take(6).ifEmpty { "rec" }
        return "SR_${fmt.format(Date(createdAtMs))}_$suffix.m4a"
    }

    fun metaFileNameFor(audioFileName: String): String {
        val base = audioFileName.removeSuffix(".m4a")
        return "$base.json"
    }

    /** Sanitizes user-supplied display title for safe UI display and sharing filename. */
    fun sanitizeTitle(raw: String, fallback: String): String {
        val cleaned = raw
            .replace(INVALID_CHARS, " ")
            .replace(MULTI_SPACE, " ")
            .trim()
            .take(80)
        return cleaned.ifEmpty { fallback }
    }

    fun shareFileName(title: String): String {
        val safe = sanitizeTitle(title, "SahlRecording")
        return if (safe.endsWith(".m4a", ignoreCase = true)) safe else "$safe.m4a"
    }
}

object BookmarkHelper {
    fun sort(bookmarks: List<RecordingBookmark>): List<RecordingBookmark> =
        bookmarks.sortedWith(compareBy<RecordingBookmark> { it.positionMs }.thenBy { it.createdAtMs })

    fun add(
        existing: List<RecordingBookmark>,
        positionMs: Long,
        label: String,
        maxDurationMs: Long? = null,
    ): List<RecordingBookmark> {
        val clamped = if (maxDurationMs != null && maxDurationMs > 0L) {
            positionMs.coerceIn(0L, maxDurationMs)
        } else {
            positionMs.coerceAtLeast(0L)
        }
        val cleanLabel = label.trim().take(60)
        return sort(existing + RecordingBookmark(positionMs = clamped, label = cleanLabel))
    }

    fun updateLabel(existing: List<RecordingBookmark>, id: String, newLabel: String): List<RecordingBookmark> {
        val clean = newLabel.trim().take(60)
        return sort(existing.map { if (it.id == id) it.copy(label = clean) else it })
    }

    fun remove(existing: List<RecordingBookmark>, id: String): List<RecordingBookmark> =
        sort(existing.filterNot { it.id == id })
}

object PlaybackSpeedHelper {
    val SPEEDS = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)

    fun nextSpeed(current: Float): Float {
        val idx = SPEEDS.indexOfFirst { kotlin.math.abs(it - current) < 0.01f }
        return if (idx < 0 || idx == SPEEDS.lastIndex) SPEEDS.first() else SPEEDS[idx + 1]
    }

    fun format(speed: Float, style: NumeralStyle = NumeralStyle.WESTERN): String {
        val raw = when {
            kotlin.math.abs(speed - 0.75f) < 0.01f -> "0.75x"
            kotlin.math.abs(speed - 1.0f) < 0.01f -> "1.0x"
            kotlin.math.abs(speed - 1.25f) < 0.01f -> "1.25x"
            kotlin.math.abs(speed - 1.5f) < 0.01f -> "1.5x"
            kotlin.math.abs(speed - 2.0f) < 0.01f -> "2.0x"
            else -> String.format(Locale.US, "%.2fx", speed)
        }
        return NumeralFormatter.format(raw, style)
    }
}

object SearchFilter {
    fun filter(
        items: List<RecordingItem>,
        query: String,
        filter: RecordingFilter = RecordingFilter.ALL,
    ): List<RecordingItem> {
        val byCategory = when (filter) {
            RecordingFilter.ALL -> items
            RecordingFilter.STARRED -> items.filter { it.meta.starred }
            RecordingFilter.WORK -> items.filter { it.meta.category == RecordingCategory.WORK }
            RecordingFilter.MEETINGS -> items.filter { it.meta.category == RecordingCategory.MEETINGS }
            RecordingFilter.PERSONAL -> items.filter { it.meta.category == RecordingCategory.PERSONAL }
        }
        val q = query.trim().lowercase(Locale.getDefault())
        if (q.isEmpty()) return byCategory
        return byCategory.filter { item ->
            item.meta.title.lowercase(Locale.getDefault()).contains(q) ||
                item.meta.note.lowercase(Locale.getDefault()).contains(q) ||
                item.meta.bookmarks.any { it.label.lowercase(Locale.getDefault()).contains(q) }
        }
    }
}

/** Pure-JVM validation, bookmark shifting, and waveform slicing for lossless audio trimming. */
object TrimRangeValidator {
    const val MIN_TRIM_DURATION_MS = 500L

    data class TrimRange(val startMs: Long, val endMs: Long) {
        val durationMs: Long get() = (endMs - startMs).coerceAtLeast(0L)
    }

    /** Clamps and validates requested trim bounds against total recording duration. */
    fun validate(startMs: Long, endMs: Long, totalDurationMs: Long): TrimRange? {
        if (totalDurationMs < MIN_TRIM_DURATION_MS) return null
        val s = startMs.coerceIn(0L, totalDurationMs)
        val e = endMs.coerceIn(0L, totalDurationMs)
        if (e - s < MIN_TRIM_DURATION_MS) return null
        return TrimRange(s, e)
    }

    /** Returns true when the trim range meaningfully cuts the recording. */
    fun isMeaningfulCut(startMs: Long, endMs: Long, totalDurationMs: Long): Boolean {
        val range = validate(startMs, endMs, totalDurationMs) ?: return false
        return range.startMs > 50L || (totalDurationMs - range.endMs) > 50L
    }

    /** Shifts bookmarks inside [startMs, endMs] relative to startMs, dropping cut bookmarks. */
    fun shiftBookmarksAfterTrim(
        bookmarks: List<RecordingBookmark>,
        startMs: Long,
        endMs: Long,
    ): List<RecordingBookmark> = BookmarkHelper.sort(
        bookmarks
            .filter { it.positionMs in startMs..endMs }
            .map { it.copy(positionMs = (it.positionMs - startMs).coerceAtLeast(0L)) }
    )

    /** Slices waveform peaks proportionally to [startMs, endMs] and resamples to targetCount bars. */
    fun slicePeaksForTrim(
        peaks: List<Float>,
        startMs: Long,
        endMs: Long,
        totalDurationMs: Long,
        targetCount: Int = 72,
    ): List<Float> {
        if (peaks.isEmpty() || totalDurationMs <= 0L || endMs <= startMs) {
            return MetadataCodec.downsamplePeaks(emptyList(), targetCount)
        }
        val startFrac = (startMs.toDouble() / totalDurationMs).coerceIn(0.0, 1.0)
        val endFrac = (endMs.toDouble() / totalDurationMs).coerceIn(startFrac, 1.0)
        val startIdx = (startFrac * peaks.size).toInt().coerceIn(0, peaks.lastIndex)
        val endIdx = kotlin.math.ceil(endFrac * peaks.size).toInt().coerceIn(startIdx + 1, peaks.size)
        return MetadataCodec.downsamplePeaks(peaks.subList(startIdx, endIdx), targetCount)
    }
}

/** Pure-JVM silence detector for smart playback skipping using the recording's amplitude envelope. */
object SilenceSkipper {
    const val DEFAULT_THRESHOLD = 0.14f
    const val DEFAULT_MIN_SPAN_MS = 1200L

    data class Span(val startMs: Long, val endMs: Long)

    fun findSilentSpans(
        peaks: List<Float>,
        durationMs: Long,
        threshold: Float = DEFAULT_THRESHOLD,
        minSpanMs: Long = DEFAULT_MIN_SPAN_MS,
    ): List<Span> {
        if (peaks.isEmpty() || durationMs <= 0L) return emptyList()
        val barMs = durationMs.toDouble() / peaks.size
        val spans = mutableListOf<Span>()
        var runStart = -1
        for (i in peaks.indices) {
            if (peaks[i] <= threshold) {
                if (runStart < 0) runStart = i
            } else if (runStart >= 0) {
                val startMs = (runStart * barMs).toLong()
                val endMs = (i * barMs).toLong()
                if (endMs - startMs >= minSpanMs) {
                    spans.add(Span(startMs, endMs))
                }
                runStart = -1
            }
        }
        if (runStart >= 0) {
            val startMs = (runStart * barMs).toLong()
            if (durationMs - startMs >= minSpanMs) {
                spans.add(Span(startMs, durationMs))
            }
        }
        return spans
    }

    /** If [positionMs] falls inside a silent span, returns the end timestamp to jump to (keeping tiny tail buffer). */
    fun skipTargetMs(positionMs: Long, spans: List<Span>, leadBufferMs: Long = 120L): Long? {
        for (span in spans) {
            if (positionMs in span.startMs until (span.endMs - leadBufferMs)) {
                return (span.endMs - leadBufferMs).coerceAtLeast(span.startMs)
            }
        }
        return null
    }

    /** Returns trimmed [startMs, endMs] spanning the first to last audible peak (for 1-tap auto-trim silence). */
    fun speechBoundsMs(
        peaks: List<Float>,
        durationMs: Long,
        threshold: Float = DEFAULT_THRESHOLD,
        padMs: Long = 200L,
    ): TrimRangeValidator.TrimRange? {
        if (peaks.isEmpty() || durationMs < TrimRangeValidator.MIN_TRIM_DURATION_MS) return null
        val first = peaks.indexOfFirst { it > threshold }
        val last = peaks.indexOfLast { it > threshold }
        if (first < 0 || last < first) return null
        val barMs = durationMs.toDouble() / peaks.size
        val startMs = ((first * barMs).toLong() - padMs).coerceAtLeast(0L)
        val endMs = (((last + 1) * barMs).toLong() + padMs).coerceAtMost(durationMs)
        return TrimRangeValidator.validate(startMs, endMs, durationMs)
    }
}

/** Pure-JVM A-B loop state helper for studying and transcription. */
data class AbLoopState(
    val startMs: Long? = null,
    val endMs: Long? = null,
) {
    val isActive: Boolean get() = startMs != null && endMs != null && endMs > startMs

    fun tapAt(positionMs: Long, durationMs: Long): AbLoopState {
        val pos = positionMs.coerceIn(0L, durationMs.coerceAtLeast(0L))
        return when {
            startMs == null -> AbLoopState(startMs = pos, endMs = null)
            endMs == null -> {
                if (pos > startMs + 300L) AbLoopState(startMs = startMs, endMs = pos)
                else AbLoopState(startMs = null, endMs = null)
            }
            else -> AbLoopState(startMs = null, endMs = null)
        }
    }

    fun shouldJumpToStart(positionMs: Long): Boolean =
        isActive && positionMs >= endMs!!
}

/** Pure-JVM text formatter for sharing a recording's note & timestamped bookmarks to SahlNotes. */
object ShareFormatter {
    fun buildNoteText(
        meta: RecordingMeta,
        categoryLabel: String?,
        noteHeader: String,
        bookmarksHeader: String,
        durationLabel: String,
        style: NumeralStyle = NumeralStyle.WESTERN,
    ): String {
        val sb = StringBuilder()
        sb.append(meta.title)
        sb.append('\n')
        sb.append(durationLabel).append(": ").append(TimeFormatter.formatDuration(meta.durationMs, style))
        if (!categoryLabel.isNullOrBlank()) {
            sb.append(" · ").append(categoryLabel)
        }
        if (meta.note.isNotBlank()) {
            sb.append("\n\n").append(noteHeader).append('\n').append(meta.note.trim())
        }
        if (meta.bookmarks.isNotEmpty()) {
            sb.append("\n\n").append(bookmarksHeader).append('\n')
            for (b in BookmarkHelper.sort(meta.bookmarks)) {
                sb.append("- [").append(TimeFormatter.formatBookmark(b.positionMs, style)).append("] ")
                sb.append(b.label.ifBlank { "—" }).append('\n')
            }
        }
        return sb.toString().trim()
    }
}

object MetadataCodec {
    fun encode(meta: RecordingMeta): String {
        val root = JSONObject()
        root.put("id", meta.id)
        root.put("title", meta.title)
        root.put("fileName", meta.fileName)
        root.put("createdAtMs", meta.createdAtMs)
        root.put("durationMs", meta.durationMs.coerceAtLeast(0L))
        root.put("bitrateBps", meta.bitrateBps)
        root.put("sampleRateHz", meta.sampleRateHz)
        root.put("category", meta.category.name)
        root.put("starred", meta.starred)
        root.put("note", meta.note)

        val bookmarksArr = JSONArray()
        for (b in BookmarkHelper.sort(meta.bookmarks)) {
            val bo = JSONObject()
            bo.put("id", b.id)
            bo.put("positionMs", b.positionMs.coerceAtLeast(0L))
            bo.put("label", b.label)
            bo.put("createdAtMs", b.createdAtMs)
            bookmarksArr.put(bo)
        }
        root.put("bookmarks", bookmarksArr)

        val peaksArr = JSONArray()
        for (p in meta.peaks) {
            peaksArr.put(p.coerceIn(0f, 1f).toDouble())
        }
        root.put("peaks", peaksArr)
        return root.toString()
    }

    fun decode(json: String): RecordingMeta? = runCatching {
        val root = JSONObject(json)
        val id = root.getString("id")
        val title = root.getString("title")
        val fileName = root.getString("fileName")
        val createdAtMs = root.getLong("createdAtMs")
        val durationMs = root.optLong("durationMs", 0L).coerceAtLeast(0L)
        val bitrateBps = root.optInt("bitrateBps", RecordingQuality.HIGH.bitrateBps)
        val sampleRateHz = root.optInt("sampleRateHz", RecordingQuality.HIGH.sampleRateHz)
        val category = RecordingCategory.fromName(root.optString("category", RecordingCategory.NONE.name))
        val starred = root.optBoolean("starred", false)
        val note = root.optString("note", "")

        val bookmarks = mutableListOf<RecordingBookmark>()
        val bArr = root.optJSONArray("bookmarks")
        if (bArr != null) {
            for (i in 0 until bArr.length()) {
                val bo = bArr.optJSONObject(i) ?: continue
                val bid = bo.optString("id").ifEmpty { UUID.randomUUID().toString() }
                val pos = bo.optLong("positionMs", 0L).coerceAtLeast(0L)
                val label = bo.optString("label", "")
                val created = bo.optLong("createdAtMs", createdAtMs)
                bookmarks.add(RecordingBookmark(bid, pos, label, created))
            }
        }

        val peaks = mutableListOf<Float>()
        val pArr = root.optJSONArray("peaks")
        if (pArr != null) {
            for (i in 0 until pArr.length()) {
                peaks.add(pArr.optDouble(i, 0.0).toFloat().coerceIn(0f, 1f))
            }
        }

        RecordingMeta(
            id = id,
            title = title,
            fileName = fileName,
            createdAtMs = createdAtMs,
            durationMs = durationMs,
            bitrateBps = bitrateBps,
            sampleRateHz = sampleRateHz,
            bookmarks = BookmarkHelper.sort(bookmarks),
            peaks = peaks,
            category = category,
            starred = starred,
            note = note,
        )
    }.getOrNull()

    /** Downsamples raw recorded amplitude samples into a fixed-size normalized bar array for scrubbing. */
    fun downsamplePeaks(samples: List<Float>, targetCount: Int = 72): List<Float> {
        if (targetCount <= 0) return emptyList()
        if (samples.isEmpty()) return List(targetCount) { 0.12f }
        val result = ArrayList<Float>(targetCount)
        val step = samples.size.toDouble() / targetCount
        for (i in 0 until targetCount) {
            val start = (i * step).toInt().coerceIn(0, samples.lastIndex)
            val end = ((i + 1) * step).toInt().coerceIn(start + 1, samples.size)
            var peak = 0f
            for (j in start until end) {
                val v = samples[j].coerceIn(0f, 1f)
                if (v > peak) peak = v
            }
            result.add(peak.coerceIn(0.08f, 1f))
        }
        return result
    }
}
