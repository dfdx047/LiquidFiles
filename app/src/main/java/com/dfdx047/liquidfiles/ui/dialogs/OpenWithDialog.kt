// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.ui.dialogs

import android.graphics.drawable.Drawable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.dfdx047.liquidfiles.R
import com.dfdx047.liquidfiles.data.backend.OpenWithCandidate
import com.dfdx047.liquidfiles.data.backend.ResolvedOpenTarget
import com.dfdx047.liquidfiles.ui.i18n.xmlString
import com.dfdx047.liquidfiles.ui.theme.LocalLiquidPalette
import com.dfdx047.liquidfiles.ui.theme.TextPrimary
import com.dfdx047.liquidfiles.ui.theme.TextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Diálogo Liquid Glass "Abrir com": permite escolher o aplicativo para abrir
 * o arquivo com opções "Apenas uma vez" e "Sempre" (salvo em DefaultAppStore),
 * além de atalho para limpar o app padrão salvo daquela categoria.
 */
@Composable
fun OpenWithDialog(
    target: ResolvedOpenTarget,
    onDismiss: () -> Unit,
    onOpen: (candidate: OpenWithCandidate, always: Boolean) -> Unit,
    onClearDefault: () -> Unit,
) {
    val palette = LocalLiquidPalette.current
    var selectedPkg by remember(target.uri) {
        mutableStateOf(
            target.savedDefault?.packageName
                ?.takeIf { saved -> target.candidates.any { it.packageName == saved } }
                ?: target.candidates.firstOrNull()?.packageName,
        )
    }
    val selectedCandidate = target.candidates.firstOrNull { it.packageName == selectedPkg }

    GlassDialog(
        onDismiss = onDismiss,
        title = xmlString(R.string.open_with_title),
        confirmText = xmlString(R.string.open_with_always),
        confirmEnabled = selectedCandidate != null,
        onConfirm = { selectedCandidate?.let { onOpen(it, true) } },
        secondaryText = xmlString(R.string.open_with_just_once),
        onSecondary = { selectedCandidate?.let { onOpen(it, false) } },
    ) {
        Text(
            text = target.displayName,
            color = TextSecondary,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )

        target.savedDefault?.let { saved ->
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.accent.copy(alpha = 0.12f))
                    .border(1.dp, palette.accent.copy(alpha = 0.3f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = xmlString(
                        R.string.open_with_current_default,
                        saved.label.ifBlank { saved.packageName },
                    ),
                    color = TextPrimary,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable(onClick = onClearDefault)
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = xmlString(R.string.open_with_clear_default),
                        tint = Color(0xFFFF8A96),
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(Modifier.width(3.dp))
                    Text(
                        text = xmlString(R.string.open_with_clear_default),
                        color = Color(0xFFFF8A96),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        if (target.candidates.isEmpty()) {
            Text(
                text = xmlString(R.string.open_with_no_apps),
                color = TextSecondary,
                style = MaterialTheme.typography.bodyMedium,
            )
        } else {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                target.candidates.forEach { candidate ->
                    val isSelected = candidate.packageName == selectedPkg
                    OpenWithAppRow(
                        candidate = candidate,
                        selected = isSelected,
                        accent = palette.accent,
                        onClick = { selectedPkg = candidate.packageName },
                    )
                }
            }
        }
    }
}

@Composable
private fun OpenWithAppRow(
    candidate: OpenWithCandidate,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val icon by produceState<Drawable?>(initialValue = null, candidate.packageName) {
        value = withContext(Dispatchers.IO) {
            runCatching { context.packageManager.getApplicationIcon(candidate.packageName) }.getOrNull()
        }
    }
    val bmp = remember(icon) {
        icon?.let { runCatching { it.toBitmap(96, 96).asImageBitmap() }.getOrNull() }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(
                if (selected) accent.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.04f),
            )
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) accent.copy(alpha = 0.6f) else Color.White.copy(alpha = 0.08f),
                shape = RoundedCornerShape(14.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (bmp != null) {
            Image(
                bitmap = bmp,
                contentDescription = candidate.label,
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(9.dp)),
            )
        } else {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(accent.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Apps,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = candidate.label,
                color = TextPrimary,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = candidate.packageName,
                color = TextSecondary,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (selected) {
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
