package com.framecraft.ai.pipeline

import com.framecraft.ai.data.local.db.ProjectDao
import com.framecraft.ai.data.local.db.ProjectEntity
import com.framecraft.ai.data.local.db.SceneEntity
import com.framecraft.ai.data.local.db.toDetail
import com.framecraft.ai.data.local.storage.ProjectFileManager
import com.framecraft.ai.data.local.vault.ApiVaultStore
import com.framecraft.ai.data.remote.CloudflareFluxService
import com.framecraft.ai.data.remote.FailoverClient
import com.framecraft.ai.data.remote.GeminiService
import com.framecraft.ai.data.remote.StockFallbackImageService
import com.framecraft.ai.domain.model.CameraMotion
import com.framecraft.ai.domain.model.CaptionStyleConfig
import com.framecraft.ai.domain.model.ImageSourceType
import com.framecraft.ai.domain.model.PipelineProgressState
import com.framecraft.ai.domain.model.PipelineStage
import com.framecraft.ai.domain.model.PreparedSceneAsset
import com.framecraft.ai.domain.model.ProjectStatus
import com.framecraft.ai.domain.model.VideoGenerationRequest
import com.framecraft.ai.domain.model.WatermarkConfig
import com.framecraft.ai.render.Mp4VideoRenderer
import com.framecraft.ai.render.ThumbnailGenerator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import kotlin.coroutines.coroutineContext

