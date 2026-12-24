package com.example.ai

enum class VideoProjectType(val id: String, val label: String, val defaultHours: Int, val defaultMinutes: Int) {
    SHORT_VIDEO("short_video", "Video", 0, 5),
    SHORT_FILM("short_film", "Cortometraje", 0, 20),
    MOVIE("movie", "Película", 1, 30)
}

enum class VideoAspectRatio(val id: String, val ratioLabel: String, val usageLabel: String) {
    LANDSCAPE("16:9", "16:9", "Cine / YouTube"),
    VERTICAL("9:16", "9:16", "Reels / TikTok"),
    SQUARE("1:1", "1:1", "Redes")
}

enum class VideoGenre(val id: String, val label: String) {
    CINEMATIC("cinematic", "Cinematográfico"),
    ANIMATION_3D("animation_3d", "Animación 3D"),
    ACTION("action", "Acción"),
    DOCUMENTARY("documentary", "Documental"),
    SCI_FI("sci_fi", "Ciencia ficción"),
    EDUCATIONAL("educational", "Educativo"),
    GUATEMALA("guatemala", "Guatemala"),
    SUSPENSE("suspense", "Suspenso")
}

data class VideoScene(
    val sceneNumber: Int,
    val title: String,
    val timeRange: String,
    val location: String,
    val cameraShot: String,
    val narrationOrDialogue: String,
    val visualPrompt: String
)

data class VideoAct(
    val actNumber: Int,
    val title: String,
    val timeRange: String,
    val summary: String,
    val scenes: List<VideoScene>
)

data class VideoProductionPlan(
    val title: String,
    val logline: String,
    val projectTypeLabel: String,
    val totalDurationLabel: String,
    val aspectRatioLabel: String,
    val genreLabel: String,
    val visualStyle: String,
    val musicMood: String,
    val acts: List<VideoAct>
)

data class VideoDurationPreset(
    val id: String,
    val label: String,
    val hours: Int,
    val minutes: Int,
    val suggestedType: VideoProjectType
)

val videoDurationPresets = listOf(
    VideoDurationPreset("1m", "1 min", 0, 1, VideoProjectType.SHORT_VIDEO),
    VideoDurationPreset("5m", "5 min", 0, 5, VideoProjectType.SHORT_VIDEO),
    VideoDurationPreset("15m", "15 min", 0, 15, VideoProjectType.SHORT_FILM),
    VideoDurationPreset("30m", "30 min", 0, 30, VideoProjectType.SHORT_FILM),
    VideoDurationPreset("1h", "1 hora", 1, 0, VideoProjectType.MOVIE),
    VideoDurationPreset("2h", "2 horas", 2, 0, VideoProjectType.MOVIE)
)

fun formatDurationLabel(hours: Int, minutes: Int): String {
    val safeHours = hours.coerceIn(0, 3)
    val safeMinutes = minutes.coerceIn(0, 59)
    val totalMinutes = (safeHours * 60 + safeMinutes).coerceAtLeast(1)
    val finalH = totalMinutes / 60
    val finalM = totalMinutes % 60
    return when {
        finalH > 0 && finalM > 0 -> "$finalH h $finalM min"
        finalH > 0 -> if (finalH == 1) "1 hora" else "$finalH horas"
        finalM == 1 -> "1 minuto"
        else -> "$finalM minutos"
    }
}

fun formatPlanAsMarkdown(plan: VideoProductionPlan): String = buildString {
    appendLine("# ${plan.title}")
    appendLine("**Tipo:** ${plan.projectTypeLabel} | **Duración:** ${plan.totalDurationLabel} | **Formato:** ${plan.aspectRatioLabel} | **Género:** ${plan.genreLabel}")
    appendLine()
    appendLine("**Sinopsis:** ${plan.logline}")
    appendLine()
    appendLine("**Estilo visual:** ${plan.visualStyle}")
    appendLine("**Música y sonido:** ${plan.musicMood}")
    appendLine()
    plan.acts.forEach { act ->
        appendLine("## Acto ${act.actNumber}: ${act.title} (${act.timeRange})")
        appendLine(act.summary)
        appendLine()
        act.scenes.forEach { scene ->
            appendLine("### Escena ${scene.sceneNumber}: ${scene.title} [${scene.timeRange}]")
            appendLine("- **Lugar:** ${scene.location}")
            appendLine("- **Cámara:** ${scene.cameraShot}")
            appendLine("- **Narración / Diálogo:** ${scene.narrationOrDialogue}")
            appendLine("- **Prompt de video:** `${scene.visualPrompt}`")
            appendLine()
        }
    }
}.trimEnd()
