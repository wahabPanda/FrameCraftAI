package com.framecraft.ai.render

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import com.framecraft.ai.domain.model.AspectRatio
import com.framecraft.ai.domain.model.CameraMotion
import com.framecraft.ai.domain.model.CaptionPosition
import com.framecraft.ai.domain.model.CaptionStyleConfig
import com.framecraft.ai.domain.model.LanguageConfig
import com.framecraft.ai.domain.model.PreparedSceneAsset
import com.framecraft.ai.domain.model.TimedCaptionCue
import com.framecraft.ai.domain.model.WatermarkConfig
import com.framecraft.ai.domain.model.WatermarkMode
import com.framecraft.ai.domain.model.WatermarkPosition
import com.framecraft.ai.pipeline.AudioProcessor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import kotlin.coroutines.coroutineContext
import kotlin.math.max
import kotlin.math.min

class Mp4VideoRenderer(
    private val captionRenderer: CaptionCanvasRenderer,
    private val fontResolver: ScriptFontResolver
) {

    private data class EncodedAudioSample(
        val bytes: ByteArray,
        val ptsUs: Long,
        val flags: Int
    )

    private data class EncodedAudioTrack(
        val format: MediaFormat,
        val samples: List<EncodedAudioSample>
    )

    private data class SceneTextureEntry(
        val scene: PreparedSceneAsset,
        val texId: Int,
        val aspect: Float
    )

    suspend fun renderVideo(
        scenes: List<PreparedSceneAsset>,
        masterPcm24kMono: ByteArray,
        aspectRatio: AspectRatio,
        prefer720p: Boolean,
        language: LanguageConfig,
        captionStyle: CaptionStyleConfig,
        watermark: WatermarkConfig,
        outputMp4File: File,
        onProgress: (Float, String) -> Unit
    ): File = withContext(Dispatchers.Default) {
        require(scenes.isNotEmpty()) { "Cannot render MP4 with 0 scenes" }
        outputMp4File.parentFile?.mkdirs()
        if (outputMp4File.exists()) outputMp4File.delete()

        onProgress(0.05f, "Encoding AAC voiceover audio track...")
        val resampled44k = AudioProcessor.resampleMono16BitPcm(
            input = masterPcm24kMono,
            srcRate = AudioProcessor.BASE_SAMPLE_RATE,
            dstRate = AudioProcessor.AAC_SAMPLE_RATE
        )
        val encodedAudio = encodePcmToAac(resampled44k, AudioProcessor.AAC_SAMPLE_RATE)

        val totalDurationMs = max(scenes.last().endMs, 1000L)
        val fps = 30
        val totalFrames = max(fps, ((totalDurationMs * fps) / 1000L).toInt())

        val (targetW, targetH) = aspectRatio.resolution(prefer720p)
        val (videoCodec, actualW, actualH) = configureVideoEncoder(targetW, targetH, aspectRatio, fps)

        val inputSurface = videoCodec.createInputSurface()
        videoCodec.start()

        val eglRenderer = EglBitmapRenderer(inputSurface, actualW, actualH)
        val muxer = MediaMuxer(outputMp4File.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

        val loadedScenes = mutableListOf<SceneTextureEntry>()
        var captionTexId = 0
        var watermarkTexId = 0
        val stripHeight = (actualH * 0.28f).toInt().coerceIn(180, 520)
        val captionBitmap = Bitmap.createBitmap(actualW, stripHeight, Bitmap.Config.ARGB_8888)
        var watermarkBitmap: Bitmap? = null
        var watermarkAspect = 1f

        try {
            onProgress(0.12f, "Uploading scene visuals to GPU renderer...")
            for (scene in scenes) {
                coroutineContext.ensureActive()
                val bmp = decodeScaledBitmap(scene.imagePath, actualW, actualH)
                val aspect = bmp.width.toFloat() / bmp.height.coerceAtLeast(1).toFloat()
                val texId = eglRenderer.createTextureFromBitmap(bmp)
                bmp.recycle()
                loadedScenes += SceneTextureEntry(scene, texId, aspect)
            }

            // Prepare blank caption texture
            captionTexId = eglRenderer.createTextureFromBitmap(captionBitmap)

            // Prepare optional watermark texture
            watermarkBitmap = buildWatermarkBitmap(watermark, language, actualW)
            if (watermarkBitmap != null) {
                watermarkAspect = watermarkBitmap.width.toFloat() / watermarkBitmap.height.coerceAtLeast(1).toFloat()
                watermarkTexId = eglRenderer.createTextureFromBitmap(watermarkBitmap)
            }

            val allCues = scenes.flatMap { it.cues }
            var lastCueSignature = ""
            var hasActiveCue = false

            var videoTrackIndex = -1
            var audioTrackIndex = -1
            var muxerStarted = false
            var audioCursor = 0
            val bufferInfo = MediaCodec.BufferInfo()

            fun flushAudioUpTo(limitPtsUs: Long) {
                if (!muxerStarted || audioTrackIndex < 0) return
                while (audioCursor < encodedAudio.samples.size) {
                    val sample = encodedAudio.samples[audioCursor]
                    if (sample.ptsUs > limitPtsUs) break
                    val buf = ByteBuffer.wrap(sample.bytes)
                    val info = MediaCodec.BufferInfo().apply {
                        set(0, sample.bytes.size, sample.ptsUs, sample.flags)
                    }
                    muxer.writeSampleData(audioTrackIndex, buf, info)
                    audioCursor++
                }
            }

            val renderJob = coroutineContext.job
            fun drainVideoEncoder(endOfStream: Boolean) {
                if (endOfStream) {
                    videoCodec.signalEndOfInputStream()
                }
                var eosTries = 0
                while (true) {
                    renderJob.ensureActive()
                    val outIndex = videoCodec.dequeueOutputBuffer(bufferInfo, if (endOfStream) 10_000L else 0L)
                    when {
                        outIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                            if (!endOfStream) break
                            eosTries++
                            if (eosTries > 300) break
                        }
                        outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            check(!muxerStarted) { "Video format changed after muxer started" }
                            videoTrackIndex = muxer.addTrack(videoCodec.outputFormat)
                            audioTrackIndex = muxer.addTrack(encodedAudio.format)
                            muxer.start()
                            muxerStarted = true
                        }
                        outIndex >= 0 -> {
                            eosTries = 0
                            val encodedData = videoCodec.getOutputBuffer(outIndex)
                            if (encodedData != null && bufferInfo.size > 0 &&
                                (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 &&
                                muxerStarted
                            ) {
                                encodedData.position(bufferInfo.offset)
                                encodedData.limit(bufferInfo.offset + bufferInfo.size)
                                flushAudioUpTo(bufferInfo.presentationTimeUs)
                                muxer.writeSampleData(videoTrackIndex, encodedData, bufferInfo)
                            }
                            videoCodec.releaseOutputBuffer(outIndex, false)
                            if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                break
                            }
                        }
                    }
                }
            }

            val crossfadeMs = 380L
            for (frameIdx in 0 until totalFrames) {
                coroutineContext.ensureActive()
                val timeMs = (frameIdx * 1000L) / fps
                val ptsNs = (frameIdx.toLong() * 1_000_000_000L) / fps

                val activeIdx = loadedScenes.indexOfLast { timeMs >= it.scene.startMs }.coerceAtLeast(0)
                val currentEntry = loadedScenes[activeIdx]

                eglRenderer.beginFrame()

                // Draw primary scene with Ken Burns zoom/pan
                val (zoom, panX, panY) = computeKenBurns(currentEntry.scene, timeMs)
                eglRenderer.drawFullscreenScene(
                    texId = currentEntry.texId,
                    imageAspect = currentEntry.aspect,
                    zoom = zoom,
                    panX = panX,
                    panY = panY,
                    alpha = 1f
                )

                // Draw smooth crossfade from previous scene during transition window
                if (activeIdx > 0) {
                    val elapsedInScene = timeMs - currentEntry.scene.startMs
                    if (elapsedInScene in 0 until crossfadeMs) {
                        val prevEntry = loadedScenes[activeIdx - 1]
                        val prevAlpha = 1f - (elapsedInScene.toFloat() / crossfadeMs.toFloat())
                        val (pZoom, pPanX, pPanY) = computeKenBurns(prevEntry.scene, timeMs)
                        eglRenderer.drawFullscreenScene(
                            texId = prevEntry.texId,
                            imageAspect = prevEntry.aspect,
                            zoom = pZoom,
                            panX = pPanX,
                            panY = pPanY,
                            alpha = prevAlpha
                        )
                    }
                }

                // Draw synchronized caption overlay (only re-rasterize when active cue/word changes)
                val activeCue = findActiveCue(allCues, timeMs)
                if (activeCue != null) {
                    val activeWord = if (captionStyle.wordByWordSync) {
                        captionRenderer.findActiveWord(activeCue, timeMs)
                    } else null
                    val sig = "${activeCue.startMs}:${activeWord?.startCharIndex ?: -1}"
                    if (sig != lastCueSignature) {
                        captionRenderer.renderCueToBitmap(
                            cue = activeCue,
                            currentTimeMs = timeMs,
                            style = captionStyle,
                            language = language,
                            videoWidth = actualW,
                            stripHeight = stripHeight,
                            targetBitmap = captionBitmap
                        )
                        eglRenderer.updateTextureBitmap(captionTexId, captionBitmap)
                        lastCueSignature = sig
                    }
                    hasActiveCue = true
                } else {
                    hasActiveCue = false
                }

                if (hasActiveCue) {
                    val heightNorm = stripHeight.toFloat() / actualH.toFloat()
                    val topNorm = when (captionStyle.position) {
                        CaptionPosition.TOP -> 0.08f
                        CaptionPosition.CENTER -> 0.5f - heightNorm * 0.5f
                        CaptionPosition.BOTTOM -> 0.87f - heightNorm
                    }
                    eglRenderer.drawNormalizedOverlay(
                        texId = captionTexId,
                        leftNorm = 0f,
                        topNorm = topNorm,
                        widthNorm = 1f,
                        heightNorm = heightNorm,
                        alpha = 1f
                    )
                }

                // Draw optional watermark
                if (watermarkTexId > 0 && watermark.mode != WatermarkMode.NONE) {
                    val wmWidthNorm = watermark.sizeFraction.coerceIn(0.08f, 0.36f)
                    val videoAspect = actualW.toFloat() / actualH.toFloat()
                    val wmHeightNorm = (wmWidthNorm * videoAspect) / watermarkAspect
                    val marginX = 0.04f
                    val marginY = 0.035f
                    val (leftN, topN) = when (watermark.position) {
                        WatermarkPosition.TOP_LEFT -> marginX to marginY
                        WatermarkPosition.TOP_RIGHT -> (1f - marginX - wmWidthNorm) to marginY
                        WatermarkPosition.BOTTOM_LEFT -> marginX to (1f - marginY - wmHeightNorm)
                        WatermarkPosition.BOTTOM_RIGHT -> (1f - marginX - wmWidthNorm) to (1f - marginY - wmHeightNorm)
                    }
                    eglRenderer.drawNormalizedOverlay(
                        texId = watermarkTexId,
                        leftNorm = leftN,
                        topNorm = topN,
                        widthNorm = wmWidthNorm,
                        heightNorm = wmHeightNorm,
                        alpha = watermark.opacity.coerceIn(0.1f, 1f)
                    )
                }

                eglRenderer.submitFrame(ptsNs)
                drainVideoEncoder(endOfStream = false)

                if (frameIdx % 10 == 0 || frameIdx == totalFrames - 1) {
                    val pct = 0.15f + 0.82f * ((frameIdx + 1).toFloat() / totalFrames.toFloat())
                    onProgress(pct, "Rendering frame ${frameIdx + 1}/$totalFrames (${actualW}x$actualH)")
                }
            }

            drainVideoEncoder(endOfStream = true)
            flushAudioUpTo(Long.MAX_VALUE)
            if (muxerStarted) {
                muxer.stop()
            }
            onProgress(1f, "MP4 render complete")
            outputMp4File
        } finally {
            loadedScenes.forEach { eglRenderer.deleteTexture(it.texId) }
            if (captionTexId > 0) eglRenderer.deleteTexture(captionTexId)
            if (watermarkTexId > 0) eglRenderer.deleteTexture(watermarkTexId)
            captionBitmap.recycle()
            watermarkBitmap?.recycle()
            eglRenderer.release()
            runCatching { videoCodec.stop() }
            runCatching { videoCodec.release() }
            runCatching { inputSurface.release() }
            runCatching { muxer.release() }
        }
    }

    private fun configureVideoEncoder(
        desiredW: Int,
        desiredH: Int,
        aspectRatio: AspectRatio,
        fps: Int
    ): Triple<MediaCodec, Int, Int> {
        val candidates = listOf(
            desiredW to desiredH,
            aspectRatio.width720 to aspectRatio.height720
        ).distinct()

        var lastError: Throwable? = null
        for ((w, h) in candidates) {
            val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            try {
                val bitrate = if (w >= 1080 && h >= 1080) 6_000_000 else 3_800_000
                val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h).apply {
                    setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                    setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
                    setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                    setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
                }
                codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                return Triple(codec, w, h)
            } catch (e: Throwable) {
                lastError = e
                runCatching { codec.release() }
            }
        }
        throw IllegalStateException("Unable to configure H.264 encoder", lastError)
    }

    private suspend fun encodePcmToAac(pcmBytes: ByteArray, sampleRate: Int): EncodedAudioTrack {
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, 1).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 128_000)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16_384)
        }
        codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        codec.start()

        val samples = mutableListOf<EncodedAudioSample>()
        var outputFormat: MediaFormat? = null
        val bufferInfo = MediaCodec.BufferInfo()
        var inputOffset = 0
        var totalSamplesFed = 0L
        var inputDone = false
        var outputDone = false

        try {
            while (!outputDone) {
                coroutineContext.ensureActive()
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(5_000L)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)!!
                        inBuf.clear()
                        if (inputOffset >= pcmBytes.size) {
                            val ptsUs = (totalSamplesFed * 1_000_000L) / sampleRate
                            codec.queueInputBuffer(inIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            val chunkSize = min(inBuf.capacity(), pcmBytes.size - inputOffset)
                            inBuf.put(pcmBytes, inputOffset, chunkSize)
                            val ptsUs = (totalSamplesFed * 1_000_000L) / sampleRate
                            codec.queueInputBuffer(inIdx, 0, chunkSize, ptsUs, 0)
                            inputOffset += chunkSize
                            totalSamplesFed += (chunkSize / 2)
                        }
                    }
                }

                val outIdx = codec.dequeueOutputBuffer(bufferInfo, 5_000L)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        outputFormat = codec.outputFormat
                    }
                    outIdx >= 0 -> {
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && bufferInfo.size > 0 &&
                            (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0
                        ) {
                            outBuf.position(bufferInfo.offset)
                            outBuf.limit(bufferInfo.offset + bufferInfo.size)
                            val copy = ByteArray(bufferInfo.size)
                            outBuf.get(copy)
                            samples += EncodedAudioSample(copy, bufferInfo.presentationTimeUs, bufferInfo.flags)
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                }
            }
        } finally {
            runCatching { codec.stop() }
            runCatching { codec.release() }
        }

        val finalFormat = outputFormat ?: error("AAC encoder failed to emit output format")
        return EncodedAudioTrack(finalFormat, samples)
    }

    private fun computeKenBurns(scene: PreparedSceneAsset, timeMs: Long): Triple<Float, Float, Float> {
        val dur = max(1L, scene.endMs - scene.startMs).toFloat()
        val rawT = ((timeMs - scene.startMs).toFloat() / dur).coerceIn(0f, 1f)
        // Smooth ease-in-out
        val t = rawT * rawT * (3f - 2f * rawT)
        return when (scene.cameraMotion) {
            CameraMotion.ZOOM_IN -> Triple(1.02f + 0.14f * t, 0f, 0f)
            CameraMotion.ZOOM_OUT -> Triple(1.16f - 0.14f * t, 0f, 0f)
            CameraMotion.PAN_LEFT -> Triple(1.14f, 0.05f - 0.10f * t, 0f)
            CameraMotion.PAN_RIGHT -> Triple(1.14f, -0.05f + 0.10f * t, 0f)
        }
    }

    private fun findActiveCue(cues: List<TimedCaptionCue>, timeMs: Long): TimedCaptionCue? =
        cues.firstOrNull { timeMs in it.startMs..it.endMs }

    private fun decodeScaledBitmap(path: String, reqWidth: Int, reqHeight: Int): Bitmap {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, opts)
        var inSample = 1
        val maxDim = max(reqWidth, reqHeight)
        while ((opts.outWidth / inSample) > maxDim * 2 || (opts.outHeight / inSample) > maxDim * 2) {
            inSample *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = inSample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = BitmapFactory.decodeFile(path, decodeOpts)
            ?: return Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply {
                eraseColor(Color.rgb(18, 24, 34))
            }

        val orientation = runCatching {
            android.media.ExifInterface(path).getAttributeInt(
                android.media.ExifInterface.TAG_ORIENTATION,
                android.media.ExifInterface.ORIENTATION_NORMAL
            )
        }.getOrDefault(android.media.ExifInterface.ORIENTATION_NORMAL)

        val degrees = when (orientation) {
            android.media.ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            android.media.ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            android.media.ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        if (degrees == 0f) return decoded

        val matrix = android.graphics.Matrix().apply { postRotate(degrees) }
        val rotated = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
        if (rotated !== decoded) decoded.recycle()
        return rotated
    }

    private fun buildWatermarkBitmap(
        config: WatermarkConfig,
        language: LanguageConfig,
        videoWidth: Int
    ): Bitmap? {
        return when (config.mode) {
            WatermarkMode.NONE -> null
            WatermarkMode.IMAGE -> {
                val path = config.imagePath ?: return null
                val file = File(path)
                if (!file.exists()) return null
                decodeScaledBitmap(path, 512, 512)
            }
            WatermarkMode.TEXT -> {
                val label = config.text.trim()
                if (label.isEmpty()) return null
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    textSize = (videoWidth * 0.036f).coerceIn(24f, 48f)
                    typeface = fontResolver.resolveTypeface(language, bold = true)
                    color = Color.WHITE
                }
                val textWidth = paint.measureText(label)
                val fm = paint.fontMetrics
                val padX = 24f
                val padY = 14f
                val w = (textWidth + padX * 2).toInt().coerceAtLeast(64)
                val h = ((fm.descent - fm.ascent) + padY * 2).toInt().coerceAtLeast(36)
                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bmp)
                val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.argb(145, 10, 14, 22)
                }
                canvas.drawRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), 16f, 16f, bgPaint)
                canvas.drawText(label, padX, padY - fm.ascent, paint)
                bmp
            }
        }
    }
}
