package com.sahl.recorder

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.nio.ByteBuffer

/**
 * Pure-platform lossless AAC/M4A audio trimmer powered by MediaExtractor + MediaMuxer.
 * Zero FFmpeg bloat, zero re-encoding quality loss.
 */
object AudioTrimmer {
    private const val DEFAULT_BUFFER_SIZE = 256 * 1024

    /**
     * Losslessly copies compressed audio samples in [startMs, endMs] from [inputFile] to [outputFile].
     * Returns the resulting output duration in milliseconds on success.
     */
    fun trimM4a(
        inputFile: File,
        outputFile: File,
        startMs: Long,
        endMs: Long,
    ): Result<Long> = runCatching {
        require(inputFile.isFile && inputFile.length() > 0L) { "Input recording not found" }
        require(endMs > startMs) { "Invalid trim range" }

        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        var muxerStarted = false

        try {
            extractor.setDataSource(inputFile.absolutePath)
            var audioTrackIndex = -1
            var audioFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    audioFormat = fmt
                    break
                }
            }
            require(audioTrackIndex >= 0 && audioFormat != null) { "No audio track found" }

            extractor.selectTrack(audioTrackIndex)
            val startUs = startMs.coerceAtLeast(0L) * 1000L
            val endUs = endMs * 1000L

            if (outputFile.exists()) outputFile.delete()
            muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val muxTrackIndex = muxer.addTrack(audioFormat)
            muxer.start()
            muxerStarted = true

            val maxInput = if (audioFormat.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                audioFormat.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE).coerceAtLeast(DEFAULT_BUFFER_SIZE)
            } else {
                DEFAULT_BUFFER_SIZE
            }
            var buffer = ByteBuffer.allocate(maxInput)
            val bufferInfo = MediaCodec.BufferInfo()

            extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            var firstKeptTimeUs = -1L
            var lastWrittenTimeUs = 0L
            var samplesWritten = 0

            while (true) {
                bufferInfo.offset = 0
                val sampleSize = extractor.readSampleData(buffer, 0)
                if (sampleSize < 0) break

                val sampleTimeUs = extractor.sampleTime
                if (sampleTimeUs < 0L) break
                if (sampleTimeUs > endUs) break

                if (sampleTimeUs >= startUs || firstKeptTimeUs >= 0L) {
                    if (firstKeptTimeUs < 0L) firstKeptTimeUs = sampleTimeUs
                    bufferInfo.size = sampleSize
                    bufferInfo.presentationTimeUs = (sampleTimeUs - firstKeptTimeUs).coerceAtLeast(lastWrittenTimeUs)
                    val flags = extractor.sampleFlags
                    bufferInfo.flags = if ((flags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                        MediaCodec.BUFFER_FLAG_KEY_FRAME
                    } else {
                        0
                    }
                    muxer.writeSampleData(muxTrackIndex, buffer, bufferInfo)
                    lastWrittenTimeUs = bufferInfo.presentationTimeUs
                    samplesWritten++
                }

                extractor.advance()
                // Grow buffer defensively if needed on unusual streams
                if (extractor.sampleSize > buffer.capacity()) {
                    buffer = ByteBuffer.allocate(extractor.sampleSize.toInt() + 16_384)
                }
            }

            require(samplesWritten > 0) { "No audio samples found in selected range" }
            (lastWrittenTimeUs / 1000L).coerceAtLeast(endMs - startMs)
        } catch (e: Exception) {
            runCatching { if (outputFile.exists()) outputFile.delete() }
            throw e
        } finally {
            if (muxerStarted) {
                runCatching { muxer?.stop() }
            }
            runCatching { muxer?.release() }
            runCatching { extractor.release() }
        }
    }
}
