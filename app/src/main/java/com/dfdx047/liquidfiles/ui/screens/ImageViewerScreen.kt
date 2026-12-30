// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.dfdx047.liquidfiles.data.backend.BackendEntry
import com.dfdx047.liquidfiles.data.backend.BackendMode
import com.dfdx047.liquidfiles.data.backend.BackendRouter
import com.dfdx047.liquidfiles.data.formatSize
import com.dfdx047.liquidfiles.ui.components.GlassIconButton
import com.dfdx047.liquidfiles.ui.components.liquidGlass
import com.dfdx047.liquidfiles.ui.i18n.s
import com.dfdx047.liquidfiles.ui.theme.TextPrimary
import com.dfdx047.liquidfiles.ui.theme.TextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Visualizador de imagens em tela cheia com Coil 3, pinch-to-zoom, pan,
 * duplo toque e navegação por deslize (`HorizontalPager`) entre todas as
 * imagens da pasta atual.
 */
@Composable
fun ImageViewerScreen(
    images: List<BackendEntry>,
    initialIndex: Int,
    onClose: () -> Unit,
    onShare: (BackendEntry) -> Unit,
    backendMode: BackendMode = BackendMode.LOCAL,
    safRootId: String? = null,
) {
    BackHandler(onBack = onClose)

    if (images.isEmpty()) {
        LaunchedEffect(Unit) { onClose() }
        Box(Modifier.fillMaxSize().background(Color.Black))
        return
    }

    val safeInitial = initialIndex.coerceIn(0, images.lastIndex)
    val pagerState = rememberPagerState(
        initialPage = safeInitial,
        pageCount = { images.size },
    )
    var controlsVisible by remember { mutableStateOf(true) }
    var isZoomed by remember { mutableStateOf(false) }

    LaunchedEffect(pagerState.currentPage) {
        isZoomed = false
    }

    val currentEntry = images.getOrElse(pagerState.currentPage) { images[safeInitial] }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = !isZoomed,
            modifier = Modifier.fillMaxSize(),
        ) { page ->
            val entry = images[page]
            ZoomableImagePage(
                entry = entry,
                backendMode = backendMode,
                safRootId = safRootId,
                isCurrentPage = page == pagerState.currentPage,
                onTap = { controlsVisible = !controlsVisible },
                onZoomChanged = { zoomed ->
                    if (page == pagerState.currentPage) {
                        isZoomed = zoomed
                    }
                },
            )
        }

        // ---------------------------------------------------- barra superior flutuante
        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn() + slideInVertically { -it },
            exit = fadeOut() + slideOutVertically { -it },
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .displayCutoutPadding()
                    .padding(horizontal = 14.dp, vertical = 10.dp)
                    .liquidGlass(RoundedCornerShape(22.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                GlassIconButton(
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = s("Voltar", "Back", "Volver"),
                    onClick = onClose,
                    size = 40.dp,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = currentEntry.name,
                        color = TextPrimary,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${pagerState.currentPage + 1} / ${images.size}",
                        color = TextSecondary,
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
                GlassIconButton(
                    icon = Icons.Rounded.Share,
                    contentDescription = s("Compartilhar", "Share", "Compartir"),
                    onClick = { onShare(currentEntry) },
                    size = 40.dp,
                )
            }
        }

        // ---------------------------------------------------- barra inferior discreta
        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn() + slideInVertically { it },
            exit = fadeOut() + slideOutVertically { it },
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 12.dp)
                    .liquidGlass(RoundedCornerShape(18.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                Text(
                    text = formatSize(currentEntry.size),
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = currentEntry.path,
                    color = TextSecondary,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private data class ResolvedImage(
    val file: File?,
    val isTempCopy: Boolean,
    val loading: Boolean,
)

@Composable
private fun ZoomableImagePage(
    entry: BackendEntry,
    backendMode: BackendMode,
    safRootId: String?,
    isCurrentPage: Boolean,
    onTap: () -> Unit,
    onZoomChanged: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val resolved by produceState(
        initialValue = ResolvedImage(file = null, isTempCopy = false, loading = true),
        entry.path,
        backendMode,
        safRootId,
    ) {
        val loaded = withContext(Dispatchers.IO) {
            val direct = File(entry.path)
            val canReadDirect = direct.isFile && (
                backendMode == BackendMode.LOCAL ||
                    ((backendMode == BackendMode.ROOT || backendMode == BackendMode.SHIZUKU) &&
                        entry.path.startsWith("/storage/") && direct.canRead())
                )
            if (canReadDirect) {
                return@withContext ResolvedImage(file = direct, isTempCopy = false, loading = false)
            }
            val backend = BackendRouter(context.applicationContext).backendFor(backendMode, safRootId)
                ?: return@withContext ResolvedImage(file = null, isTempCopy = false, loading = false)
            try {
                val input = backend.openInputStream(entry.path)
                    ?: return@withContext ResolvedImage(file = null, isTempCopy = false, loading = false)
                val cacheDir = File(context.cacheDir, "image_viewer_cache").apply { mkdirs() }
                val safeName = entry.name.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(100)
                val tmp = File(cacheDir, "${System.nanoTime()}_$safeName")
                val copied = runCatching {
                    input.use { i -> tmp.outputStream().use { o -> i.copyTo(o, 64 * 1024) } }
                }.isSuccess
                if (copied) {
                    ResolvedImage(file = tmp, isTempCopy = true, loading = false)
                } else {
                    runCatching { tmp.delete() }
                    ResolvedImage(file = null, isTempCopy = false, loading = false)
                }
            } finally {
                backend.close()
            }
        }
        value = loaded
    }

    DisposableEffect(resolved.file, resolved.isTempCopy) {
        val tempFile = if (resolved.isTempCopy) resolved.file else null
        onDispose {
            runCatching { tempFile?.delete() }
        }
    }

    var scale by remember(entry.path) { mutableFloatStateOf(1f) }
    var offset by remember(entry.path) { mutableStateOf(Offset.Zero) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    var loadError by remember(entry.path) { mutableStateOf(false) }

    LaunchedEffect(isCurrentPage) {
        if (!isCurrentPage && (scale != 1f || offset != Offset.Zero)) {
            scale = 1f
            offset = Offset.Zero
        }
    }

    LaunchedEffect(scale, isCurrentPage) {
        if (isCurrentPage) {
            onZoomChanged(scale > 1.01f)
        }
    }

    fun clampOffset(raw: Offset, currentScale: Float): Offset {
        if (currentScale <= 1f || containerSize == IntSize.Zero) return Offset.Zero
        val maxX = containerSize.width * (currentScale - 1f) / 2f
        val maxY = containerSize.height * (currentScale - 1f) / 2f
        return Offset(
            x = raw.x.coerceIn(-maxX, maxX),
            y = raw.y.coerceIn(-maxY, maxY),
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { containerSize = it }
            .pointerInput(entry.path) {
                detectTapGestures(
                    onTap = { onTap() },
                    onDoubleTap = {
                        if (scale > 1.01f) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            scale = 2.5f
                        }
                    },
                )
            }
            .pointerInput(entry.path) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val pressedCount = event.changes.count { it.pressed }
                        val zoomChange = event.calculateZoom()
                        val panChange = event.calculatePan()

                        if (pressedCount > 1) {
                            onZoomChanged(true)
                        }
                        if (pressedCount > 1 || (scale > 1.01f && panChange.getDistance() > 2f)) {
                            val nextScale = (scale * zoomChange).coerceIn(1f, 5f)
                            scale = nextScale
                            onZoomChanged(nextScale > 1.01f)
                            offset = if (nextScale <= 1.01f) {
                                Offset.Zero
                            } else {
                                clampOffset(offset + panChange, nextScale)
                            }
                            event.changes.forEach { change ->
                                if (change.positionChanged()) change.consume()
                            }
                        }
                    } while (event.changes.any { it.pressed })
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        when {
            resolved.loading -> {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            }
            resolved.file == null || loadError -> {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Rounded.BrokenImage,
                        contentDescription = null,
                        tint = TextSecondary,
                        modifier = Modifier.size(48.dp),
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = s(
                            "Não foi possível carregar a imagem",
                            "Could not load image",
                            "No se pudo cargar la imagen",
                        ),
                        color = TextSecondary,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            else -> {
                val request = remember(resolved.file) {
                    ImageRequest.Builder(context)
                        .data(resolved.file)
                        .crossfade(true)
                        .build()
                }
                AsyncImage(
                    model = request,
                    contentDescription = entry.name,
                    contentScale = ContentScale.Fit,
                    onError = { loadError = true },
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = offset.x
                            translationY = offset.y
                        },
                )
            }
        }
    }
}
