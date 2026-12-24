package com.example.ai

import android.os.SystemClock
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "ChepeVideoStudioSvc"
private const val PRIMARY_MODEL_NAME = "gemini-4-hydrogen"
private const val FALLBACK_MODEL_NAME = "gemini-3.5-flash-lite"
private const val TOTAL_TIMEOUT_MS = 30_000L
private const val PRIMARY_TIMEOUT_MS = 14_000L
private const val FALLBACK_TIMEOUT_MS = 16_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

class ChepeVideoStudioService {
    private val sharedSystemInstruction: Content by lazy {
        content {
            text(
                """
                Eres el director creativo y guionista del Estudio de Videos IA de CHEPE IA.
                Tu objetivo es diseñar guiones y escaletas de video o película en español,
                cuidando la exactitud de los códigos de tiempo (timeRange) para cubrir exactamente
                la duración solicitada (minutos u horas), con prompts de video claros y seguros.
                No promuevas contenido peligroso, violento explícito, sexual explícito ni ilegal.
                Responde exclusivamente con el JSON que cumple el esquema definido.
                """.trimIndent()
            )
        }
    }

    private val sceneSchema = Schema.obj(
        properties = mapOf(
            "sceneNumber" to Schema.integer(description = "Número consecutivo de escena"),
            "title" to Schema.string(description = "Título corto de la escena"),
            "timeRange" to Schema.string(description = "Rango de tiempo exacto, ej. 00:00 - 00:45 o 00:15:00 - 00:32:00"),
            "location" to Schema.string(description = "Locación y momento del día"),
            "cameraShot" to Schema.string(description = "Tipo de plano y movimiento de cámara"),
            "narrationOrDialogue" to Schema.string(description = "Narración o diálogo clave en español"),
            "visualPrompt" to Schema.string(description = "Prompt descriptivo listo para generadores de video IA")
        )
    )

    private val actSchema = Schema.obj(
        properties = mapOf(
            "actNumber" to Schema.integer(description = "Número de acto o capítulo"),
            "title" to Schema.string(description = "Título del acto o capítulo"),
            "timeRange" to Schema.string(description = "Rango de tiempo cubierto por este acto"),
            "summary" to Schema.string(description = "Resumen breve del arco narrativo del acto"),
            "scenes" to Schema.array(
                items = sceneSchema,
                description = "Escenas clave cronometradas dentro de este acto"
            )
        )
    )

    private val planSchema = Schema.obj(
        properties = mapOf(
            "title" to Schema.string(description = "Título creativo del video o película"),
            "logline" to Schema.string(description = "Sinopsis ejecutiva de 1 a 2 oraciones"),
            "visualStyle" to Schema.string(description = "Dirección visual, iluminación y paleta de color"),
            "musicMood" to Schema.string(description = "Estilo musical y diseño sonoro"),
            "acts" to Schema.array(
                items = actSchema,
                description = "Actos o capítulos ordenados cronológicamente"
            )
        )
    )

