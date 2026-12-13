package com.framecraft.ai.pipeline

import com.framecraft.ai.data.remote.TtsAudioResult
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

data class TrimmedAudioClip(
    val pcm24kMono: ByteArray,
    val durationMs: Long,
    val speechStartOffsetMs: Long,
    val speechEndOffsetMs: Long
)

object AudioProcessor {
    const val BASE_SAMPLE_RATE = 24_000
    const val AAC_SAMPLE_RATE = 44_100
    private const val BYTES_PER_SAMPLE = 2

    fun trimAndAnalyzeSpeech(
        pcmBytes: ByteArray,
        sampleRateHz: Int = BASE_SAMPLE_RATE
    ): TrimmedAudioClip {
        val totalSamples = pcmBytes.size / BYTES_PER_SAMPLE
        if (totalSamples <= 0) {
            val silence = ByteArray(sampleRateHz * BYTES_PER_SAMPLE) // 1s fallback silence
            return TrimmedAudioClip(silence, 1000L, 100L, 900L)
        }

        val samples = ShortArray(totalSamples)
        ByteBuffer.wrap(pcmBytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(samples)

        val windowSamples = (sampleRateHz * 20) / 1000 // 20ms frame
        val windowCount = max(1, totalSamples / windowSamples)
        val rmsValues = DoubleArray(windowCount)
        var peakRms = 0.0

        for (w in 0 until windowCount) {
            val start = w * windowSamples
            val end = min(totalSamples, start + windowSamples)
            var sumSq = 0.0
            for (i in start until end) {
                val s = samples[i].toDouble()
                sumSq += s * s
            }
            val rms = sqrt(sumSq / max(1, end - start))
            rmsValues[w] = rms
            if (rms > peakRms) peakRms = rms
        }

        val threshold = max(180.0, peakRms * 0.06)
        val firstVoiceWin = rmsValues.indexOfFirst { it >= threshold }.let { if (it < 0) 0 else it }
        val lastVoiceWin = rmsValues.indexOfLast { it >= threshold }.let { if (it < 0) windowCount - 1 else it }

        val prePadWins = 5 // 100ms
        val postPadWins = 9 // 180ms
        val trimStartWin = max(0, firstVoiceWin - prePadWins)
        val trimEndWin = min(windowCount - 1, lastVoiceWin + postPadWins)

        val trimStartSample = trimStartWin * windowSamples
        val trimEndSample = min(totalSamples, (trimEndWin + 1) * windowSamples)
        val outSampleCount = max(1, trimEndSample - trimStartSample)

        val outBytes = ByteArray(outSampleCount * BYTES_PER_SAMPLE)
        ByteBuffer.wrap(outBytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
            .put(samples, trimStartSample, outSampleCount)

        val durationMs = (outSampleCount * 1000L) / sampleRateHz
        val speechStartOffsetMs = ((firstVoiceWin - trimStartWin).coerceAtLeast(0) * 20L)
        val speechEndOffsetMs = (((lastVoiceWin - trimStartWin + 1).coerceAtLeast(1) * 20L))
            .coerceAtMost(durationMs)

        return TrimmedAudioClip(
            pcm24kMono = outBytes,
            durationMs = max(600L, durationMs),
            speechStartOffsetMs = speechStartOffsetMs,
            speechEndOffsetMs = max(speechStartOffsetMs + 200L, speechEndOffsetMs)
        )
    }

    fun writeMasterWav(clips: List<ByteArray>, outputWavFile: File, sampleRateHz: Int = BASE_SAMPLE_RATE): ByteArray {
        val totalPcmBytes = clips.sumOf { it.size }
        val combined = ByteArray(totalPcmBytes)
        var offset = 0
        for (clip in clips) {
            System.arraycopy(clip, 0, combined, offset, clip.size)
            offset += clip.size
        }

        outputWavFile.parentFile?.mkdirs()
        outputWavFile.outputStream().use { out ->
            out.write(buildWavHeader(totalPcmBytes, sampleRateHz, channels = 1, bitsPerSample = 16))
            out.write(combined)
        }
        return combined
    }

    fun resampleMono16BitPcm(input: ByteArray, srcRate: Int, dstRate: Int): ByteArray {
        if (srcRate == dstRate || input.size < 4) return input
        val srcSamplesCount = input.size / 2
        val srcSamples = ShortArray(srcSamplesCount)
        ByteBuffer.wrap(input).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(srcSamples)

        val ratio = srcRate.toDouble() / dstRate.toDouble()
        val dstSamplesCount = max(1, (srcSamplesCount / ratio).toInt())
        val dstSamples = ShortArray(dstSamplesCount)

        for (i in 0 until dstSamplesCount) {
            val srcPos = i * ratio
            val idx0 = srcPos.toInt().coerceIn(0, srcSamplesCount - 1)
            val idx1 = (idx0 + 1).coerceIn(0, srcSamplesCount - 1)
            val frac = srcPos - idx0
            val sample = srcSamples[idx0] * (1.0 - frac) + srcSamples[idx1] * frac
            dstSamples[i] = sample.toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }

        val out = ByteArray(dstSamplesCount * 2)
        ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().put(dstSamples)
        return out
    }

    fun readWavAs24kMonoPcm(wavFile: File): TtsAudioResult {
        val bytes = wavFile.readBytes()
        require(bytes.size >= 44) { "Invalid WAV file (too small)" }
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)

        var channels = 1
        var sampleRate = BASE_SAMPLE_RATE
        var bitsPerSample = 16
        val pcmStream = ByteArrayOutputStream()

        var pos = 12 // skip RIFF + size + WAVE
        while (pos + 8 <= bytes.size) {
            val chunkId = String(bytes, pos, 4, Charsets.US_ASCII)
            val chunkSize = buf.getInt(pos + 4)
            val dataStart = pos + 8
            val dataEnd = min(bytes.size, dataStart + max(0, chunkSize))
            if (chunkId == "fmt " && dataEnd - dataStart >= 16) {
                channels = buf.getShort(dataStart + 2).toInt()
                sampleRate = buf.getInt(dataStart + 4)
                bitsPerSample = buf.getShort(dataStart + 14).toInt()
            } else if (chunkId == "data") {
                pcmStream.write(bytes, dataStart, dataEnd - dataStart)
            }
            pos = dataStart + chunkSize + (chunkSize and 1)
        }

        var pcm = pcmStream.toByteArray()
        if (bitsPerSample == 16 && channels > 1) {
            pcm = downmixToMono16(pcm, channels)
        }
        val normalized = if (sampleRate != BASE_SAMPLE_RATE) {
            resampleMono16BitPcm(pcm, sampleRate, BASE_SAMPLE_RATE)
        } else {
            pcm
        }
        return TtsAudioResult(normalized, BASE_SAMPLE_RATE)
    }

    private fun downmixToMono16(input: ByteArray, channels: Int): ByteArray {
        val totalFrames = input.size / (2 * channels)
        val src = ShortArray(totalFrames * channels)
        ByteBuffer.wrap(input).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(src)
        val mono = ShortArray(totalFrames)
        for (f in 0 until totalFrames) {
            var acc = 0
            val base = f * channels
            for (c in 0 until channels) {
                acc += src[base + c].toInt()
            }
            mono[f] = (acc / channels).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        val out = ByteArray(totalFrames * 2)
        ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().put(mono)
        return out
    }

    fun buildSilencePcm(durationMs: Long, sampleRateHz: Int = BASE_SAMPLE_RATE): ByteArray {
        val sampleCount = ((durationMs * sampleRateHz) / 1000L).toInt().coerceAtLeast(1)
        return ByteArray(sampleCount * 2)
    }

    fun calculatePcmDurationMs(pcmBytesSize: Int, sampleRateHz: Int = BASE_SAMPLE_RATE): Long =
        max(500L, (pcmBytesSize.toLong() * 1000L) / (sampleRateHz * BYTES_PER_SAMPLE))

    private fun buildWavHeader(
        pcmDataSize: Int,
        sampleRate: Int,
        channels: Int,
        bitsPerSample: Int
    ): ByteArray {
        val byteRate = sampleRate * channels * (bitsPerSample / 8)
        val blockAlign = channels * (bitsPerSample / 8)
        val totalDataLen = pcmDataSize + 36
        return ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(totalDataLen)
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16)
            putShort(1.toShort()) // PCM
            putShort(channels.toShort())
            putInt(sampleRate)
            putInt(byteRate)
            putShort(blockAlign.toShort())
            putShort(bitsPerSample.toShort())
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(pcmDataSize)
        }.array()
    }
}
