package com.dfdx047.liquidfiles.ui.components

import android.graphics.Bitmap
import android.media.ThumbnailUtils
import android.net.Uri
import android.os.Build
import android.util.LruCache
import android.util.Size
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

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

private val videoThumbCache = LruCache<String, Bitmap>(64)

/** Miniatura de vídeo com cache em memória (MediaStore.loadThumbnail + fallback). */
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
        if (value == null) {
            value = withContext(Dispatchers.IO) {
                val loaded = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    runCatching {
                        context.contentResolver.loadThumbnail(
                            contentUri,
                            Size(thumbnailSizePx, thumbnailSizePx),
                            null,
                        )
                    }.getOrNull()
                } else {
                    null
                } ?: if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    runCatching {
                        ThumbnailUtils.createVideoThumbnail(
                            File(filePath),
                            Size(thumbnailSizePx, thumbnailSizePx),
                            null,
                        )
                    }.getOrNull()
                } else {
                    @Suppress("DEPRECATION")
                    runCatching {
                        ThumbnailUtils.createVideoThumbnail(
                            filePath,
                            android.provider.MediaStore.Video.Thumbnails.MINI_KIND,
                        )
                    }.getOrNull()
                }
                if (loaded != null) videoThumbCache.put(cacheKey, loaded)
                loaded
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
