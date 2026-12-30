// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.ui.components

import android.graphics.Bitmap
import android.media.ThumbnailUtils
import android.net.Uri
import android.os.CancellationSignal
import android.util.LruCache
import android.util.Size
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.dfdx047.liquidfiles.data.backend.BackendEntry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Collections
import java.util.Locale
import kotlin.coroutines.resume

/** Extensões de imagem suportadas pelo visualizador embutido e miniaturas Coil 3. */
val VIEWABLE_IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic")

/** `true` quando [name] corresponde a um formato de imagem suportado. */
fun isViewableImageName(name: String): Boolean {
    val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
    return ext in VIEWABLE_IMAGE_EXTENSIONS
}

/**
 * Miniatura reutilizável com Coil 3 (`AsyncImage`) para imagens locais, com
 * fallback automático para o ícone padrão caso não haja arquivo local direto
 * (ex.: SAF/remoto) ou ocorra falha na decodificação.
 */
@Composable
fun MediaThumbnail(
    entry: BackendEntry,
    modifier: Modifier = Modifier,
    thumbnailSizePx: Int = 128,
    fallbackIconSize: Dp = 21.dp,
) {
    val context = LocalContext.current
    val localFile = remember(entry.path, entry.lastModified) {
        if (!entry.isDirectory && isViewableImageName(entry.name) && entry.path.startsWith("/")) {
            File(entry.path)
        } else {
            null
        }
    }
    var loadFailed by remember(entry.path, entry.lastModified) { mutableStateOf(false) }

    if (localFile != null && !loadFailed) {
        val request = remember(localFile, entry.lastModified, thumbnailSizePx) {
            ImageRequest.Builder(context)
                .data(localFile)
                .size(thumbnailSizePx)
                .crossfade(true)
                .build()
        }
        AsyncImage(
            model = request,
            contentDescription = entry.name,
            contentScale = ContentScale.Crop,
            onError = { loadFailed = true },
            modifier = modifier,
        )
    } else {
        Box(
            modifier = modifier.background(Color(0xFF22D3EE).copy(alpha = 0.13f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Image,
                contentDescription = null,
                tint = Color(0xFF22D3EE),
                modifier = Modifier.size(fallbackIconSize),
            )
        }
    }
}

/**
 * Cache de miniaturas de vídeo limitado em memória (~16 MB) — evita acúmulo de
 * bitmaps grandes em listas longas.
 */
private val videoThumbCache = object : LruCache<String, Bitmap>(16 * 1024) {
    override fun sizeOf(key: String, value: Bitmap): Int =
        (value.allocationByteCount / 1024).coerceAtLeast(1)
}

/** Cache negativo limitado: impede re-decodificação infinita de vídeos sem frame válido. */
private val videoThumbFailedKeys: MutableSet<String> = Collections.synchronizedSet(
    object : LinkedHashMap<String, Boolean>(128, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Boolean>?): Boolean = size > 256
    }.keys,
)

/**
 * Limita a decodificação de miniaturas de vídeo a no máximo 2 sessões
 * simultâneas para nunca exaurir o pool de decoders de hardware (MediaCodec /
 * MediaMetadataRetriever) nem deixar o aparelho lento ao listar/abrir vídeos.
 */
@OptIn(ExperimentalCoroutinesApi::class)
private val videoThumbDispatcher = Dispatchers.IO.limitedParallelism(2)
private val videoThumbSemaphore = Semaphore(permits = 2)

/**
 * Executa [block] passando um [CancellationSignal] acoplado ao cancelamento da
 * coroutine (ao rolar a lista ou sair da tela, o decoder nativo é abortado
 * imediatamente em vez de continuar vazando CPU/MediaCodec em segundo plano).
 */
private suspend fun <T : Any> runWithCancellationSignal(block: (CancellationSignal) -> T?): T? =
    suspendCancellableCoroutine { cont ->
        val signal = CancellationSignal()
        cont.invokeOnCancellation { signal.cancel() }
        try {
            val res = block(signal)
            if (cont.isActive) cont.resume(res)
        } catch (t: Throwable) {
            if (t is android.os.OperationCanceledException || signal.isCanceled) {
                if (cont.isActive) cont.cancel(CancellationException("Thumbnail cancelled"))
            } else if (cont.isActive) {
                cont.resume(null)
            }
        }
    }

/** Miniatura de vídeo com cache em memória, limite de decoders e cancelamento real. */
@Composable
fun VideoThumbnail(
    contentUri: Uri,
    filePath: String,
    name: String,
    modifier: Modifier = Modifier,
    thumbnailSizePx: Int = 256,
    fallbackIconSize: Dp = 24.dp,
) {
    val context = LocalContext.current
    val cacheKey = "$filePath|$thumbnailSizePx"
    val bmp by produceState<Bitmap?>(initialValue = videoThumbCache.get(cacheKey), cacheKey) {
        if (value == null && cacheKey !in videoThumbFailedKeys) {
            value = videoThumbSemaphore.withPermit {
                videoThumbCache.get(cacheKey)?.let { return@withPermit it }
                withContext(videoThumbDispatcher) {
                    val loaded = runWithCancellationSignal { signal ->
                        val fromStore = runCatching {
                            context.contentResolver.loadThumbnail(
                                contentUri,
                                Size(thumbnailSizePx, thumbnailSizePx),
                                signal,
                            )
                        }.getOrNull()
                        if (fromStore != null || signal.isCanceled) return@runWithCancellationSignal fromStore

                        runCatching {
                            ThumbnailUtils.createVideoThumbnail(
                                File(filePath),
                                Size(thumbnailSizePx, thumbnailSizePx),
                                signal,
                            )
                        }.getOrNull()
                    }
                    if (loaded != null) {
                        videoThumbCache.put(cacheKey, loaded)
                    } else {
                        videoThumbFailedKeys.add(cacheKey)
                    }
                    loaded
                }
            }
        }
    }

    val loadedBmp = bmp
    if (loadedBmp != null) {
        Image(
            bitmap = remember(loadedBmp) { loadedBmp.asImageBitmap() },
            contentDescription = name,
            contentScale = ContentScale.Crop,
            modifier = modifier,
        )
    } else {
        Box(
            modifier = modifier.background(Color(0xFFA78BFA).copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Movie,
                contentDescription = null,
                tint = Color(0xFFA78BFA),
                modifier = Modifier.size(fallbackIconSize),
            )
        }
    }
}