    private fun buildConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = planSchema
        maxOutputTokens = 8192
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = PRIMARY_MODEL_NAME,
            systemInstruction = sharedSystemInstruction,
            generationConfig = buildConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_MODEL_NAME,
            systemInstruction = sharedSystemInstruction,
            generationConfig = buildConfig(ThinkingLevel.MINIMAL)
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        block: suspend (GenerativeModel) -> T
    ): T = withTimeout(TOTAL_TIMEOUT_MS) {
        val startedAtMs = SystemClock.elapsedRealtime()
        try {
            return@withTimeout withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary video studio model timed out; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary video studio model hit transient error; falling back", e)
        }
        currentCoroutineContext().ensureActive()
        val elapsedMs = SystemClock.elapsedRealtime() - startedAtMs
        val remainingMs = (TOTAL_TIMEOUT_MS - elapsedMs).coerceAtLeast(1_000L)
        return@withTimeout withTimeout(minOf(FALLBACK_TIMEOUT_MS, remainingMs)) { block(fallbackModel) }
    }

    suspend fun generateProductionPlan(
        idea: String,
        projectType: VideoProjectType,
        hours: Int,
        minutes: Int,
        genre: VideoGenre,
        aspectRatio: VideoAspectRatio
    ): VideoProductionPlan {
        val totalMinutes = (hours * 60 + minutes).coerceAtLeast(1)
        val durationLabel = formatDurationLabel(hours, minutes)
        val structureGuidance = when {
            totalMinutes <= 3 -> "Crea 1 acto con 3 a 4 escenas breves y precisas que sumen exactamente $durationLabel."
            totalMinutes <= 15 -> "Crea 2 actos con 2 a 3 escenas clave por acto que cubran de forma exacta desde 00:00 hasta $durationLabel."
            totalMinutes <= 45 -> "Crea 3 actos con 2 escenas clave por acto que cubran de forma proporcional desde 00:00 hasta $durationLabel."
            else -> "Crea 3 actos cinematográficos con 2 a 3 escenas clave por acto que cubran proporcionalmente todo el largometraje de $durationLabel (usa formato HH:MM:SS en timeRange)."
        }

        val prompt = """
            Diseña un plan de producción audiovisual completo en español:
            - Idea principal: $idea
            - Tipo de proyecto: ${projectType.label}
            - Duración exacta: $durationLabel ($totalMinutes minutos en total)
            - Género y estilo: ${genre.label}
            - Relación de aspecto: ${aspectRatio.ratioLabel} (${aspectRatio.usageLabel})

            Instrucciones de estructura:
            - $structureGuidance
            - Los códigos de tiempo deben ser coherentes y llegar hasta la duración total exacta.
            - Mantén narración/diálogo impactante pero conciso y prompts visuales ricos listos para copiar en herramientas de generación de video IA.
        """.trimIndent()

        val jsonString = runWithFallback { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }

        if (jsonString.isBlank()) {
            throw IllegalStateException("El modelo devolvió un plan vacío. Inténtalo de nuevo.")
        }

        return parseProductionPlan(
            jsonString = jsonString,
            projectType = projectType,
            durationLabel = durationLabel,
            aspectRatio = aspectRatio,
            genre = genre
        )
    }

    private fun parseProductionPlan(
        jsonString: String,
        projectType: VideoProjectType,
        durationLabel: String,
        aspectRatio: VideoAspectRatio,
        genre: VideoGenre
    ): VideoProductionPlan {
        val root = JSONObject(jsonString)
        val actsArray = root.getJSONArray("acts")
        val acts = mutableListOf<VideoAct>()

        for (i in 0 until actsArray.length()) {
            val actObj = actsArray.getJSONObject(i)
            val scenesArray = actObj.getJSONArray("scenes")
            val scenes = mutableListOf<VideoScene>()

            for (j in 0 until scenesArray.length()) {
                val sceneObj = scenesArray.getJSONObject(j)
                scenes.add(
                    VideoScene(
                        sceneNumber = sceneObj.optInt("sceneNumber", j + 1),
                        title = sceneObj.getString("title"),
                        timeRange = sceneObj.getString("timeRange"),
                        location = sceneObj.getString("location"),
                        cameraShot = sceneObj.getString("cameraShot"),
                        narrationOrDialogue = sceneObj.getString("narrationOrDialogue"),
                        visualPrompt = sceneObj.getString("visualPrompt")
                    )
                )
            }

            acts.add(
                VideoAct(
                    actNumber = actObj.optInt("actNumber", i + 1),
                    title = actObj.getString("title"),
                    timeRange = actObj.getString("timeRange"),
                    summary = actObj.getString("summary"),
                    scenes = scenes
                )
            )
        }

        return VideoProductionPlan(
            title = root.getString("title"),
            logline = root.getString("logline"),
            projectTypeLabel = projectType.label,
            totalDurationLabel = durationLabel,
            aspectRatioLabel = aspectRatio.ratioLabel,
            genreLabel = genre.label,
            visualStyle = root.getString("visualStyle"),
            musicMood = root.getString("musicMood"),
            acts = acts
        )
    }
}
