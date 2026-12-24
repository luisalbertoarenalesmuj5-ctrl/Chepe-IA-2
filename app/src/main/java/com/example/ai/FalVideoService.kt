package com.example.ai

import android.util.Log
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

private const val TAG = "FalVideoService"
private const val FAL_QUEUE_BASE_URL = "https://queue.fal.run"
private const val CONNECT_TIMEOUT_MS = 20_000
private const val READ_TIMEOUT_MS = 30_000
private const val POLL_INTERVAL_MS = 4_000L
private const val MAX_POLL_DURATION_MS = 180_000L
private const val MAX_PROMPT_LENGTH = 2_000

enum class VideoAiProvider(val id: String, val label: String) {
    VIVIDEO("vivideo", "Vivideo AI"),
    FAL("fal", "fal.ai"),
    MAGIC_HOUR("magic_hour", "Magic Hour")
}

enum class FalVideoModelOption(val path: String, val label: String) {
    LTX_23("fal-ai/ltx-2.3-quality/text-to-video", "LTX 2.3"),
    KLING_O3("fal-ai/kling-video/o3/standard/text-to-video", "Kling O3")
}

class FalVideoService {

    private fun apiKey(): String = BuildConfig.FAL_KEY.trim()

    fun isConfigured(): Boolean {
        val key = apiKey()
        return key.isNotBlank() &&
            key != "MY_FAL_KEY" &&
            !key.startsWith("MY_")
    }

    suspend fun generateVideo(
        prompt: String,
        modelOption: FalVideoModelOption,
        durationSeconds: Int,
        aspectRatio: String,
        onProgress: (statusLabel: String, taskId: String?) -> Unit
    ): VideoClipResult = withContext(Dispatchers.IO) {
        val key = apiKey()
        if (!isConfigured()) {
            throw IllegalStateException(
                "Falta configurar FAL_KEY en el panel de Secrets de AI Studio para generar videos con fal.ai."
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

        val payload = JSONObject().apply {
            put("prompt", cleanedPrompt)
            put("aspect_ratio", safeRatio)
            if (modelOption == FalVideoModelOption.KLING_O3) {
                val safeDuration = if (durationSeconds >= 8) "10" else "5"
                put("duration", safeDuration)
            }
        }

        onProgress("Enviando solicitud a fal.ai (${modelOption.label})…", null)
        val submitText = executeRequest(
            urlString = "$FAL_QUEUE_BASE_URL/${modelOption.path}",
            method = "POST",
            apiKey = key,
            bodyJson = payload.toString()
        )
        val submitJson = JSONObject(submitText)
        val requestId = submitJson.optString("request_id")
        val statusUrl = submitJson.optString("status_url")
            .ifBlank { "$FAL_QUEUE_BASE_URL/${modelOption.path}/requests/$requestId/status" }
        val responseUrl = submitJson.optString("response_url")
            .ifBlank { "$FAL_QUEUE_BASE_URL/${modelOption.path}/requests/$requestId" }

        if (requestId.isBlank()) {
            throw IOException("fal.ai no devolvió un request_id válido.")
        }
        requireAllowedFalUrl(statusUrl)
        requireAllowedFalUrl(responseUrl)

        onProgress("En cola en fal.ai (${modelOption.label})…", requestId)
        val startedAt = System.currentTimeMillis()
        while (System.currentTimeMillis() - startedAt < MAX_POLL_DURATION_MS) {
            delay(POLL_INTERVAL_MS)
            val statusText = executeRequest(
                urlString = statusUrl,
                method = "GET",
                apiKey = key,
                bodyJson = null
            )
            val statusJson = JSONObject(statusText)
            when (statusJson.optString("status").uppercase()) {
                "COMPLETED" -> {
                    val resultText = executeRequest(
                        urlString = responseUrl,
                        method = "GET",
                        apiKey = key,
                        bodyJson = null
                    )
                    val resultJson = JSONObject(resultText)
                    val videoObj = resultJson.optJSONObject("video")
                    val videoUrl = videoObj?.optString("url").orEmpty()
                        .ifBlank { resultJson.optString("video_url") }
                    if (!videoUrl.startsWith("https://")) {
                        throw IOException("fal.ai completó la tarea pero no devolvió una URL HTTPS válida del video.")
                    }
                    return@withContext VideoClipResult(
                        taskId = requestId,
                        videoUrl = videoUrl,
                        thumbnailUrl = null,
                        prompt = cleanedPrompt,
                        durationSeconds = if (modelOption == FalVideoModelOption.KLING_O3) {
                            if (durationSeconds >= 8) 10 else 5
                        } else {
                            durationSeconds
                        },
                        resolution = "HD",
                        aspectRatio = safeRatio,
                        modelName = "fal/${modelOption.label}"
                    )
                }
                "IN_PROGRESS" -> onProgress("Renderizando video en fal.ai (${modelOption.label})…", requestId)
                "IN_QUEUE" -> {
                    val pos = statusJson.optInt("queue_position", -1)
                    val label = if (pos >= 0) {
                        "En cola en fal.ai (posición $pos)…"
                    } else {
                        "En cola en fal.ai (${modelOption.label})…"
                    }
                    onProgress(label, requestId)
                }
                "FAILED", "ERROR", "CANCELED", "CANCELLED" -> {
                    val detail = statusJson.optString("error")
                        .ifBlank { statusJson.optString("message") }
                        .ifBlank { "fal.ai no pudo renderizar este video." }
                    throw IOException(detail)
                }
            }
        }

        throw IOException(
            "El renderizado tardó más de 3 minutos en fal.ai (ID $requestId). Intenta de nuevo en unos momentos."
        )
    }

    private fun requireAllowedFalUrl(urlString: String) {
        val url = URL(urlString)
        val isHttps = url.protocol.equals("https", ignoreCase = true)
        val isFalHost = url.host.equals("queue.fal.run", ignoreCase = true) ||
            url.host.endsWith(".fal.run", ignoreCase = true)
        if (!isHttps || !isFalHost) {
            throw IOException("URL de estado inesperada recibida desde fal.ai.")
        }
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
            setRequestProperty("Authorization", "Key $apiKey")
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
                Log.e(TAG, "fal.ai HTTP $statusCode: $body")
                val detail = runCatching {
                    JSONObject(body).optString("detail")
                }.getOrDefault("").ifBlank { body.take(180) }

                val friendly = when (statusCode) {
                    401, 403 -> "Clave FAL_KEY inválida o sin autorización (HTTP $statusCode). Verifica FAL_KEY en Secrets de AI Studio."
                    402 -> "Tu cuenta de fal.ai no tiene créditos suficientes (HTTP 402)."
                    429 -> "Se alcanzó el límite temporal de solicitudes en fal.ai (HTTP 429)."
                    else -> "Error HTTP $statusCode de fal.ai: $detail"
                }
                throw IOException(friendly)
            }
            return body
        } finally {
            connection.disconnect()
        }
    }
}
