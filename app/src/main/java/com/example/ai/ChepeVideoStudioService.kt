package com.example.ai

import android.os.SystemClock
import android.util.Log
import com.example.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

private const val TAG = "ChepeVideoStudioSvc"
private const val GEMINI_API_BASE = "https://generativelanguage.googleapis.com/v1beta/models"
private const val PRIMARY_MODEL_NAME = "gemini-3.5-flash-lite"
private const val FALLBACK_MODEL_NAME = "gemini-3.1-flash-lite"
private const val CONNECT_TIMEOUT_MS = 15_000
private const val READ_TIMEOUT_MS = 30_000
private const val TOTAL_TIMEOUT_MS = 35_000L
private const val PRIMARY_TIMEOUT_MS = 18_000L
private const val FALLBACK_TIMEOUT_MS = 17_000L

class ChepeVideoStudioService {

    private fun apiKey(): String = BuildConfig.GEMINI_API_KEY.trim()

    fun isConfigured(): Boolean {
        val key = apiKey()
        return key.isNotBlank() &&
            key != "MY_GEMINI_API_KEY" &&
            !key.startsWith("MY_")
    }

    private val systemPrompt = """
        Eres el director creativo y guionista del Estudio de Videos IA de CHEPE IA.
        Tu objetivo es diseñar guiones y escaletas de video o película en español,
        cuidando la exactitud de los códigos de tiempo (timeRange) para cubrir exactamente
        la duración solicitada (minutos u horas), con prompts de video claros y seguros.
        No promuevas contenido peligroso, violento explícito, sexual explícito ni ilegal.
        Responde exclusivamente con el JSON que cumple el esquema definido.
    """.trimIndent()

    private fun buildResponseSchema(): JSONObject {
        val sceneProps = JSONObject()
            .put("sceneNumber", JSONObject().put("type", "INTEGER").put("description", "Número consecutivo de escena"))
            .put("title", JSONObject().put("type", "STRING").put("description", "Título corto de la escena"))
            .put("timeRange", JSONObject().put("type", "STRING").put("description", "Rango de tiempo exacto"))
            .put("location", JSONObject().put("type", "STRING").put("description", "Locación y momento del día"))
            .put("cameraShot", JSONObject().put("type", "STRING").put("description", "Tipo de plano y movimiento de cámara"))
            .put("narrationOrDialogue", JSONObject().put("type", "STRING").put("description", "Narración o diálogo clave en español"))
            .put("visualPrompt", JSONObject().put("type", "STRING").put("description", "Prompt descriptivo listo para generadores de video IA"))

        val sceneSchema = JSONObject()
            .put("type", "OBJECT")
            .put("properties", sceneProps)
            .put(
                "required",
                JSONArray(listOf("sceneNumber", "title", "timeRange", "location", "cameraShot", "narrationOrDialogue", "visualPrompt"))
            )

        val actProps = JSONObject()
            .put("actNumber", JSONObject().put("type", "INTEGER").put("description", "Número de acto o capítulo"))
            .put("title", JSONObject().put("type", "STRING").put("description", "Título del acto o capítulo"))
            .put("timeRange", JSONObject().put("type", "STRING").put("description", "Rango de tiempo cubierto por este acto"))
            .put("summary", JSONObject().put("type", "STRING").put("description", "Resumen breve del arco narrativo del acto"))
            .put("scenes", JSONObject().put("type", "ARRAY").put("items", sceneSchema))

        val actSchema = JSONObject()
            .put("type", "OBJECT")
            .put("properties", actProps)
            .put("required", JSONArray(listOf("actNumber", "title", "timeRange", "summary", "scenes")))

        val planProps = JSONObject()
            .put("title", JSONObject().put("type", "STRING").put("description", "Título creativo del video o película"))
            .put("logline", JSONObject().put("type", "STRING").put("description", "Sinopsis ejecutiva de 1 a 2 oraciones"))
            .put("visualStyle", JSONObject().put("type", "STRING").put("description", "Dirección visual, iluminación y paleta de color"))
            .put("musicMood", JSONObject().put("type", "STRING").put("description", "Estilo musical y diseño sonoro"))
            .put("acts", JSONObject().put("type", "ARRAY").put("items", actSchema))

        return JSONObject()
            .put("type", "OBJECT")
            .put("properties", planProps)
            .put("required", JSONArray(listOf("title", "logline", "visualStyle", "musicMood", "acts")))
    }

