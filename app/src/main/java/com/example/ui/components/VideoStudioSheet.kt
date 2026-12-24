package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.MovieCreation
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ai.FalVideoModelOption
import com.example.ai.VideoAct
import com.example.ai.VideoAiProvider
import com.example.ai.VideoAspectRatio
import com.example.ai.VideoClipResult
import com.example.ai.VideoGenre
import com.example.ai.VideoProductionPlan
import com.example.ai.VideoProjectType
import com.example.ai.VideoScene
import com.example.ai.VivideoResolution
import com.example.ai.formatDurationLabel
import com.example.ai.formatPlanAsMarkdown
import com.example.ai.videoDurationPresets
import com.example.ui.VideoClipState
import com.example.ui.VideoStudioUiState
import com.example.ui.theme.CyanGlowAccent
import com.example.ui.theme.ElectricBlueBright
import com.example.ui.theme.ElectricBluePrimary
import com.example.ui.theme.JetBrainsMonoFontFamily
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChepeVideoStudioSheet(
    uiState: VideoStudioUiState,
    videoClipState: VideoClipState,
    isVivideoConfigured: Boolean,
    isFalConfigured: Boolean,
    isMagicHourConfigured: Boolean,
    onGenerate: (
        idea: String,
        projectType: VideoProjectType,
        hours: Int,
        minutes: Int,
        genre: VideoGenre,
        aspectRatio: VideoAspectRatio
    ) -> Unit,
    onGenerateVideoClip: (
        provider: VideoAiProvider,
        falModel: FalVideoModelOption,
        prompt: String,
        durationSeconds: Int,
        resolution: VivideoResolution,
        aspectRatio: VideoAspectRatio
    ) -> Unit,
    onCancelVideoClip: () -> Unit,
    onSaveVideoClip: (VideoClipResult) -> Unit,
    onResetVideoClip: () -> Unit,
    onReset: () -> Unit,
    onSendPlanToChat: (String) -> Unit,
    onNotifyCopied: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    @Suppress("DEPRECATION")
    val clipboardManager = LocalClipboardManager.current

    var idea by rememberSaveable { mutableStateOf("") }
    var selectedTypeName by rememberSaveable { mutableStateOf(VideoProjectType.SHORT_VIDEO.name) }
    var selectedGenreName by rememberSaveable { mutableStateOf(VideoGenre.CINEMATIC.name) }
    var selectedRatioName by rememberSaveable { mutableStateOf(VideoAspectRatio.LANDSCAPE.name) }
    var selectedProviderName by rememberSaveable { mutableStateOf(VideoAiProvider.VIVIDEO.name) }
    var selectedFalModelName by rememberSaveable { mutableStateOf(FalVideoModelOption.LTX_23.name) }
    var selectedClipDuration by rememberSaveable { mutableIntStateOf(6) }
    var selectedResolutionName by rememberSaveable { mutableStateOf(VivideoResolution.HD_720P.name) }
    var hours by rememberSaveable { mutableIntStateOf(0) }
    var minutes by rememberSaveable { mutableIntStateOf(5) }

    val selectedType = remember(selectedTypeName) {
        VideoProjectType.entries.find { it.name == selectedTypeName } ?: VideoProjectType.SHORT_VIDEO
    }
    val selectedGenre = remember(selectedGenreName) {
        VideoGenre.entries.find { it.name == selectedGenreName } ?: VideoGenre.CINEMATIC
    }
    val selectedRatio = remember(selectedRatioName) {
        VideoAspectRatio.entries.find { it.name == selectedRatioName } ?: VideoAspectRatio.LANDSCAPE
    }
    val selectedProvider = remember(selectedProviderName) {
        VideoAiProvider.entries.find { it.name == selectedProviderName } ?: VideoAiProvider.VIVIDEO
    }
    val selectedFalModel = remember(selectedFalModelName) {
        FalVideoModelOption.entries.find { it.name == selectedFalModelName } ?: FalVideoModelOption.LTX_23
    }
    val selectedResolution = remember(selectedResolutionName) {
        VivideoResolution.entries.find { it.name == selectedResolutionName } ?: VivideoResolution.HD_720P
    }
    val durationLabel = remember(hours, minutes) { formatDurationLabel(hours, minutes) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 720.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    border = BorderStroke(1.dp, CyanGlowAccent.copy(alpha = 0.6f)),
                    modifier = Modifier.size(44.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.MovieCreation,
                            contentDescription = null,
                            tint = CyanGlowAccent,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Estudio de Videos IA",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Videos cortos, cortometrajes y películas por minuto u hora",
                        style = MaterialTheme.typography.bodySmall,
                        color = CyanGlowAccent
                    )
                }
            }

            // Honest capability notice
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Info,
                        contentDescription = null,
                        tint = CyanGlowAccent,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Chepe IA diseña guiones y escenas por minuto u hora, y renderiza clips reales en MP4 con Vivideo AI (VIVIDEO_API_KEY), fal.ai — LTX 2.3 / Kling O3 (FAL_KEY) o Magic Hour (MAGIC_HOUR_API_KEY) en Secrets de AI Studio.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Real MP4 video clip panel powered by Vivideo AI, fal.ai, or Magic Hour
            VideoClipPanel(
                videoClipState = videoClipState,
                selectedProvider = selectedProvider,
                selectedFalModel = selectedFalModel,
                isVivideoConfigured = isVivideoConfigured,
                isFalConfigured = isFalConfigured,
                isMagicHourConfigured = isMagicHourConfigured,
                selectedDurationSeconds = selectedClipDuration,
                selectedResolution = selectedResolution,
                onSelectProvider = { selectedProviderName = it.name },
                onSelectFalModel = { selectedFalModelName = it.name },
                onSelectDuration = { selectedClipDuration = it },
                onSelectResolution = { selectedResolutionName = it.name },
                onGenerateClick = {
                    onGenerateVideoClip(
                        selectedProvider,
                        selectedFalModel,
                        idea,
                        selectedClipDuration,
                        selectedResolution,
                        selectedRatio
                    )
                },
                onCancelClick = onCancelVideoClip,
                onSaveClick = onSaveVideoClip,
                onResetClick = onResetVideoClip
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            when (uiState) {
                is VideoStudioUiState.Loading -> {
                    VideoStudioLoadingView(durationLabel = durationLabel)
                }

                is VideoStudioUiState.Success -> {
                    VideoStudioPlanResult(
                        plan = uiState.plan,
                        onCopyFullPlan = {
                            clipboardManager.setText(AnnotatedString(formatPlanAsMarkdown(uiState.plan)))
                            onNotifyCopied()
                        },
                        onCopyScenePrompt = { promptText ->
                            clipboardManager.setText(AnnotatedString(promptText))
                            onNotifyCopied()
                        },
                        providerLabel = selectedProvider.label,
                        onRenderSceneWithAi = { scenePrompt ->
                            idea = scenePrompt
                            onGenerateVideoClip(
                                selectedProvider,
                                selectedFalModel,
                                scenePrompt,
                                selectedClipDuration,
                                selectedResolution,
                                selectedRatio
                            )
                        },
                        onSendToChat = {
                            onSendPlanToChat(
                                "Acabo de crear este plan en el Estudio de Videos IA. Ayúdame a desarrollarlo más si te lo pido:\n\n" +
                                    formatPlanAsMarkdown(uiState.plan)
                            )
                            onDismiss()
                        },
                        onCreateAnother = onReset
                    )
                }

                is VideoStudioUiState.Idle,
                is VideoStudioUiState.Error -> {
                    if (uiState is VideoStudioUiState.Error) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.errorContainer,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = uiState.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }

                    // Idea prompt input
                    OutlinedTextField(
                        value = idea,
                        onValueChange = { idea = it },
                        label = { Text("Idea o historia de tu video / película") },
                        placeholder = {
                            Text("Ej: Un viaje mágico por los volcanes y el lago de Atitlán en Guatemala…")
                        },
                        minLines = 3,
                        maxLines = 5,
                        shape = RoundedCornerShape(16.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = ElectricBluePrimary,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("video_idea_input")
                    )

                    // Project Type
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Tipo de producción",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            VideoProjectType.entries.forEach { type ->
                                val isSelected = type == selectedType
                                FilterChip(
                                    selected = isSelected,
                                    onClick = {
                                        selectedTypeName = type.name
                                        hours = type.defaultHours
                                        minutes = type.defaultMinutes
                                    },
                                    label = { Text(type.label) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                        selectedLabelColor = CyanGlowAccent
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("video_type_${type.id}")
                                )
                            }
                        }
                    }

                    // Custom Duration Picker (Minutes & Hours)
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, ElectricBluePrimary.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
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
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Schedule,
                                        contentDescription = null,
                                        tint = CyanGlowAccent,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "Duración personalizada",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer
                                ) {
                                    Text(
                                        text = durationLabel,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = CyanGlowAccent,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                            }

                            // Quick presets
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(videoDurationPresets, key = { it.id }) { preset ->
                                    val matches = hours == preset.hours && minutes == preset.minutes
                                    FilterChip(
                                        selected = matches,
                                        onClick = {
                                            hours = preset.hours
                                            minutes = preset.minutes
                                            selectedTypeName = preset.suggestedType.name
                                        },
                                        label = { Text(preset.label, style = MaterialTheme.typography.labelSmall) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                            selectedLabelColor = CyanGlowAccent
                                        )
                                    )
                                }
                            }

                            // Hours and Minutes Steppers
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                DurationStepperCard(
                                    label = "Horas",
                                    value = hours,
                                    onDecrement = {
                                        if (hours > 0) {
                                            val nextH = hours - 1
                                            hours = nextH
                                            if (nextH == 0 && minutes == 0) minutes = 1
                                        }
                                    },
                                    onIncrement = { if (hours < 3) hours += 1 },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("duration_hours_stepper")
                                )
                                DurationStepperCard(
                                    label = "Minutos",
                                    value = minutes,
                                    onDecrement = {
                                        if (minutes > 0) {
                                            val nextM = minutes - 1
                                            if (hours == 0 && nextM == 0) minutes = 1 else minutes = nextM
                                        } else if (hours > 0) {
                                            hours -= 1
                                            minutes = 55
                                        }
                                    },
                                    onIncrement = {
                                        if (minutes < 59) {
                                            minutes += 1
                                        } else if (hours < 3) {
                                            hours += 1
                                            minutes = 0
                                        }
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("duration_minutes_stepper")
                                )
                            }
                        }
                    }

                    // Genre Chips
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Género y estilo",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(VideoGenre.entries, key = { it.id }) { genre ->
                                val isSelected = genre == selectedGenre
                                FilterChip(
                                    selected = isSelected,
                                    onClick = { selectedGenreName = genre.name },
                                    label = { Text(genre.label) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                        selectedLabelColor = CyanGlowAccent
                                    )
                                )
                            }
                        }
                    }

                    // Aspect Ratio
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Formato de pantalla",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            VideoAspectRatio.entries.forEach { ratio ->
                                val isSelected = ratio == selectedRatio
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainer
                                    },
                                    border = BorderStroke(
                                        1.dp,
                                        if (isSelected) CyanGlowAccent else MaterialTheme.colorScheme.outlineVariant
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { selectedRatioName = ratio.name }
                                ) {
                                    Column(
                                        modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Text(
                                            text = ratio.ratioLabel,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = if (isSelected) CyanGlowAccent else MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = ratio.usageLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Generate CTA
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(
                                brush = Brush.horizontalGradient(
                                    colors = listOf(ElectricBlueBright, ElectricBluePrimary, Color(0xFF0055D4))
                                )
                            )
                            .clickable {
                                onGenerate(idea, selectedType, hours, minutes, selectedGenre, selectedRatio)
                            }
                            .padding(vertical = 14.dp)
                            .testTag("generate_video_plan_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "Generar guion de $durationLabel",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = Color.White
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun DurationStepperCard(
    label: String,
    value: Int,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                IconButton(
                    onClick = onDecrement,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Remove,
                        contentDescription = "Disminuir $label",
                        tint = CyanGlowAccent
                    )
                }
                Text(
                    text = value.toString().padStart(2, '0'),
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.Bold
                    ),
                    color = MaterialTheme.colorScheme.onSurface
                )
                IconButton(
                    onClick = onIncrement,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = "Aumentar $label",
                        tint = CyanGlowAccent
                    )
                }
            }
        }
    }
}

