package com.example.ui.components

import android.content.Intent
import android.net.Uri
import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.ai.FalVideoModelOption
import com.example.ai.VideoAiProvider
import com.example.ai.VideoClipResult
import com.example.ai.VivideoResolution
import com.example.ui.VideoClipState
import com.example.ui.theme.CyanGlowAccent
import com.example.ui.theme.ElectricBluePrimary
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.OnlineGreen
import kotlinx.coroutines.delay

@Composable
fun VideoClipPanel(
    videoClipState: VideoClipState,
    selectedProvider: VideoAiProvider,
    selectedFalModel: FalVideoModelOption,
    isVivideoConfigured: Boolean,
    isFalConfigured: Boolean,
    isMagicHourConfigured: Boolean,
    selectedDurationSeconds: Int,
    selectedResolution: VivideoResolution,
    onSelectProvider: (VideoAiProvider) -> Unit,
    onSelectFalModel: (FalVideoModelOption) -> Unit,
    onSelectDuration: (Int) -> Unit,
    onSelectResolution: (VivideoResolution) -> Unit,
    onGenerateClick: () -> Unit,
    onCancelClick: () -> Unit,
    onSaveClick: (VideoClipResult) -> Unit,
    onResetClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isConfigured = when (selectedProvider) {
        VideoAiProvider.VIVIDEO -> isVivideoConfigured
        VideoAiProvider.FAL -> isFalConfigured
        VideoAiProvider.MAGIC_HOUR -> isMagicHourConfigured
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            width = 1.2.dp,
            color = if (isConfigured) CyanGlowAccent.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Videocam,
                        contentDescription = null,
                        tint = CyanGlowAccent,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "Renderizar Video MP4 (${selectedProvider.label})",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (isConfigured) {
                        OnlineGreen.copy(alpha = 0.16f)
                    } else {
                        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f)
                    }
                ) {
                    Text(
                        text = if (isConfigured) "Conectado" else "Sin clave",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isConfigured) OnlineGreen else MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            if (videoClipState !is VideoClipState.Generating && videoClipState !is VideoClipState.Success) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(VideoAiProvider.entries, key = { it.id }) { provider ->
                        FilterChip(
                            selected = provider == selectedProvider,
                            onClick = { onSelectProvider(provider) },
                            label = {
                                Text(
                                    text = provider.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = CyanGlowAccent
                            ),
                            modifier = Modifier.testTag("video_provider_${provider.id}")
                        )
                    }
                }
            }

            if (!isConfigured && videoClipState !is VideoClipState.Generating && videoClipState !is VideoClipState.Success) {
                val secretName = when (selectedProvider) {
                    VideoAiProvider.VIVIDEO -> "VIVIDEO_API_KEY"
                    VideoAiProvider.FAL -> "FAL_KEY"
                    VideoAiProvider.MAGIC_HOUR -> "MAGIC_HOUR_API_KEY"
                }
                Text(
                    text = "Configura tu clave $secretName en el panel de Secrets de AI Studio para generar clips MP4 con ${selectedProvider.label}.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            when (videoClipState) {
                is VideoClipState.Generating -> {
                    var elapsedSeconds by remember(videoClipState.taskId) { mutableIntStateOf(0) }
                    LaunchedEffect(videoClipState.taskId) {
                        while (elapsedSeconds < 240) {
                            delay(1_000L)
                            elapsedSeconds += 1
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, ElectricBluePrimary.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CircularProgressIndicator(
                                color = CyanGlowAccent,
                                strokeWidth = 3.dp,
                                modifier = Modifier.size(30.dp)
                            )
                            Text(
                                text = videoClipState.statusMessage,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = buildString {
                                    append("Tiempo transcurrido: ${elapsedSeconds}s")
                                    if (!videoClipState.taskId.isNullOrBlank()) {
                                        append(" · ID: ${videoClipState.taskId.take(12)}")
                                    }
                                },
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            TextButton(
                                onClick = onCancelClick,
                                modifier = Modifier.testTag("cancel_video_clip_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Cancelar espera")
                            }
                        }
                    }
                }

                is VideoClipState.Success -> {
                    val result = videoClipState.result
                    val ratioFloat = when (result.aspectRatio) {
                        "9:16" -> 9f / 16f
                        "1:1" -> 1f
                        else -> 16f / 9f
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(ratioFloat.coerceIn(0.65f, 1.85f))
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.Black),
                        contentAlignment = Alignment.Center
                    ) {
                        AndroidView(
                            factory = { ctx ->
                                VideoView(ctx).apply {
                                    val controller = MediaController(ctx)
                                    controller.setAnchorView(this)
                                    setMediaController(controller)
                                    setVideoURI(Uri.parse(result.videoUrl))
                                    setOnPreparedListener { mp ->
                                        mp.isLooping = true
                                        start()
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    Text(
                        text = "${result.modelName} · ${result.durationSeconds}s · ${result.resolution} · ${result.aspectRatio}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = CyanGlowAccent
                    )

                    if (videoClipState.savedFileName != null) {
                        Text(
                            text = "Guardado en Movies/ChepeIA_Videos/${videoClipState.savedFileName}",
                            style = MaterialTheme.typography.labelSmall,
                            color = OnlineGreen
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Button(
                            onClick = { onSaveClick(result) },
                            enabled = !videoClipState.isSaving,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("save_video_mp4_button")
                        ) {
                            if (videoClipState.isSaving) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Download,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (videoClipState.isSaving) "Guardando…" else "Guardar MP4", maxLines = 1)
                        }

                        OutlinedButton(
                            onClick = {
                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(result.videoUrl))
                                runCatching { context.startActivity(intent) }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("open_video_clip_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.OpenInNew,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Abrir", maxLines = 1)
                        }
                    }

                    FilledTonalButton(
                        onClick = onResetClick,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Generar otro clip MP4")
                    }
                }

                is VideoClipState.Idle,
                is VideoClipState.Error -> {
                    if (videoClipState is VideoClipState.Error) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.errorContainer,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = videoClipState.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }

                    when (selectedProvider) {
                        VideoAiProvider.VIVIDEO -> {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                listOf(4, 6, 8).forEach { seconds ->
                                    FilterChip(
                                        selected = seconds == selectedDurationSeconds,
                                        onClick = { onSelectDuration(seconds) },
                                        label = { Text("${seconds}s", style = MaterialTheme.typography.labelSmall) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                            selectedLabelColor = CyanGlowAccent
                                        )
                                    )
                                }
                                Spacer(modifier = Modifier.weight(1f))
                                VivideoResolution.entries.forEach { res ->
                                    FilterChip(
                                        selected = res == selectedResolution,
                                        onClick = { onSelectResolution(res) },
                                        label = { Text(res.label, style = MaterialTheme.typography.labelSmall) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                            selectedLabelColor = CyanGlowAccent
                                        )
                                    )
                                }
                            }
                        }
                        VideoAiProvider.MAGIC_HOUR -> {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                listOf(4, 5, 8).forEach { seconds ->
                                    FilterChip(
                                        selected = seconds == selectedDurationSeconds,
                                        onClick = { onSelectDuration(seconds) },
                                        label = { Text("${seconds}s", style = MaterialTheme.typography.labelSmall) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                            selectedLabelColor = CyanGlowAccent
                                        )
                                    )
                                }
                                Spacer(modifier = Modifier.weight(1f))
                                FilterChip(
                                    selected = selectedResolution != VivideoResolution.FULL_HD_1080P,
                                    onClick = { onSelectResolution(VivideoResolution.HD_720P) },
                                    label = { Text("480p", style = MaterialTheme.typography.labelSmall) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                        selectedLabelColor = CyanGlowAccent
                                    )
                                )
                                FilterChip(
                                    selected = selectedResolution == VivideoResolution.FULL_HD_1080P,
                                    onClick = { onSelectResolution(VivideoResolution.FULL_HD_1080P) },
                                    label = { Text("720p", style = MaterialTheme.typography.labelSmall) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                        selectedLabelColor = CyanGlowAccent
                                    )
                                )
                            }
                        }
                        VideoAiProvider.FAL -> {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                FalVideoModelOption.entries.forEach { option ->
                                    FilterChip(
                                        selected = option == selectedFalModel,
                                        onClick = { onSelectFalModel(option) },
                                        label = { Text(option.label, style = MaterialTheme.typography.labelSmall) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                            selectedLabelColor = CyanGlowAccent
                                        ),
                                        modifier = Modifier.testTag("fal_model_${option.name.lowercase()}")
                                    )
                                }
                                if (selectedFalModel == FalVideoModelOption.KLING_O3) {
                                    Spacer(modifier = Modifier.weight(1f))
                                    listOf(5, 10).forEach { seconds ->
                                        val isSelected = if (seconds == 10) {
                                            selectedDurationSeconds >= 8
                                        } else {
                                            selectedDurationSeconds < 8
                                        }
                                        FilterChip(
                                            selected = isSelected,
                                            onClick = { onSelectDuration(seconds) },
                                            label = { Text("${seconds}s", style = MaterialTheme.typography.labelSmall) },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                                selectedLabelColor = CyanGlowAccent
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    }

                    val ctaLabel = when (selectedProvider) {
                        VideoAiProvider.VIVIDEO ->
                            "Generar MP4 · Vivideo (${selectedDurationSeconds}s · ${selectedResolution.label})"
                        VideoAiProvider.MAGIC_HOUR -> {
                            val mhRes = if (selectedResolution == VivideoResolution.FULL_HD_1080P) "720p" else "480p"
                            "Generar MP4 · Magic Hour (${selectedDurationSeconds}s · $mhRes)"
                        }
                        VideoAiProvider.FAL -> {
                            val falDur = if (selectedFalModel == FalVideoModelOption.KLING_O3) {
                                if (selectedDurationSeconds >= 8) " · 10s" else " · 5s"
                            } else {
                                ""
                            }
                            "Generar MP4 · ${selectedFalModel.label}$falDur"
                        }
                    }

                    FilledTonalButton(
                        onClick = onGenerateClick,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("generate_video_mp4_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayCircle,
                            contentDescription = null,
                            tint = CyanGlowAccent,
                            modifier = Modifier.size(19.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = ctaLabel,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        }
    }
}
