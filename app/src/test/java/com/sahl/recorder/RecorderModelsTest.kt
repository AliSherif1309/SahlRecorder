package com.sahl.recorder

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class RecorderModelsTest {
    @Test
    fun numeralFormattingConvertsDigitsCorrectly() {
        assertEquals("12:34", NumeralFormatter.format("12:34", NumeralStyle.WESTERN))
        assertEquals("١٢:٣٤", NumeralFormatter.format("12:34", NumeralStyle.ARABIC_INDIC))
        assertEquals("١٢٨ kbps", NumeralFormatter.format("128 kbps", NumeralStyle.ARABIC_INDIC))
        assertEquals("٠", NumeralFormatter.format(0, NumeralStyle.ARABIC_INDIC))
        assertEquals("٤٥", NumeralFormatter.format(45L, NumeralStyle.ARABIC_INDIC))
    }

    @Test
    fun timeFormatterFormatsSecondsMinutesAndHours() {
        assertEquals("00:00", TimeFormatter.formatDuration(0L))
        assertEquals("00:09", TimeFormatter.formatDuration(9_500L))
        assertEquals("02:15", TimeFormatter.formatDuration(135_000L))
        assertEquals("1:05:03", TimeFormatter.formatDuration(3_903_000L))
        assertEquals("٠٢:١٥", TimeFormatter.formatDuration(135_000L, NumeralStyle.ARABIC_INDIC))
        assertEquals("1:05", TimeFormatter.formatBookmark(65_000L))
        assertEquals("١:٠٥", TimeFormatter.formatBookmark(65_000L, NumeralStyle.ARABIC_INDIC))
    }

    @Test
    fun fileSizeAndBitrateHelpersWork() {
        assertEquals("512 B", FileSizeFormatter.format(512L, false, NumeralStyle.WESTERN))
        assertEquals("٥١٢ بايت", FileSizeFormatter.format(512L, true, NumeralStyle.ARABIC_INDIC))
        assertEquals("1.5 KB", FileSizeFormatter.format(1536L, false, NumeralStyle.WESTERN))
        assertEquals("2.0 MB", FileSizeFormatter.format(2L * 1024 * 1024, false, NumeralStyle.WESTERN))
        assertEquals(64, BitrateHelper.toKbps(RecordingQuality.STANDARD.bitrateBps))
        assertEquals(128, BitrateHelper.toKbps(RecordingQuality.HIGH.bitrateBps))
        // 60s at 128kbps = 60 * 16000 = 960,000 bytes
        assertEquals(960_000L, BitrateHelper.estimateBytes(60_000L, 128_000))
        assertEquals(0L, BitrateHelper.estimateBytes(-10L, 128_000))
    }

    @Test
    fun filenameHelperGeneratesAndSanitizesProperly() {
        val name = FilenameHelper.generateAudioFileName(1700000000000L, "abcdef-1234-5678")
        assertTrue(name.startsWith("SR_"))
        assertTrue(name.endsWith("_abcdef.m4a"))
        assertEquals(name.removeSuffix(".m4a") + ".json", FilenameHelper.metaFileNameFor(name))
        assertEquals("My Lecture Part 1", FilenameHelper.sanitizeTitle("My/Lecture: Part*1?", "Fallback"))
        assertEquals("Fallback", FilenameHelper.sanitizeTitle("   ///   ", "Fallback"))
        assertEquals("Meeting.m4a", FilenameHelper.shareFileName("Meeting"))
        assertEquals("Meeting.m4a", FilenameHelper.shareFileName("Meeting.m4a"))
    }

    @Test
    fun bookmarkHelperSortsClampsUpdatesAndRemoves() {
        var list = emptyList<RecordingBookmark>()
        list = BookmarkHelper.add(list, 30_000L, "Second")
        list = BookmarkHelper.add(list, 5_000L, "First")
        list = BookmarkHelper.add(list, 999_000L, "Clamped", maxDurationMs = 60_000L)
        assertEquals(listOf(5_000L, 30_000L, 60_000L), list.map { it.positionMs })

        val idToEdit = list[1].id
        list = BookmarkHelper.updateLabel(list, idToEdit, "Updated Second")
        assertEquals("Updated Second", list[1].label)

        list = BookmarkHelper.remove(list, idToEdit)
        assertEquals(2, list.size)
        assertEquals(listOf("First", "Clamped"), list.map { it.label })
    }

    @Test
    fun metadataCodecRoundTripsJsonWithBookmarksAndPeaks() {
        val original = RecordingMeta(
            id = "rec-1",
            title = "محاضرة الفقه ١",
            fileName = "SR_20261225_220000_rec1.m4a",
            createdAtMs = 1_766_690_000_000L,
            durationMs = 180_000L,
            bitrateBps = RecordingQuality.HIGH.bitrateBps,
            sampleRateHz = 44_100,
            bookmarks = listOf(
                RecordingBookmark("b2", 90_000L, "سؤال مهم", 2L),
                RecordingBookmark("b1", 12_000L, "مقدمة", 1L),
            ),
            peaks = listOf(0.1f, 0.5f, 0.9f, 0.3f),
        )
        val json = MetadataCodec.encode(original)
        val decoded = MetadataCodec.decode(json)
        assertNotNull(decoded)
        decoded!!
        assertEquals(original.id, decoded.id)
        assertEquals(original.title, decoded.title)
        assertEquals(original.fileName, decoded.fileName)
        assertEquals(original.durationMs, decoded.durationMs)
        assertEquals(original.bitrateBps, decoded.bitrateBps)
        // Bookmarks sorted by position
        assertEquals(listOf("مقدمة", "سؤال مهم"), decoded.bookmarks.map { it.label })
        assertEquals(4, decoded.peaks.size)
        assertNull(MetadataCodec.decode("{not-valid-json"))
    }

    @Test
    fun downsamplePeaksReturnsFixedSizeNormalizedArray() {
        val empty = MetadataCodec.downsamplePeaks(emptyList(), 20)
        assertEquals(20, empty.size)
        val down = MetadataCodec.downsamplePeaks(List(200) { (it % 100) / 100f }, 40)
        assertEquals(40, down.size)
        assertTrue(down.all { it in 0.08f..1.0f })
    }

    @Test
    fun playbackSpeedCyclesThroughPresets() {
        assertEquals(1.25f, PlaybackSpeedHelper.nextSpeed(1.0f), 0.001f)
        assertEquals(1.5f, PlaybackSpeedHelper.nextSpeed(1.25f), 0.001f)
        assertEquals(2.0f, PlaybackSpeedHelper.nextSpeed(1.5f), 0.001f)
        assertEquals(0.75f, PlaybackSpeedHelper.nextSpeed(2.0f), 0.001f)
        assertEquals(1.0f, PlaybackSpeedHelper.nextSpeed(0.75f), 0.001f)
        assertEquals("١.٥x", PlaybackSpeedHelper.format(1.5f, NumeralStyle.ARABIC_INDIC))
    }

    @Test
    fun searchFilterMatchesTitleAndBookmarkLabels() {
        val a = RecordingItem(
            RecordingMeta("1", "Morning Notes", "a.m4a", 1L, 1000L, bookmarks = listOf(RecordingBookmark("b1", 500L, "Action items"))),
            File("a.m4a"),
            100L,
        )
        val b = RecordingItem(
            RecordingMeta("2", "Friday Khutbah", "b.m4a", 2L, 2000L),
            File("b.m4a"),
            200L,
        )
        assertEquals(2, SearchFilter.filter(listOf(a, b), "").size)
        assertEquals(listOf(a), SearchFilter.filter(listOf(a, b), "action"))
        assertEquals(listOf(b), SearchFilter.filter(listOf(a, b), "khutbah"))
        assertFalse(SearchFilter.filter(listOf(a, b), "nonexistent").isNotEmpty())
    }

    @Test
    fun updaterValidatesRepoAssetsAndVersions() {
        assertTrue(Updater.validAsset("https://github.com/AliSherif1309/SahlRecorder/releases/download/v0.1.0/SahlRecorder-v0.1.0.apk"))
        assertFalse(Updater.validAsset("https://github.com/OtherUser/SahlRecorder/releases/download/v0.1.0/SahlRecorder-v0.1.0.apk"))
        assertEquals(1, Updater.compareVersions("v0.2.0", "0.1.9"))
        assertEquals(0, Updater.compareVersions("v0.1.0", "0.1.0"))
        assertEquals(-1, Updater.compareVersions("0.1.0", "0.2.0"))
    }

    @Test
    fun trimRangeValidatorValidatesAndShiftsBookmarks() {
        assertNull(TrimRangeValidator.validate(0L, 400L, 10_000L))
        assertNull(TrimRangeValidator.validate(5_000L, 5_200L, 10_000L))
        assertNull(TrimRangeValidator.validate(0L, 300L, 300L))

        val range = TrimRangeValidator.validate(-500L, 12_000L, 10_000L)
        assertNotNull(range)
        assertEquals(0L, range!!.startMs)
        assertEquals(10_000L, range.endMs)
        assertFalse(TrimRangeValidator.isMeaningfulCut(0L, 10_000L, 10_000L))
        assertTrue(TrimRangeValidator.isMeaningfulCut(1_000L, 10_000L, 10_000L))

        val marks = listOf(
            RecordingBookmark("b1", 1_000L, "Before cut"),
            RecordingBookmark("b2", 3_500L, "Kept 1"),
            RecordingBookmark("b3", 7_000L, "Kept 2"),
            RecordingBookmark("b4", 9_500L, "After cut"),
        )
        val shifted = TrimRangeValidator.shiftBookmarksAfterTrim(marks, 2_000L, 8_000L)
        assertEquals(listOf("Kept 1", "Kept 2"), shifted.map { it.label })
        assertEquals(listOf(1_500L, 5_000L), shifted.map { it.positionMs })

        val peaks = List(100) { if (it in 20..79) 0.8f else 0.1f }
        val sliced = TrimRangeValidator.slicePeaksForTrim(peaks, 2_000L, 8_000L, 10_000L, targetCount = 24)
        assertEquals(24, sliced.size)
        assertTrue(sliced.all { it >= 0.7f })
    }

    @Test
    fun categoryAndStarredFilteringWorksWithNotes() {
        val work = RecordingItem(
            RecordingMeta("1", "Standup", "a.m4a", 1L, 1000L, category = RecordingCategory.WORK, starred = true, note = "Deploy v2 on Thursday"),
            File("a.m4a"),
            100L,
        )
        val meet = RecordingItem(
            RecordingMeta("2", "Client Call", "b.m4a", 2L, 2000L, category = RecordingCategory.MEETINGS, starred = false),
            File("b.m4a"),
            200L,
        )
        val personal = RecordingItem(
            RecordingMeta("3", "Idea", "c.m4a", 3L, 3000L, category = RecordingCategory.PERSONAL, starred = true),
            File("c.m4a"),
            300L,
        )
        val all = listOf(work, meet, personal)
        assertEquals(3, SearchFilter.filter(all, "", RecordingFilter.ALL).size)
        assertEquals(listOf(work, personal), SearchFilter.filter(all, "", RecordingFilter.STARRED))
        assertEquals(listOf(work), SearchFilter.filter(all, "", RecordingFilter.WORK))
        assertEquals(listOf(meet), SearchFilter.filter(all, "", RecordingFilter.MEETINGS))
        assertEquals(listOf(personal), SearchFilter.filter(all, "", RecordingFilter.PERSONAL))
        assertEquals(listOf(work), SearchFilter.filter(all, "thursday", RecordingFilter.ALL))
    }

    @Test
    fun metadataCodecEncodesAndDecodesNewFieldsWithLegacyFallback() {
        val meta = RecordingMeta(
            id = "m-1",
            title = "Board Sync",
            fileName = "SR_1.m4a",
            createdAtMs = 1_000L,
            durationMs = 5_000L,
            category = RecordingCategory.MEETINGS,
            starred = true,
            note = "Review budget",
        )
        val decoded = MetadataCodec.decode(MetadataCodec.encode(meta))
        assertNotNull(decoded)
        assertEquals(RecordingCategory.MEETINGS, decoded!!.category)
        assertTrue(decoded.starred)
        assertEquals("Review budget", decoded.note)

        val legacyJson = """{"id":"old","title":"Old","fileName":"old.m4a","createdAtMs":100,"durationMs":2000}"""
        val legacy = MetadataCodec.decode(legacyJson)
        assertNotNull(legacy)
        assertEquals(RecordingCategory.NONE, legacy!!.category)
        assertFalse(legacy.starred)
        assertEquals("", legacy.note)
    }

    @Test
    fun silenceSkipperAndAbLoopAndShareFormatterWork() {
        // 10 bars across 10s => 1s per bar; bars 2..4 (2s..5s) are silent
        val peaks = listOf(0.7f, 0.6f, 0.08f, 0.09f, 0.1f, 0.8f, 0.7f, 0.6f, 0.5f, 0.6f)
        val spans = SilenceSkipper.findSilentSpans(peaks, durationMs = 10_000L, threshold = 0.14f, minSpanMs = 1200L)
        assertEquals(1, spans.size)
        assertEquals(2000L, spans[0].startMs)
        assertEquals(5000L, spans[0].endMs)
        assertEquals(4880L, SilenceSkipper.skipTargetMs(2500L, spans, leadBufferMs = 120L))
        assertNull(SilenceSkipper.skipTargetMs(500L, spans))

        val edgePeaks = listOf(0.08f, 0.09f, 0.7f, 0.8f, 0.6f, 0.1f, 0.08f, 0.09f, 0.08f, 0.09f)
        val bounds = SilenceSkipper.speechBoundsMs(edgePeaks, durationMs = 10_000L, threshold = 0.14f, padMs = 200L)
        assertNotNull(bounds)
        assertEquals(1800L, bounds!!.startMs)
        assertEquals(5200L, bounds.endMs)

        var loop = AbLoopState()
        loop = loop.tapAt(2_000L, 10_000L)
        assertEquals(2_000L, loop.startMs)
        assertFalse(loop.isActive)
        loop = loop.tapAt(6_000L, 10_000L)
        assertTrue(loop.isActive)
        assertTrue(loop.shouldJumpToStart(6_000L))
        assertFalse(loop.shouldJumpToStart(4_000L))
        loop = loop.tapAt(7_000L, 10_000L)
        assertFalse(loop.isActive)

        val meta = RecordingMeta(
            id = "s-1",
            title = "Lecture",
            fileName = "s1.m4a",
            createdAtMs = 100L,
            durationMs = 95_000L,
            category = RecordingCategory.WORK,
            note = "Key takeaway",
            bookmarks = listOf(RecordingBookmark("b1", 65_000L, "Summary")),
        )
        val text = ShareFormatter.buildNoteText(meta, "Work", "Notes", "Bookmarks", "Duration")
        assertTrue(text.contains("Lecture"))
        assertTrue(text.contains("Work"))
        assertTrue(text.contains("Key takeaway"))
        assertTrue(text.contains("[1:05] Summary"))
    }
}
