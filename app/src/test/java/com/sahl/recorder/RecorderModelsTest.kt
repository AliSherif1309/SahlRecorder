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
}
