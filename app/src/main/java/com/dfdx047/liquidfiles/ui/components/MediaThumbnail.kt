package com.dfdx047.liquidfiles.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.dfdx047.liquidfiles.data.backend.BackendEntry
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
