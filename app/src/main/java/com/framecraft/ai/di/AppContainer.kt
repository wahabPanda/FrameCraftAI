package com.framecraft.ai.di

import android.content.Context
import com.framecraft.ai.data.local.db.FrameCraftDatabase
import com.framecraft.ai.data.local.storage.MediaStoreExporter
import com.framecraft.ai.data.local.storage.ProjectFileManager
import com.framecraft.ai.data.local.vault.ApiVaultStore
import com.framecraft.ai.data.remote.CloudflareFluxService
import com.framecraft.ai.data.remote.FailoverClient
import com.framecraft.ai.data.remote.GeminiService
import com.framecraft.ai.data.remote.StockFallbackImageService
import com.framecraft.ai.pipeline.VideoAutomationOrchestrator
import com.framecraft.ai.render.CaptionCanvasRenderer
import com.framecraft.ai.render.Mp4VideoRenderer
import com.framecraft.ai.render.ScriptFontResolver
import com.framecraft.ai.render.ThumbnailGenerator

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val database = FrameCraftDatabase.create(appContext)
    val projectDao = database.projectDao()

    val vaultStore = ApiVaultStore(appContext)
    val fileManager = ProjectFileManager(appContext)
    val mediaStoreExporter = MediaStoreExporter(appContext)

    val failoverClient = FailoverClient(vaultStore)
    val geminiService = GeminiService(appContext)
    val cloudflareFluxService = CloudflareFluxService()
    val stockFallbackService = StockFallbackImageService()

    val fontResolver = ScriptFontResolver(appContext)
    val captionCanvasRenderer = CaptionCanvasRenderer(fontResolver)
    val mp4VideoRenderer = Mp4VideoRenderer(captionCanvasRenderer, fontResolver)
    val thumbnailGenerator = ThumbnailGenerator(fontResolver)

    val orchestrator = VideoAutomationOrchestrator(
        vaultStore = vaultStore,
        failoverClient = failoverClient,
        geminiService = geminiService,
        cloudflareFluxService = cloudflareFluxService,
        stockFallbackService = stockFallbackService,
        fileManager = fileManager,
        projectDao = projectDao,
        mp4VideoRenderer = mp4VideoRenderer,
        thumbnailGenerator = thumbnailGenerator
    )
}
