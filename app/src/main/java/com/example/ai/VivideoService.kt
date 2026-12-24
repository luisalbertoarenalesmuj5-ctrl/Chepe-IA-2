package com.example.ai

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

private const val TAG = "VivideoService"
private const val VIVIDEO_BASE_URL = "https://api.vivideo.ai/v1/videos"
private const val CONNECT_TIMEOUT_MS = 20_000
private const val READ_TIMEOUT_MS = 30_000
private const val DEFAULT_POLL_INTERVAL_MS = 5_000L
private const val MAX_POLL_DURATION_MS = 180_000L
private const val MAX_PROMPT_LENGTH = 2_000

enum class VivideoResolution(val id: String, val label: String) {
    HD_720P("720p", "720p"),
    FULL_HD_1080P("1080p", "1080p")
}

data class VideoClipResult(
    val taskId: String,
    val videoUrl: String,
    val thumbnailUrl: String?,
    val prompt: String,
    val durationSeconds: Int,
    val resolution: String,
    val aspectRatio: String,
    val modelName: String
)

class VivideoService {

    private fun apiKey(): String = BuildConfig.VIVIDEO_API_KEY.trim()

    fun isConfigured(): Boolean {
        val key = apiKey()
        return key.isNotBlank() &&
            key != "MY_VIVIDEO_API_KEY" &&
            !key.startsWith("MY_")
    }

    suspend fun generateVideo(
        prompt: String,
        durationSeconds: Int,
        resolution: VivideoResolution,
        aspectRatio: String,
        onProgress: (statusLabel: String, taskId: String?) -> Unit
    ): VideoClipResult = withContext(Dispatchers.IO) {
        val key = apiKey()
        if (!isConfigured()) {
            throw IllegalStateException(
                "Falta configurar VIVIDEO_API_KEY en el panel de Secrets de AI Studio."
            )
        }

        val cleanedPrompt = prompt.trim().take(MAX_PROMPT_LENGTH)
        if (cleanedPrompt.isEmpty()) {
            throw IllegalArgumentException("Escribe una descripción para generar el video.")
        }

        val safeDuration = when (durationSeconds) {
            4, 6, 8 -> durationSeconds
            else -> 8
        }
        val safeRatio = when (aspectRatio) {
            "9:16", "1:1" -> aspectRatio
            else -> "16:9"
        }

        onProgress("Enviando solicitud a Vivideo AI…", null)
        val created = createTask(
            apiKey = key,
            prompt = cleanedPrompt,
            durationSeconds = safeDuration,
            resolution = resolution.id,
            aspectRatio = safeRatio
        )

        if (created.immediateVideoUrl != null) {
            return@withContext VideoClipResult(
                taskId = created.taskId,
                videoUrl = created.immediateVideoUrl,
                thumbnailUrl = created.thumbnailUrl,
                prompt = cleanedPrompt,
                durationSeconds = safeDuration,
                resolution = resolution.id,
                aspectRatio = safeRatio,
                modelName = created.modelName
            )
        }

        onProgress("Procesando video en Vivideo AI…", created.taskId)
        val (videoUrl, thumbnailUrl, modelName) = pollTaskUntilComplete(
            apiKey = key,
            taskId = created.taskId,
            pollIntervalMs = created.pollIntervalMs,
            onProgress = onProgress
        )

        VideoClipResult(
            taskId = created.taskId,
            videoUrl = videoUrl,
            thumbnailUrl = thumbnailUrl,
            prompt = cleanedPrompt,
            durationSeconds = safeDuration,
            resolution = resolution.id,
            aspectRatio = safeRatio,
            modelName = modelName.ifBlank { created.modelName }
        )
    }

    private data class CreatedTask(
        val taskId: String,
        val pollIntervalMs: Long,
        val modelName: String,
        val immediateVideoUrl: String?,
        val thumbnailUrl: String?
    )