    private fun isTransientFailure(e: Exception): Boolean {
        if (e is GeminiApiException) {
            return e.statusCode in listOf(429, 503, 504)
        }
        val msg = e.message.orEmpty().lowercase()
        return "429" in msg || "503" in msg || "504" in msg ||
            "overloaded" in msg || "unavailable" in msg || "quota" in msg
    }

    private suspend fun <T> runWithFallback(
        block: suspend (String) -> T
    ): T = withTimeout(TOTAL_TIMEOUT_MS) {
        val startedAtMs = SystemClock.elapsedRealtime()
        try {
            return@withTimeout withTimeout(PRIMARY_TIMEOUT_MS) { block(PRIMARY_MODEL_NAME) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary video studio model timed out; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary video studio model hit transient error; falling back", e)
        }
        currentCoroutineContext().ensureActive()
        val elapsedMs = SystemClock.elapsedRealtime() - startedAtMs
        val remainingMs = (TOTAL_TIMEOUT_MS - elapsedMs).coerceAtLeast(1_000L)
        return@withTimeout withTimeout(minOf(FALLBACK_TIMEOUT_MS, remainingMs)) { block(FALLBACK_MODEL_NAME) }
    }

    suspend fun generateProductionPlan(
        idea: String,
        projectType: VideoProjectType,
        hours: Int,
        minutes: Int,
        genre: VideoGenre,
        aspectRatio: VideoAspectRatio
    ): VideoProductionPlan {
        val key = apiKey()
        if (!isConfigured()) {
            throw IllegalStateException(
                "Falta configurar GEMINI_API_KEY en el panel Secrets de AI Studio para generar guiones con Gemini. También puedes generar videos MP4 directamente en la pestaña Clip IA."
            )
        }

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

        val payload = JSONObject()
            .put(
                "system_instruction",
                JSONObject().put(
                    "parts",
                    JSONArray().put(JSONObject().put("text", systemPrompt))
                )
            )
            .put(
                "contents",
                JSONArray().put(
                    JSONObject()
                        .put("role", "user")
                        .put("parts", JSONArray().put(JSONObject().put("text", prompt)))
                )
            )
            .put(
                "generationConfig",
                JSONObject()
                    .put("responseMimeType", "application/json")
                    .put("responseSchema", buildResponseSchema())
                    .put("maxOutputTokens", 8192)
            )

        val jsonString = runWithFallback { modelName ->
            executeGenerateJson(modelName = modelName, key = key, payload = payload)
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

    private suspend fun executeGenerateJson(
        modelName: String,
        key: String,
        payload: JSONObject
    ): String = withContext(Dispatchers.IO) {
        val url = URL("$GEMINI_API_BASE/$modelName:generateContent")
        if (!url.protocol.equals("https", ignoreCase = true)) {
            throw IOException("Solo se permiten conexiones HTTPS seguras.")
        }

        val connection = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            doOutput = true
            setRequestProperty("x-goog-api-key", key)
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            setRequestProperty("Accept", "application/json")
        }

        try {
            connection.outputStream.use { out ->
                out.write(payload.toString().toByteArray(Charsets.UTF_8))
            }

            val statusCode = connection.responseCode
            val responseBody = (if (statusCode in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader(Charsets.UTF_8)
                ?.use { it.readText() }
                .orEmpty()

            if (statusCode !in 200..299) {
                Log.e(TAG, "Gemini Video Studio HTTP $statusCode ($modelName): $responseBody")
                val apiMessage = runCatching {
                    JSONObject(responseBody).optJSONObject("error")?.optString("message").orEmpty()
                }.getOrDefault("").ifBlank { responseBody.take(180) }
                throw GeminiApiException(
                    statusCode = statusCode,
                    message = "Error HTTP $statusCode de Gemini: $apiMessage"
                )
            }

            val root = JSONObject(responseBody)
            val parts = root
                .optJSONArray("candidates")
                ?.optJSONObject(0)
                ?.optJSONObject("content")
                ?.optJSONArray("parts")
                ?: return@withContext ""

            val result = StringBuilder()
            for (i in 0 until parts.length()) {
                val part = parts.optJSONObject(i) ?: continue
                if (!part.optBoolean("thought", false)) {
                    result.append(part.optString("text"))
                }
            }
            result.toString()
        } finally {
            connection.disconnect()
        }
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
