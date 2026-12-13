package com.framecraft.ai.ui.projects

import android.content.Intent
import android.net.Uri
import androidx.annotation.OptIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.framecraft.ai.domain.model.AspectRatio
import com.framecraft.ai.domain.model.CaptionPosition
import com.framecraft.ai.domain.model.SceneDetail
import com.framecraft.ai.render.ScriptFontResolver
import com.framecraft.ai.ui.components.StatusPill
import com.framecraft.ai.ui.components.StudioSectionCard
import com.framecraft.ai.ui.theme.ObsidianBg
import com.framecraft.ai.ui.theme.StudioBorder
import com.framecraft.ai.ui.theme.StudioCoral
import com.framecraft.ai.ui.theme.StudioCyan
import com.framecraft.ai.ui.theme.StudioEmerald
import com.framecraft.ai.ui.theme.StudioSurfaceElevated
import kotlinx.coroutines.launch
import java.io.File

@kotlin.OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ProjectDetailScreen(
    projectId: String,
    viewModel: ProjectsViewModel,
    onNavigateBack: () -> Unit
) {
    val detail by viewModel.observeProjectDetail(projectId).collectAsState(initial = null)
    val feedback by viewModel.detailFeedback.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    var showDeleteConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(feedback.snackbarMessage) {
        feedback.snackbarMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearSnackbar()
        }
    }

    Scaffold(
        containerColor = ObsidianBg,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = ObsidianBg),
                title = { Text("Project Studio", maxLines = 1) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    detail?.let { proj ->
                        IconButton(onClick = {
                            val file = proj.videoPath?.let { File(it) }
                            if (file != null && file.exists()) {
                                val uri = FileProvider.getUriForFile(
                                    context,
                                    "${context.packageName}.fileprovider",
                                    file
                                )
                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "video/mp4"
                                    putExtra(Intent.EXTRA_STREAM, uri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(Intent.createChooser(shareIntent, "Share MP4"))
                            }
                        }) {
                            Icon(Icons.Rounded.Share, contentDescription = "Share MP4")
                        }
                        IconButton(onClick = { showDeleteConfirm = true }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete", tint = StudioCoral)
                        }
                    }
                }
            )
        }
    ) { padding ->
        val project = detail
        if (project == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center
            ) {
                Text("Loading project...")
            }
            return@Scaffold
        }

        val fontResolver = remember { ScriptFontResolver(context) }
        val composeFontFamily = remember(project.language.code, project.language.scriptType) {
            fontResolver.resolveComposeFontFamily(project.language, bold = false)
        }
        val textDir = if (project.language.isRtl) TextDirection.Rtl else TextDirection.Ltr

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
            contentPadding = PaddingValues(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Media3 ExoPlayer Video Preview
            item {
                val videoFile = project.videoPath?.let { File(it) }
                if (videoFile != null && videoFile.exists()) {
                    Media3VideoPlayerCard(
                        videoFile = videoFile,
                        aspectRatio = project.aspectRatio,
                        rerenderKey = feedback.isRerendering
                    )
                }
            }

            // Export Actions
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = { viewModel.exportVideoToGallery(project) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Save MP4")
                    }
                    OutlinedButton(
                        onClick = { viewModel.exportThumbnailToGallery(project) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Save 16:9 Thumb")
                    }
                }
            }

            // Offline Re-render Quick Caption Position Tweak
            item {
                StudioSectionCard(
                    title = "Offline Re-Render (Zero API Cost)",
                    subtitle = "Reposition captions and re-encode MP4 + thumbnail locally",
                    icon = Icons.Rounded.Refresh
                ) {
                    var selectedPos by remember(project.captionStyle.position) {
                        mutableStateOf(project.captionStyle.position)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CaptionPosition.entries.forEach { pos ->
                            FilterChip(
                                selected = selectedPos == pos,
                                onClick = { selectedPos = pos },
                                label = { Text(pos.label) }
                            )
                        }
                    }
                    if (feedback.isRerendering) {
                        LinearProgressIndicator(
                            progress = { feedback.rerenderProgress },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            text = feedback.rerenderStatus,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        OutlinedButton(
                            onClick = {
                                viewModel.rerenderProjectOffline(
                                    projectId = project.id,
                                    captionStyle = project.captionStyle.copy(position = selectedPos),
                                    watermark = project.watermark
                                )
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Re-Render MP4 Locally")
                        }
                    }
                }
            }

            // 16:9 Thumbnail Preview
            item {
                val thumbFile = project.thumbnailPath?.let { File(it) }
                if (thumbFile != null && thumbFile.exists()) {
                    StudioSectionCard(
                        title = "Generated 16:9 Thumbnail",
                        subtitle = project.thumbnailHeadline
                    ) {
                        AsyncImage(
                            model = thumbFile,
                            contentDescription = "16:9 Thumbnail",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(16f / 9f)
                                .clip(RoundedCornerShape(12.dp))
                        )
                    }
                }
            }

            // SEO Title, Description & Hashtags
            item {
                StudioSectionCard(
                    title = "SEO Package (${project.language.displayLabel})",
                    trailing = {
                        IconButton(onClick = {
                            val combined = buildString {
                                appendLine(project.seoTitle)
                                appendLine()
                                appendLine(project.seoDescription)
                                appendLine()
                                append(project.hashtags.joinToString(" "))
                            }
                            clipboard.setText(AnnotatedString(combined))
                            scope.launch { snackbarHostState.showSnackbar("Copied full SEO metadata") }
                        }) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy all SEO")
                        }
                    }
                ) {
                    Text("Title", style = MaterialTheme.typography.labelMedium, color = StudioCyan)
                    Text(
                        text = project.seoTitle,
                        style = TextStyle(
                            fontFamily = composeFontFamily,
                            fontSize = MaterialTheme.typography.titleMedium.fontSize,
                            fontWeight = FontWeight.Bold,
                            textDirection = textDir,
                            color = MaterialTheme.colorScheme.onSurface
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Text("Hook", style = MaterialTheme.typography.labelMedium, color = StudioCyan)
                    Text(
                        text = project.hook,
                        style = TextStyle(
                            fontFamily = composeFontFamily,
                            fontSize = MaterialTheme.typography.bodyMedium.fontSize,
                            textDirection = textDir,
                            color = MaterialTheme.colorScheme.onSurface
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Text("Description", style = MaterialTheme.typography.labelMedium, color = StudioCyan)
                    Text(
                        text = project.seoDescription,
                        style = TextStyle(
                            fontFamily = composeFontFamily,
                            fontSize = MaterialTheme.typography.bodyMedium.fontSize,
                            textDirection = textDir,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        project.hashtags.forEach { tag ->
                            StatusPill(text = tag, color = StudioEmerald)
                        }
                    }
                }
            }

            // Scene-by-scene Script & Visual Sources
            item {
                Text(
                    text = "Scene Timeline (${project.scenes.size} Scenes)",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            items(project.scenes, key = { it.id }) { scene ->
                SceneBreakdownCard(
                    scene = scene,
                    fontFamily = composeFontFamily,
                    textDirection = textDir
                )
            }
        }
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete Project?") },
            text = { Text("Remove this project and all local MP4/audio/image files?") },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = StudioCoral),
                    onClick = {
                        showDeleteConfirm = false
                        viewModel.deleteProject(projectId, onDeleted = onNavigateBack)
                    }
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel") }
            }
        )
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun Media3VideoPlayerCard(
    videoFile: File,
    aspectRatio: AspectRatio,
    rerenderKey: Boolean
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val exoPlayer = remember(videoFile.absolutePath, rerenderKey) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(Uri.fromFile(videoFile)))
            prepare()
        }
    }

    DisposableEffect(lifecycleOwner, exoPlayer) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                exoPlayer.pause()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            exoPlayer.release()
        }
    }

    val boxRatio = if (aspectRatio == AspectRatio.PORTRAIT_9_16) 9f / 14f else 16f / 9f
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color.Black),
        contentAlignment = Alignment.Center
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = exoPlayer
                    useController = true
                }
            },
            update = { view ->
                view.player = exoPlayer
            },
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(boxRatio)
        )
    }
}

@Composable
private fun SceneBreakdownCard(
    scene: SceneDetail,
    fontFamily: androidx.compose.ui.text.font.FontFamily,
    textDirection: TextDirection
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = StudioSurfaceElevated,
        border = BorderStroke(1.dp, StudioBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            val imgFile = scene.imagePath?.let { File(it) }
            if (imgFile != null && imgFile.exists()) {
                AsyncImage(
                    model = imgFile,
                    contentDescription = "Scene ${scene.sceneNumber}",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(84.dp)
                        .clip(RoundedCornerShape(10.dp))
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Scene ${scene.sceneNumber} (${"%.1f".format(scene.startMs / 1000f)}s–${"%.1f".format(scene.endMs / 1000f)}s)",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    StatusPill(text = scene.imageSource.label, color = StudioCyan)
                }

                Text(
                    text = scene.narration,
                    style = TextStyle(
                        fontFamily = fontFamily,
                        fontSize = MaterialTheme.typography.bodyMedium.fontSize,
                        textDirection = textDirection,
                        color = MaterialTheme.colorScheme.onSurface
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    text = "Prompt: ${scene.imagePrompt}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2
                )
            }
        }
    }
}