    private fun createTask(
        apiKey: String,
        prompt: String,
        durationSeconds: Int,
        resolution: String,
        aspectRatio: String
    ): CreatedTask {
        val payload = JSONObject().apply {
            put("mode", "manual")
            put("model", "veo31_fast")
            put("prompt", prompt)
            put("duration_seconds", durationSeconds)
            put("resolution", resolution)
            put("aspect_ratio", aspectRatio)
        }

        val responseText = executeRequest(
            urlString = VIVIDEO_BASE_URL,
            method = "POST",
            apiKey = apiKey,
            bodyJson = payload.toString(),
            idempotencyKey = UUID.randomUUID().toString()
        )

        val json = JSONObject(responseText)
        checkForErrorObject(json, 400)

        val taskId = json.optString("id")
        if (taskId.isBlank()) {
            throw IOException("Vivideo AI no devolvió un ID de video válido.")
        }

        val status = json.optString("status").lowercase()
        if (status == "preview") {
            throw IOException(
                "Tu cuenta gratuita de Vivideo devolvió solo una vista previa protegida. Activa un plan o créditos en Vivideo para descargar el MP4 completo."
            )
        }
        if (status == "failed" || status == "error") {
            val detail = json.optString("message")
                .ifBlank { "Vivideo AI no pudo iniciar la generación del video." }
            throw IOException(detail)
        }

        val immediateUrl = json.optString("video_url").takeIf { it.startsWith("https://") }
        val thumbUrl = json.optString("thumbnail_url").takeIf { it.startsWith("https://") }
        val pollSeconds = json.optLong("poll_interval_seconds", 5L).coerceIn(4L, 10L)
        val modelName = json.optString("model").ifBlank { "veo31_fast" }

        return CreatedTask(
            taskId = taskId,
            pollIntervalMs = pollSeconds * 1_000L,
            modelName = modelName,
            immediateVideoUrl = immediateUrl,
            thumbnailUrl = thumbUrl
        )
    }

    private suspend fun pollTaskUntilComplete(
        apiKey: String,
        taskId: String,
        pollIntervalMs: Long,
        onProgress: (statusLabel: String, taskId: String?) -> Unit
    ): Triple<String, String?, String> {
        val startedAt = System.currentTimeMillis()
        while (System.currentTimeMillis() - startedAt < MAX_POLL_DURATION_MS) {
            delay(pollIntervalMs)

            val responseText = executeRequest(
                urlString = "$VIVIDEO_BASE_URL/$taskId",
                method = "GET",
                apiKey = apiKey,
                bodyJson = null,
                idempotencyKey = null
            )

            val json = JSONObject(responseText)
            checkForErrorObject(json, 400)

            val status = json.optString("status").lowercase()
            val modelName = json.optString("model")

            when (status) {
                "completed", "succeeded", "success" -> {
                    val videoUrl = json.optString("video_url")
                        .ifBlank { json.optString("video_url_no_captions") }
                    val thumbUrl = json.optString("thumbnail_url")
                        .takeIf { it.startsWith("https://") }
                    if (!videoUrl.startsWith("https://")) {
                        throw IOException("Vivideo AI finalizó pero no devolvió una URL HTTPS válida del video.")
                    }
                    return Triple(videoUrl, thumbUrl, modelName)
                }
                "preview" -> {
                    throw IOException(
                        "Tu cuenta gratuita de Vivideo devolvió solo una vista previa protegida. Activa un plan o créditos en Vivideo para obtener el video completo."
                    )
                }
                "failed", "error", "canceled", "cancelled" -> {
                    val message = json.optString("message")
                        .ifBlank { json.optString("failure_reason") }
                        .ifBlank { "Vivideo AI no pudo renderizar este video. Revisa tus créditos o intenta con otra descripción." }
                    throw IOException(message)
                }
                "queued", "pending" -> onProgress("En cola en Vivideo AI…", taskId)
                else -> onProgress("Renderizando video en Vivideo AI…", taskId)
            }
        }

        throw IOException(
            "El renderizado tardó más de 3 minutos. Tu tarea sigue en Vivideo con ID $taskId; intenta consultar más tarde."
        )
    }

