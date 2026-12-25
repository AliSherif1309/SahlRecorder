package com.sahl.recorder

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaRecorder
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import java.io.File
import java.nio.ByteBuffer
import kotlin.concurrent.thread
import kotlin.math.abs
import kotlin.math.sqrt

/** Capability check & optional AudioRecord + NoiseSuppressor/AGC -> AAC MediaCodec recorder. */
object AudioEnhancement {
    fun isNoiseSuppressorAvailable(): Boolean =
        runCatching { NoiseSuppressor.isAvailable() }.getOrDefault(false)

    fun isAgcAvailable(): Boolean =
        runCatching { AutomaticGainControl.isAvailable() }.getOrDefault(false)

    fun isAnyAvailable(): Boolean = isNoiseSuppressorAvailable() || isAgcAvailable()
}

/**
 * Pure-platform AAC/M4A recorder backed by AudioRecord + MediaCodec + MediaMuxer
 * that attaches Android's built-in NoiseSuppressor and AutomaticGainControl when available.
 * Supports pause/resume, live amplitude sampling, and guaranteed native teardown.
 */
class EnhancedAacRecorder(
    private val outputFile: File,
    private val quality: RecordingQuality,
) {
    private var audioRecord: AudioRecord? = null
    private var noiseSuppressor: NoiseSuppressor? = null
    private var agc: AutomaticGainControl? = null
    private var codec: MediaCodec? = null
    private var muxer: MediaMuxer? = null
    private var trackIndex = -1
    private var muxerStarted = false

    @Volatile private var running = false
    @Volatile private var paused = false
    @Volatile private var latestAmp = 0f
    private var worker: Thread? = null

    val currentAmplitude: Float get() = if (paused || !running) 0f else latestAmp

    @SuppressLint("MissingPermission")
    fun start() {
        val sampleRate = quality.sampleRateHz
        val channelConfig = AudioFormat.CHANNEL_IN_MONO
        val encoding = AudioFormat.ENCODING_PCM_16BIT
        val minBuf = AudioRecord.getMinBufferSize(sampleRate, channelConfig, encoding)
        require(minBuf > 0) { "Unsupported AudioRecord config" }
        val readBufSize = (minBuf * 2).coerceAtLeast(4096)

        val record = AudioRecord(
            MediaRecorder.AudioSource.VOICE_COMMUNICATION,
            sampleRate,
            channelConfig,
            encoding,
            readBufSize,
        )
        require(record.state == AudioRecord.STATE_INITIALIZED) { "AudioRecord failed to initialize" }
        audioRecord = record

        val sessionId = record.audioSessionId
        if (AudioEnhancement.isNoiseSuppressorAvailable()) {
            noiseSuppressor = runCatching {
                NoiseSuppressor.create(sessionId)?.apply { enabled = true }
            }.getOrNull()
        }
        if (AudioEnhancement.isAgcAvailable()) {
            agc = runCatching {
                AutomaticGainControl.create(sessionId)?.apply { enabled = true }
            }.getOrNull()
        }

        val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, 1).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, quality.bitrateBps)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, readBufSize)
        }
        val enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        enc.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        enc.start()
        codec = enc

        muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        trackIndex = -1
        muxerStarted = false

        running = true
        paused = false
        record.startRecording()

        worker = thread(name = "SahlEnhancedRecorder", isDaemon = true) {
            encodeLoop(record, enc, readBufSize, sampleRate)
        }
    }

    fun pause() {
        paused = true
        latestAmp = 0f
    }

    fun resume() {
        paused = false
    }

    fun stopAndRelease() {
        running = false
        paused = false
        runCatching { worker?.join(2500L) }
        worker = null
        releaseResources()
    }

    private fun encodeLoop(record: AudioRecord, enc: MediaCodec, readBufSize: Int, sampleRate: Int) {
        val pcmBytes = ByteArray(readBufSize)
        val bufferInfo = MediaCodec.BufferInfo()
        var totalSamplesEncoded = 0L
        var endOfStreamQueued = false

        try {
            while (running || !endOfStreamQueued) {
                if (paused && running) {
                    Thread.sleep(25L)
                    continue
                }

                if (running) {
                    val read = record.read(pcmBytes, 0, pcmBytes.size)
                    if (read > 0) {
                        latestAmp = computeNormalizedAmplitude(pcmBytes, read)
                        val inputIdx = enc.dequeueInputBuffer(10_000L)
                        if (inputIdx >= 0) {
                            val inBuf: ByteBuffer? = enc.getInputBuffer(inputIdx)
                            inBuf?.clear()
                            val toCopy = read.coerceAtMost(inBuf?.remaining() ?: read)
                            inBuf?.put(pcmBytes, 0, toCopy)
                            val ptsUs = (totalSamplesEncoded * 1_000_000L) / sampleRate
                            totalSamplesEncoded += (toCopy / 2)
                            enc.queueInputBuffer(inputIdx, 0, toCopy, ptsUs, 0)
                        }
                    }
                } else if (!endOfStreamQueued) {
                    val inputIdx = enc.dequeueInputBuffer(10_000L)
                    if (inputIdx >= 0) {
                        val ptsUs = (totalSamplesEncoded * 1_000_000L) / sampleRate
                        enc.queueInputBuffer(inputIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        endOfStreamQueued = true
                    }
                }

                drainEncoder(enc, bufferInfo, endOfStream = !running)
            }
        } catch (_: Exception) {
            // Safely exit; caller checks file integrity.
        } finally {
            releaseResources()
        }
    }

    private fun drainEncoder(enc: MediaCodec, info: MediaCodec.BufferInfo, endOfStream: Boolean) {
        val m = muxer ?: return
        while (true) {
            val outIdx = enc.dequeueOutputBuffer(info, if (endOfStream) 10_000L else 0L)
            when {
                outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> break
                outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    if (!muxerStarted) {
                        trackIndex = m.addTrack(enc.outputFormat)
                        m.start()
                        muxerStarted = true
                    }
                }
                outIdx >= 0 -> {
                    val outBuf = enc.getOutputBuffer(outIdx)
                    if (outBuf != null && info.size > 0 && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && muxerStarted) {
                        outBuf.position(info.offset)
                        outBuf.limit(info.offset + info.size)
                        m.writeSampleData(trackIndex, outBuf, info)
                    }
                    enc.releaseOutputBuffer(outIdx, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                }
                else -> break
            }
        }
    }

    private fun computeNormalizedAmplitude(pcm: ByteArray, length: Int): Float {
        var maxSample = 0
        var i = 0
        while (i + 1 < length) {
            val lo = pcm[i].toInt() and 0xFF
            val hi = pcm[i + 1].toInt()
            val sample = abs((hi shl 8) or lo)
            if (sample > maxSample) maxSample = sample
            i += 2
        }
        return sqrt(maxSample.coerceIn(0, 32767) / 32767.0).toFloat().coerceIn(0.05f, 1f)
    }

    private fun releaseResources() {
        runCatching { noiseSuppressor?.release() }
        noiseSuppressor = null
        runCatching { agc?.release() }
        agc = null
        runCatching {
            audioRecord?.let {
                if (it.recordingState == AudioRecord.RECORDSTATE_RECORDING) it.stop()
                it.release()
            }
        }
        audioRecord = null
        runCatching {
            codec?.stop()
            codec?.release()
        }
        codec = null
        runCatching {
            if (muxerStarted) muxer?.stop()
            muxer?.release()
        }
        muxer = null
        muxerStarted = false
    }
}