class VideoAutomationOrchestrator(
    private val vaultStore: ApiVaultStore,
    private val failoverClient: FailoverClient,
    private val geminiService: GeminiService,
    private val cloudflareFluxService: CloudflareFluxService,
    private val stockFallbackService: StockFallbackImageService,
    private val fileManager: ProjectFileManager,
    private val projectDao: ProjectDao,
    private val mp4VideoRenderer: Mp4VideoRenderer,
    private val thumbnailGenerator: ThumbnailGenerator
) {

    suspend fun runFullPipeline(
        request: VideoGenerationRequest,
        onStateUpdate: (PipelineProgressState) -> Unit
    ): String = withContext(Dispatchers.IO) {
        val projectId = UUID.randomUUID().toString()
        val paths = fileManager.createProjectWorkspace(projectId)
        val logs = mutableListOf<String>()
        var currentState = PipelineProgressState(
            isRunning = true,
            stage = PipelineStage.SCRIPTING,
            progress = 0.04f,
            statusDetail = "Contacting Gemini for ${request.language.displayLabel} script & SEO..."
        )

        fun emit(
            stage: PipelineStage = currentState.stage,
            progress: Float = currentState.progress,
            detail: String = currentState.statusDetail,
            credInfo: String = currentState.activeCredentialInfo,
            newLog: String? = null,
            isRunning: Boolean = true,
            errorMessage: String? = null,
            completedId: String? = null
        ) {
            if (!newLog.isNullOrBlank()) {
                logs += newLog
                if (logs.size > 60) logs.removeAt(0)
            }
            currentState = PipelineProgressState(
                isRunning = isRunning,
                stage = stage,
                progress = progress.coerceIn(0f, 1f),
                statusDetail = detail,
                activeCredentialInfo = credInfo,
                logs = logs.toList(),
                errorMessage = errorMessage,
                completedProjectId = completedId
            )
            onStateUpdate(currentState)
        }

        emit(newLog = "Starting pipeline [${request.language.displayLabel} | ${request.aspectRatio.label} | ${request.voiceName}]")

        try {
            // 1. Script, Scene Plan & SEO (Gemini)
            coroutineContext.ensureActive()
            val blueprint = failoverClient.executeWithGemini(
                onLog = { msg -> emit(newLog = msg) },
                onActiveCredential = { cred -> emit(credInfo = cred) }
            ) { cred ->
                geminiService.generateVideoBlueprint(
                    apiKey = cred.apiKey,
                    niche = request.niche,
                    topicPrompt = request.topicPrompt,
                    visualStyle = request.visualStyle,
                    language = request.language,
                    targetDurationSeconds = request.targetDurationSeconds,
                    aspectRatio = request.aspectRatio
                )
            }
            emit(
                stage = PipelineStage.VOICEOVER,
                progress = 0.18f,
                detail = "Blueprint ready: ${blueprint.scenes.size} scenes. Generating voiceover...",
                newLog = "Script generated: '${blueprint.seoTitle}' (${blueprint.scenes.size} scenes)"
            )

            // 2. Scene-by-scene Voiceover (Gemini TTS + optional Device TTS fallback)
            val settings = vaultStore.settings.value
            val scenePcmClips = mutableListOf<ByteArray>()
            val sceneTimings = mutableListOf<Triple<Long, Long, Pair<Long, Long>>>() // start, end, speechOffsets
            var runningTimelineMs = 0L

            blueprint.scenes.forEachIndexed { idx, sceneBp ->
                coroutineContext.ensureActive()
                val frac = 0.18f + 0.27f * ((idx + 1).toFloat() / blueprint.scenes.size)
                emit(
                    stage = PipelineStage.VOICEOVER,
                    progress = frac,
                    detail = "Synthesizing scene ${idx + 1}/${blueprint.scenes.size} (${request.voiceName})..."
                )

                val ttsResult = try {
                    failoverClient.executeWithGemini(
                        onLog = { msg -> emit(newLog = msg) },
                        onActiveCredential = { cred -> emit(credInfo = cred) }
                    ) { cred ->
                        geminiService.generateTtsPcm(
                            apiKey = cred.apiKey,
                            narrationText = sceneBp.narration,
                            voiceName = request.voiceName,
                            language = request.language
                        )
                    }
                } catch (e: Throwable) {
                    if (e is CancellationException) throw e
                    if (settings.useDeviceTtsFallbackOnQuota) {
                        emit(newLog = "Gemini TTS exhausted on scene ${idx + 1}; falling back to Android on-device TTS.")
                        geminiService.synthesizeDeviceTtsFallback(sceneBp.narration, request.language)
                    } else {
                        throw e
                    }
                }

                val analyzed = AudioProcessor.trimAndAnalyzeSpeech(ttsResult.pcm24kMono)
                scenePcmClips += analyzed.pcm24kMono
                paths.sceneAudioPcmFile(sceneBp.sceneNumber).writeBytes(analyzed.pcm24kMono)

                val sceneStart = runningTimelineMs
                val sceneEnd = sceneStart + analyzed.durationMs
                runningTimelineMs = sceneEnd
                sceneTimings += Triple(
                    sceneStart,
                    sceneEnd,
                    analyzed.speechStartOffsetMs to analyzed.speechEndOffsetMs
                )
            }

            val masterPcm24kMono = AudioProcessor.writeMasterWav(scenePcmClips, paths.masterWavFile)
            emit(
                stage = PipelineStage.VISUALS,
                progress = 0.46f,
                detail = "Voiceover synthesized (${runningTimelineMs / 1000.0}s). Generating scene visuals...",
                newLog = "Voiceover master WAV saved (${runningTimelineMs}ms)"
            )

            // 3. Scene Visuals (Cloudflare Flux-1-Schnell + Stock/Procedural Fallback)
            val preparedScenes = mutableListOf<PreparedSceneAsset>()
            val estimatedNeurons = (settings.fluxSteps.coerceIn(1, 8) * 16)

            blueprint.scenes.forEachIndexed { idx, sceneBp ->
                coroutineContext.ensureActive()
                val outFile = paths.sceneImageFile(sceneBp.sceneNumber)
                val frac = 0.46f + 0.25f * ((idx + 1).toFloat() / blueprint.scenes.size)
                emit(
                    stage = PipelineStage.VISUALS,
                    progress = frac,
                    detail = "Generating visual ${idx + 1}/${blueprint.scenes.size}..."
                )

                val sourceType = generateVisualWithFallback(
                    prompt = sceneBp.imagePrompt,
                    visualStyle = request.visualStyle,
                    steps = settings.fluxSteps,
                    useFallback = settings.useStockFallbackOnCfFailure,
                    estimatedNeurons = estimatedNeurons,
                    seed = idx + 1,
                    outputFile = outFile,
                    onLog = { msg -> emit(newLog = msg) },
                    onActiveCredential = { cred -> emit(credInfo = cred) }
                )

                val (sStart, sEnd, speechOffsets) = sceneTimings[idx]
                val cues = CaptionTimingEngine.buildSceneCues(
                    narration = sceneBp.narration,
                    captionPhrases = sceneBp.captionPhrases,
                    language = request.language,
                    sceneStartMs = sStart,
                    sceneEndMs = sEnd,
                    speechStartOffsetMs = speechOffsets.first,
                    speechEndOffsetMs = speechOffsets.second
                )
                val motion = runCatching { CameraMotion.valueOf(sceneBp.cameraMotion) }
                    .getOrDefault(CameraMotion.entries[idx % CameraMotion.entries.size])

                preparedScenes += PreparedSceneAsset(
                    sceneIndex = sceneBp.sceneNumber,
                    narration = sceneBp.narration,
                    imagePrompt = sceneBp.imagePrompt,
                    imagePath = outFile.absolutePath,
                    imageSource = sourceType,
                    cameraMotion = motion,
                    startMs = sStart,
                    endMs = sEnd,
                    cues = cues
                )
            }

            // Generate 16:9 thumbnail base visual
            emit(
                stage = PipelineStage.VISUALS,
                progress = 0.72f,
                detail = "Generating 16:9 thumbnail artwork..."
            )
            val thumbSourceType = generateVisualWithFallback(
                prompt = blueprint.thumbnailPrompt,
                visualStyle = request.visualStyle,
                steps = settings.fluxSteps,
                useFallback = true,
                estimatedNeurons = estimatedNeurons,
                seed = 999,
                outputFile = paths.thumbnailRawFile,
                onLog = { msg -> emit(newLog = msg) },
                onActiveCredential = { cred -> emit(credInfo = cred) }
            )
            emit(newLog = "Thumbnail art acquired via ${thumbSourceType.label}")

            // 4. On-device MP4 Video Rendering (MediaCodec + EGL + Multi-language Captions)
            emit(
                stage = PipelineStage.RENDERING_VIDEO,
                progress = 0.74f,
                detail = "Encoding MP4 video on device...",
                credInfo = "On-Device Hardware Encoder"
            )
            val mp4File = mp4VideoRenderer.renderVideo(
                scenes = preparedScenes,
                masterPcm24kMono = masterPcm24kMono,
                aspectRatio = request.aspectRatio,
                prefer720p = settings.prefer720pRender,
                language = request.language,
                captionStyle = request.captionStyle,
                watermark = request.watermark,
                outputMp4File = paths.outputMp4File
            ) { renderPct, msg ->
                emit(
                    stage = PipelineStage.RENDERING_VIDEO,
                    progress = 0.74f + renderPct * 0.20f,
                    detail = msg
                )
            }

            // 5. Render 16:9 Thumbnail
            emit(
                stage = PipelineStage.RENDERING_THUMBNAIL,
                progress = 0.95f,
                detail = "Compositing 16:9 thumbnail with ${request.language.displayLabel} headline..."
            )
            val thumbFile = thumbnailGenerator.generate16x9Thumbnail(
                sourceImageFile = paths.thumbnailRawFile,
                headlineText = blueprint.thumbnailHeadline,
                language = request.language,
                watermark = request.watermark,
                outputFile = paths.thumbnailFinalFile
            )

            // 6. Persist to Room DB
            emit(
                stage = PipelineStage.SAVING,
                progress = 0.98f,
                detail = "Saving project & SEO metadata to local database..."
            )
            val projectEntity = ProjectEntity(
                id = projectId,
                niche = request.niche,
                topicPrompt = request.topicPrompt,
                hook = blueprint.hook,
                seoTitle = blueprint.seoTitle,
                seoDescription = blueprint.seoDescription,
                hashtags = blueprint.hashtags,
                thumbnailHeadline = blueprint.thumbnailHeadline,
                language = request.language,
                visualStyleName = request.visualStyle.name,
                aspectRatioName = request.aspectRatio.name,
                voiceName = request.voiceName,
                captionStyle = request.captionStyle,
                watermark = request.watermark,
                durationMs = runningTimelineMs,
                videoPath = mp4File.absolutePath,
                audioPath = paths.masterWavFile.absolutePath,
                thumbnailPath = thumbFile.absolutePath,
                statusName = ProjectStatus.READY.name,
                sceneCount = preparedScenes.size,
                createdAtEpochMs = System.currentTimeMillis()
            )
            val sceneEntities = preparedScenes.map { s ->
                SceneEntity(
                    id = "${projectId}_s${s.sceneIndex}",
                    projectId = projectId,
                    sceneNumber = s.sceneNumberOrIndex(),
                    narration = s.narration,
                    imagePrompt = s.imagePrompt,
                    imagePath = s.imagePath,
                    imageSourceName = s.imageSource.name,
                    cameraMotionName = s.cameraMotion.name,
                    startMs = s.startMs,
                    endMs = s.endMs,
                    cues = s.cues
                )
            }
            projectDao.saveProjectWithScenes(projectEntity, sceneEntities)

            emit(
                stage = PipelineStage.COMPLETED,
                progress = 1f,
                detail = "Video & 16:9 thumbnail saved locally!",
                newLog = "Completed project $projectId (${mp4File.length() / 1024} KB MP4)",
                isRunning = false,
                completedId = projectId
            )
            projectId
        } catch (ce: CancellationException) {
            fileManager.deleteProjectFiles(projectId)
            emit(
                stage = PipelineStage.CANCELLED,
                progress = 0f,
                detail = "Generation cancelled by user",
                newLog = "Pipeline cancelled and temporary files cleaned up.",
                isRunning = false
            )
            throw ce
        } catch (e: Throwable) {
            fileManager.deleteProjectFiles(projectId)
            emit(
                stage = PipelineStage.FAILED,
                progress = currentState.progress,
                detail = "Pipeline error",
                newLog = "Error: ${e.message}",
                isRunning = false,
                errorMessage = e.message ?: "Unexpected pipeline error"
            )
            throw e
        }
    }

    suspend fun rerenderProject(
        projectId: String,
        captionStyle: CaptionStyleConfig,
        watermark: WatermarkConfig,
        onProgress: (Float, String) -> Unit
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val withScenes = projectDao.getProjectWithScenes(projectId)
                ?: error("Project not found")
            val detail = withScenes.toDetail()
            val paths = fileManager.getProjectPaths(projectId)
            val audioFile = detail.audioPath?.let { File(it) } ?: paths.masterWavFile
            require(audioFile.exists()) { "Saved project audio WAV is missing" }

            val masterPcm = AudioProcessor.readWavAs24kMonoPcm(audioFile).pcm24kMono
            val preparedScenes = detail.scenes.map { s ->
                PreparedSceneAsset(
                    sceneIndex = s.sceneNumber,
                    narration = s.narration,
                    imagePrompt = s.imagePrompt,
                    imagePath = s.imagePath.orEmpty(),
                    imageSource = s.imageSource,
                    cameraMotion = s.cameraMotion,
                    startMs = s.startMs,
                    endMs = s.endMs,
                    cues = s.cues
                )
            }

            val prefer720p = vaultStore.settings.value.prefer720pRender
            val mp4 = mp4VideoRenderer.renderVideo(
                scenes = preparedScenes,
                masterPcm24kMono = masterPcm,
                aspectRatio = detail.aspectRatio,
                prefer720p = prefer720p,
                language = detail.language,
                captionStyle = captionStyle,
                watermark = watermark,
                outputMp4File = paths.outputMp4File,
                onProgress = onProgress
            )

            val rawThumb = if (paths.thumbnailRawFile.exists()) {
                paths.thumbnailRawFile
            } else {
                File(preparedScenes.first().imagePath)
            }
            val thumb = thumbnailGenerator.generate16x9Thumbnail(
                sourceImageFile = rawThumb,
                headlineText = detail.thumbnailHeadline,
                language = detail.language,
                watermark = watermark,
                outputFile = paths.thumbnailFinalFile
            )

            projectDao.updateRenderedArtifacts(
                projectId = projectId,
                videoPath = mp4.absolutePath,
                thumbnailPath = thumb.absolutePath,
                captionStyle = captionStyle,
                watermark = watermark,
                statusName = ProjectStatus.READY.name
            )
        }
    }

    private suspend fun generateVisualWithFallback(
        prompt: String,
        visualStyle: com.framecraft.ai.domain.model.VisualStyle,
        steps: Int,
        useFallback: Boolean,
        estimatedNeurons: Int,
        seed: Int,
        outputFile: File,
        onLog: (String) -> Unit,
        onActiveCredential: (String) -> Unit
    ): ImageSourceType {
        val cfAccounts = vaultStore.cloudflareAccounts.value
        if (cfAccounts.isNotEmpty()) {
            try {
                failoverClient.executeWithCloudflare(
                    estimatedNeuronsPerCall = estimatedNeurons,
                    onLog = onLog,
                    onActiveCredential = onActiveCredential
                ) { cred ->
                    cloudflareFluxService.generateFluxImage(
                        accountId = cred.accountId,
                        apiToken = cred.apiToken,
                        prompt = prompt,
                        steps = steps,
                        outputFile = outputFile
                    )
                }
                return ImageSourceType.CLOUDFLARE_FLUX
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Throwable) {
                if (!useFallback) throw e
                onLog("Cloudflare Flux unavailable (${e.message?.take(70)}). Switching to fallback visual...")
            }
        } else {
            if (!useFallback) {
                error("No Cloudflare accounts configured in API Vault and fallback is disabled.")
            }
            onLog("No Cloudflare accounts in Vault — using stock/procedural fallback visual.")
        }

        return stockFallbackService.acquireFallbackVisual(
            prompt = prompt,
            visualStyle = visualStyle,
            sceneSeed = seed,
            outputFile = outputFile
        )
    }

    private fun PreparedSceneAsset.sceneNumberOrIndex(): Int = sceneIndex
}