    private fun executeRequest(
        urlString: String,
        method: String,
        apiKey: String,
        bodyJson: String?,
        idempotencyKey: String?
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
            if (idempotencyKey != null) {
                setRequestProperty("Idempotency-Key", idempotencyKey)
            }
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
                Log.e(TAG, "Vivideo HTTP $statusCode: $body")
                val parsed = runCatching { JSONObject(body) }.getOrNull()
                if (parsed != null) {
                    checkForErrorObject(parsed, statusCode)
                }
                val fallbackMsg = body.take(180).ifBlank { "Sin detalles del servidor." }
                throw mapVivideoError(statusCode, "", "", fallbackMsg)
            }
            return body
        } finally {
            connection.disconnect()
        }
    }

    private fun checkForErrorObject(json: JSONObject, httpStatus: Int) {
        val errorObj = json.optJSONObject("error") ?: return
        val code = errorObj.optString("code")
        val kind = errorObj.optString("kind")
        val message = errorObj.optString("message").ifBlank { "Error de Vivideo AI." }
        throw mapVivideoError(httpStatus, code, kind, message)
    }

    private fun mapVivideoError(
        httpStatus: Int,
        code: String,
        kind: String,
        message: String
    ): IOException {
        val lowerCode = code.lowercase()
        val lowerKind = kind.lowercase()
        val lowerMsg = message.lowercase()

        return when {
            httpStatus == 402 ||
                "insufficient_credits" in lowerCode ||
                "billing" in lowerKind ||
                "credit" in lowerMsg && "require" in lowerMsg ||
                "balance" in lowerMsg ->
                IOException("Tu cuenta de Vivideo AI no tiene créditos suficientes ($message). Recarga créditos en app.vivideo.ai.")
            httpStatus == 401 || httpStatus == 403 || "auth" in lowerKind || "invalid_api_key" in lowerCode ->
                IOException("Clave VIVIDEO_API_KEY inválida o sin autorización (HTTP $httpStatus). Verifica tu clave en Secrets de AI Studio.")
            httpStatus == 429 || "rate_limit" in lowerCode ->
                IOException("Se alcanzó el límite temporal de solicitudes de Vivideo AI (HTTP 429). Espera unos minutos.")
            "moderation" in lowerKind || "policy" in lowerMsg || "safety" in lowerMsg ->
                IOException("Vivideo AI rechazó la descripción por políticas de seguridad: $message")
            else ->
                IOException("Error de Vivideo AI (${if (code.isNotBlank()) code else "HTTP $httpStatus"}): $message")
        }
    }

    suspend fun downloadVideoToGallery(
        context: Context,
        videoUrl: String,
        titleHint: String
    ): String = withContext(Dispatchers.IO) {
        if (!videoUrl.startsWith("https://")) {
            throw IOException("URL de video inválida (se requiere HTTPS).")
        }

        val sanitized = titleHint
            .lowercase()
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .take(28)
            .ifBlank { "clip" }
        val fileName = "chepe_vivideo_${sanitized}_${System.currentTimeMillis()}.mp4"

        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(
                    MediaStore.Video.Media.RELATIVE_PATH,
                    "${Environment.DIRECTORY_MOVIES}/ChepeIA_Videos"
                )
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
        }

        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("No se pudo crear el archivo MP4 en la galería.")

        val connection = (URL(videoUrl).openConnection() as HttpURLConnection).apply {
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = 60_000
            instanceFollowRedirects = true
        }

        try {
            val code = connection.responseCode
            if (code !in 200..299) {
                throw IOException("No se pudo descargar el video (HTTP $code).")
            }

            resolver.openOutputStream(uri)?.use { output ->
                connection.inputStream.use { input ->
                    input.copyTo(output, bufferSize = 8192)
                }
            } ?: throw IOException("No se pudo escribir el archivo MP4.")

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                resolver.update(
                    uri,
                    ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) },
                    null,
                    null
                )
            }
            Log.d(TAG, "Saved Vivideo MP4 to gallery: $fileName")
            fileName
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        } finally {
            connection.disconnect()
        }
    }
}
