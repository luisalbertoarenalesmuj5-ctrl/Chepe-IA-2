package com.example.ai

import android.util.Log
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

private const val TAG = "MagicHourVideoService"
private const val MAGIC_HOUR_CREATE_URL = "https://api.magichour.ai/v1/text-to-video"
private const val MAGIC_HOUR_PROJECT_BASE_URL = "https://api.magichour.ai/v1/video-projects"
private const val CONNECT_TIMEOUT_MS = 20_000
private const val READ_TIMEOUT_MS = 30_000
private const val POLL_INTERVAL_MS = 5_000L
private const val MAX_POLL_DURATION_MS = 240_000L
private const val MAX_PROMPT_LENGTH = 2_000

enum class MagicHourResolution(val apiValue: String, val label: String) {
    SD_480P("480p", "480p"),
    HD_720P("720p", "720p")
}

class MagicHourVideoService {

    private fun apiKey(): String = BuildConfig.MAGIC_HOUR_API_KEY.trim()

    fun isConfigured(): Boolean {
        val key = apiKey()
        return key.isNotBlank() &&
            key != "MY_MAGIC_HOUR_API_KEY" &&
            !key.startsWith("MY_")
    }

    suspend fun generateVideo(
        prompt: String,
        durationSeconds: Int,
        resolution: MagicHourResolution,
        aspectRatio: String,
        onProgress: (statusLabel: String, taskId: String?) -> Unit
    ): VideoClipResult = withContext(Dispatchers.IO) {
        val key = apiKey()
        if (!isConfigured()) {
            throw IllegalStateException(
                "Falta configurar MAGIC_HOUR_API_KEY en el panel de Secrets de AI Studio para generar videos con Magic Hour."
            )
        }

        val cleanedPrompt = prompt.trim().take(MAX_PROMPT_LENGTH)
        if (cleanedPrompt.isEmpty()) {
            throw IllegalArgumentException("Escribe una descripción para generar el video.")
        }

        val safeRatio = when (aspectRatio) {
            "9:16", "1:1" -> aspectRatio
            else -> "16:9"
        }
        val safeSeconds = durationSeconds.coerceIn(3, 10)

        val payload = JSONObject().apply {
            put("name", "Chepe IA · ${cleanedPrompt.take(28)}")
            put("end_seconds", safeSeconds.toDouble())
            put("aspect_ratio", safeRatio)
            put("resolution", resolution.apiValue)
            put("style", JSONObject().put("prompt", cleanedPrompt))
        }

        onProgress("Enviando solicitud a Magic Hour…", null)
        val createText = executeRequest(
            urlString = MAGIC_HOUR_CREATE_URL,
            method = "POST",
            apiKey = key,
            bodyJson = payload.toString()
        )
        val createJson = JSONObject(createText)
        val projectId = createJson.optString("id").trim()
        if (projectId.isBlank()) {
            throw IOException("Magic Hour no devolvió un ID de proyecto válido.")
        }

        val encodedId = URLEncoder.encode(projectId, "UTF-8")
        val statusUrl = "$MAGIC_HOUR_PROJECT_BASE_URL/$encodedId"
        val coroutineCtx = currentCoroutineContext()

        onProgress("En cola en Magic Hour…", projectId)
        val startedAt = System.currentTimeMillis()
        while (System.currentTimeMillis() - startedAt < MAX_POLL_DURATION_MS) {
            delay(POLL_INTERVAL_MS)
            coroutineCtx.ensureActive()

            val statusText = executeRequest(
                urlString = statusUrl,
                method = "GET",
                apiKey = key,
                bodyJson = null
            )
            val statusJson = JSONObject(statusText)
            when (statusJson.optString("status").lowercase()) {
                "complete", "completed", "succeeded" -> {
                    val downloads = statusJson.optJSONArray("downloads")
                    val videoUrl = downloads?.optJSONObject(0)?.optString("url").orEmpty()
                    if (!videoUrl.startsWith("https://")) {
                        throw IOException(
                            "Magic Hour completó el renderizado pero no devolvió una URL HTTPS válida del video."
                        )
                    }
                    return@withContext VideoClipResult(
                        taskId = projectId,
                        videoUrl = videoUrl,
                        thumbnailUrl = null,
                        prompt = cleanedPrompt,
                        durationSeconds = safeSeconds,
                        resolution = resolution.label,
                        aspectRatio = safeRatio,
                        modelName = "Magic Hour"
                    )
                }
                "rendering", "processing" -> {
                    onProgress("Renderizando video en Magic Hour…", projectId)
                }
                "draft", "queued" -> {
                    onProgress("En cola en Magic Hour…", projectId)
                }
                "error", "failed", "canceled", "cancelled" -> {
                    val errObj = statusJson.optJSONObject("error")
                    val detail = errObj?.optString("message").orEmpty()
                        .ifBlank { statusJson.optString("message") }
                        .ifBlank { "Magic Hour no pudo renderizar este video." }
                    throw IOException(detail)
                }
            }
        }

        throw IOException(
            "El renderizado tardó más de 4 minutos en Magic Hour (ID $projectId). Intenta de nuevo en unos momentos."
        )
    }

    private fun executeRequest(
        urlString: String,
        method: String,
        apiKey: String,
        bodyJson: String?
    ): String {
        val url = URL(urlString)
        if (!url.protocol.equals("https", ignoreCase = true)) {
            throw IOException("Solo se permiten conexiones HTTPS seguras.")
        }

        val connection = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            setRequestProperty("Authorization", "Bearer $apiKey")
            setRequestProperty("Accept", "application/json")
            if (bodyJson != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            }
        }

        try {
            if (bodyJson != null) {
                connection.outputStream.use { output ->
                    output.write(bodyJson.toByteArray(Charsets.UTF_8))
                }
            }

            val statusCode = connection.responseCode
            val stream = if (statusCode in 200..299) {
                connection.inputStream
            } else {
                connection.errorStream
            }
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()

            if (statusCode !in 200..299) {
                Log.e(TAG, "Magic Hour HTTP $statusCode: $body")
                val detail = runCatching {
                    val json = JSONObject(body)
                    json.optString("message")
                        .ifBlank { json.optJSONObject("error")?.optString("message").orEmpty() }
                }.getOrDefault("").ifBlank { body.take(180) }

                val friendly = when (statusCode) {
                    401, 403 -> "Clave MAGIC_HOUR_API_KEY inválida o sin autorización (HTTP $statusCode). Verifica Secrets en AI Studio."
                    402 -> "Tu cuenta de Magic Hour no tiene créditos suficientes (HTTP 402)."
                    429 -> "Se alcanzó el límite de solicitudes de Magic Hour (HTTP 429). Espera unos segundos."
                    else -> "Error HTTP $statusCode de Magic Hour: $detail"
                }
                throw IOException(friendly)
            }
            return body
        } finally {
            connection.disconnect()
        }
    }
}