@Composable
private fun VideoStudioLoadingView(durationLabel: String) {
    var elapsedSeconds by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (elapsedSeconds < 30) {
            delay(1_000L)
            elapsedSeconds += 1
        }
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, ElectricBluePrimary.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 36.dp, horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CircularProgressIndicator(
                color = CyanGlowAccent,
                modifier = Modifier.size(36.dp),
                strokeWidth = 3.dp
            )
            Text(
                text = "Creando guion y escenas para $durationLabel…",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
            Text(
                text = "Calculando códigos de tiempo y prompts • ${elapsedSeconds}s / 30s",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun VideoStudioPlanResult(
    plan: VideoProductionPlan,
    providerLabel: String,
    onCopyFullPlan: () -> Unit,
    onCopyScenePrompt: (String) -> Unit,
    onRenderSceneWithAi: (String) -> Unit,
    onSendToChat: () -> Unit,
    onCreateAnother: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Title & Metadata Header
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
            border = BorderStroke(1.dp, CyanGlowAccent.copy(alpha = 0.5f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = plan.title,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    PlanMetaBadge(plan.projectTypeLabel)
                    PlanMetaBadge(plan.totalDurationLabel)
                    PlanMetaBadge(plan.aspectRatioLabel)
                }
                Text(
                    text = plan.logline,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Visual & Music Direction
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Palette,
                        contentDescription = null,
                        tint = CyanGlowAccent,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = plan.visualStyle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MusicNote,
                        contentDescription = null,
                        tint = ElectricBlueBright,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = plan.musicMood,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        // Acts & Scenes Timeline
        plan.acts.forEach { act ->
            ActCard(
                act = act,
                providerLabel = providerLabel,
                onCopyScenePrompt = onCopyScenePrompt,
                onRenderSceneWithAi = onRenderSceneWithAi
            )
        }

        // Action Buttons
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            OutlinedButton(
                onClick = onCopyFullPlan,
                modifier = Modifier
                    .weight(1f)
                    .testTag("copy_full_video_plan")
            ) {
                Icon(
                    imageVector = Icons.Rounded.ContentCopy,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Copiar todo", maxLines = 1)
            }
            Button(
                onClick = onSendToChat,
                modifier = Modifier
                    .weight(1f)
                    .testTag("send_video_plan_to_chat")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.Send,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Enviar al chat", maxLines = 1)
            }
        }

        FilledTonalButton(
            onClick = onCreateAnother,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("new_video_plan_button")
        ) {
            Icon(
                imageVector = Icons.Rounded.Refresh,
                contentDescription = null,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text("Crear otro video o película")
        }
    }
}

@Composable
private fun PlanMetaBadge(text: String) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, ElectricBluePrimary.copy(alpha = 0.45f))
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = CyanGlowAccent,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

@Composable
private fun ActCard(
    act: VideoAct,
    providerLabel: String,
    onCopyScenePrompt: (String) -> Unit,
    onRenderSceneWithAi: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = "Acto ${act.actNumber}: ${act.title}",
                style = MaterialTheme.typography.titleMedium,
                color = CyanGlowAccent,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = act.timeRange,
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(
            text = act.summary,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        act.scenes.forEach { scene ->
            SceneCard(
                scene = scene,
                providerLabel = providerLabel,
                onCopyPrompt = { onCopyScenePrompt(scene.visualPrompt) },
                onRenderVideo = { onRenderSceneWithAi(scene.visualPrompt) }
            )
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

@Composable
private fun SceneCard(
    scene: VideoScene,
    providerLabel: String,
    onCopyPrompt: () -> Unit,
    onRenderVideo: () -> Unit
) {
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1500)
            copied = false
        }
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Escena ${scene.sceneNumber} · ${scene.title}",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = scene.timeRange,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 11.sp
                        ),
                        color = CyanGlowAccent,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
            Text(
                text = "Lugar: ${scene.location} · Cámara: ${scene.cameraShot}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = scene.narrationOrDialogue,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, ElectricBluePrimary.copy(alpha = 0.3f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Videocam,
                                contentDescription = null,
                                tint = CyanGlowAccent,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "Prompt de video IA",
                                style = MaterialTheme.typography.labelSmall,
                                color = CyanGlowAccent
                            )
                        }
                        TextButton(
                            onClick = {
                                onCopyPrompt()
                                copied = true
                            }
                        ) {
                            Icon(
                                imageVector = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                                contentDescription = "Copiar prompt de escena",
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (copied) "Copiado" else "Copiar",
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                    Text(
                        text = scene.visualPrompt,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    TextButton(
                        onClick = onRenderVideo,
                        modifier = Modifier.testTag("render_scene_${scene.sceneNumber}_video")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Videocam,
                            contentDescription = "Renderizar escena en video MP4",
                            tint = CyanGlowAccent,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Renderizar MP4 con $providerLabel",
                            style = MaterialTheme.typography.labelSmall,
                            color = CyanGlowAccent
                        )
                    }
                }
            }
        }
    }
}
