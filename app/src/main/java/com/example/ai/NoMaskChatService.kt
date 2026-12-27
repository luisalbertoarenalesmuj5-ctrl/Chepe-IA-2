package com.example.ai

import android.graphics.Bitmap
import android.util.Base64
import android.util.Log
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

private const val TAG = "NoMaskChatService"
private const val NOMASK_BASE_URL = "https://api.nomask.ai/v1"
private const val CONNECT_TIMEOUT_MS = 15_000
private const val READ_TIMEOUT_MS = 40_000
private const val TOTAL_TIMEOUT_MS = 55_000L
private const val MAX_HISTORY_TURNS = 16

data class NoMaskModelInfo(
    val id: String,
    val displayName: String,
    val isImageModel: Boolean = false
)

class NoMaskChatService {

    private fun apiKey(): String = BuildConfig.NOMASK_API_KEY.trim()

    fun isConfigured(): Boolean {
        val key = apiKey()
        return key.isNotBlank() &&
            key != "MY_NOMASK_API_KEY" &&
            !key.startsWith("MY_")
    }

    suspend fun fetchModels(): List<NoMaskModelInfo> = withTimeout(20_000L) {
        withContext(Dispatchers.IO) {
            val key = apiKey()
            if (!isConfigured()) {
                throw IllegalStateException(
                    "Falta configurar NOMASK_API_KEY en el panel Secrets de AI Studio para cargar los modelos de NoMask AI."
                )
            }

            val url = URL("$NOMASK_BASE_URL/models")
            if (!url.protocol.equals("https", ignoreCase = true)) {
                throw IOException("Solo se permiten conexiones HTTPS seguras.")
            }

            val connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = 20_000
                setRequestProperty("Authorization", "Bearer $key")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "ChepeIA/1.0")
            }

            try {
                val statusCode = connection.responseCode
                val body = (if (statusCode in 200..299) connection.inputStream else connection.errorStream)
                    ?.bufferedReader(Charsets.UTF_8)
                    ?.use { it.readText() }
                    .orEmpty()

                if (statusCode !in 200..299) {
                    Log.e(TAG, "NoMask /models HTTP $statusCode: $body")
                    throw mapNoMaskHttpError(statusCode, body)
                }

                val dataArray = JSONObject(body).optJSONArray("data") ?: JSONArray()
                val parsed = mutableListOf<NoMaskModelInfo>()
                val seenIds = mutableSetOf<String>()

                for (i in 0 until dataArray.length()) {
                    val obj = dataArray.optJSONObject(i) ?: continue
                    val id = obj.optString("id").trim()
                    if (id.isBlank() || !seenIds.add(id)) continue

                    val name = obj.optString("name").trim()
                        .ifBlank { obj.optString("display_name").trim() }
                        .ifBlank { formatModelLabel(id) }

                    val modality = obj.optString("modality").lowercase()
                    val typeField = obj.optString("type").lowercase()
                    val outputModalities = obj.optJSONArray("output_modalities")
                    val outputsImage = if (outputModalities != null) {
                        (0 until outputModalities.length()).any {
                            outputModalities.optString(it).equals("image", ignoreCase = true)
                        }
                    } else {
                        false
                    }
                    val idLower = id.lowercase()
                    val isImage = outputsImage ||
                        "image" in typeField ||
                        modality.endsWith("->image") ||
                        "image" in idLower ||
                        "recraft" in idLower ||
                        "seedream" in idLower ||
                        "krea" in idLower

                    parsed.add(
                        NoMaskModelInfo(
                            id = id,
                            displayName = name,
                            isImageModel = isImage
                        )
                    )
                }

                if (parsed.isEmpty()) {
                    throw IOException("NoMask AI no devolvió modelos disponibles.")
                }

                // Chat models first (alphabetical), then image models.
                parsed.sortedWith(
                    compareBy<NoMaskModelInfo> { it.isImageModel }
                        .thenBy { it.displayName.lowercase() }
                )
            } finally {
                connection.disconnect()
            }
        }
    }

    suspend fun streamChatReply(
        modelId: String,
        historyTurns: List<ChatHistoryTurn>,
        userPrompt: String,
        attachedImage: Bitmap?,
        specialty: ChepeSpecialty,
        onPartialText: (String) -> Unit
    ): String = withTimeout(TOTAL_TIMEOUT_MS) {
        withContext(Dispatchers.IO) {
            val key = apiKey()
            if (!isConfigured()) {
                throw IllegalStateException(
                    "Falta configurar NOMASK_API_KEY en el panel Secrets de AI Studio para usar NoMask AI."
                )
            }
            if (modelId.isBlank()) {
                throw IllegalStateException(
                    "Selecciona un modelo de NoMask AI primero."
                )
            }

            val effectivePrompt = buildString {
                if (specialty.contextHint.isNotBlank()) {
                    append(specialty.contextHint)
                    append("\n\n")
                }
                append(userPrompt)
            }

            val messages = JSONArray().apply {
                put(
                    JSONObject()
                        .put("role", "system")
                        .put("content", ChepeSystemPrompt.OFFICIAL_INSTRUCTION)
                )
                historyTurns.takeLast(MAX_HISTORY_TURNS).forEach { turn ->
                    val role = if (turn.role == "model" || turn.role == "assistant") {
                        "assistant"
                    } else {
                        "user"
                    }
                    put(
                        JSONObject()
                            .put("role", role)
                            .put("content", turn.text)
                    )
                }

                if (attachedImage != null) {
                    val base64Jpeg = encodeBitmapAsBase64Jpeg(attachedImage)
                    val contentParts = JSONArray().apply {
                        put(
                            JSONObject()
                                .put("type", "text")
                                .put("text", effectivePrompt)
                        )
                        put(
                            JSONObject()
                                .put("type", "image_url")
                                .put(
                                    "image_url",
                                    JSONObject().put("url", "data:image/jpeg;base64,$base64Jpeg")
                                )
                        )
                    }
                    put(
                        JSONObject()
                            .put("role", "user")
                            .put("content", contentParts)
                    )
                } else {
                    put(
                        JSONObject()
                            .put("role", "user")
                            .put("content", effectivePrompt)
                    )
                }
            }

            val payload = JSONObject()
                .put("model", modelId)
                .put("stream", true)
                .put("messages", messages)

            val url = URL("$NOMASK_BASE_URL/chat/completions")
            if (!url.protocol.equals("https", ignoreCase = true)) {
                throw IOException("Solo se permiten conexiones HTTPS seguras.")
            }

            val connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                doOutput = true
                setRequestProperty("Authorization", "Bearer $key")
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("Accept", "text/event-stream")
                setRequestProperty("User-Agent", "ChepeIA/1.0")
            }

            try {
                connection.outputStream.use { out ->
                    out.write(payload.toString().toByteArray(Charsets.UTF_8))
                }

                val statusCode = connection.responseCode
                if (statusCode !in 200..299) {
                    val errorBody = connection.errorStream
                        ?.bufferedReader(Charsets.UTF_8)
                        ?.use { it.readText() }
                        .orEmpty()
                    Log.e(TAG, "NoMask HTTP $statusCode ($modelId): $errorBody")
                    throw mapNoMaskHttpError(statusCode, errorBody)
                }

                val accumulated = StringBuilder()
                var notifiedReasoning = false
                val coroutineCtx = currentCoroutineContext()

                connection.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                    while (true) {
                        coroutineCtx.ensureActive()
                        val rawLine = reader.readLine() ?: break
                        val line = rawLine.trim()
                        if (!line.startsWith("data:")) continue
                        val data = line.removePrefix("data:").trim()
                        if (data.isEmpty() || data == "[DONE]") break

                        val chunkJson = runCatching { JSONObject(data) }.getOrNull() ?: continue
                        val delta = chunkJson
                            .optJSONArray("choices")
                            ?.optJSONObject(0)
                            ?.optJSONObject("delta")
                            ?: continue

                        val contentDelta = when (val raw = delta.opt("content")) {
                            is String -> raw
                            is JSONArray -> buildString {
                                for (i in 0 until raw.length()) {
                                    val item = raw.optJSONObject(i)
                                    if (item != null) append(item.optString("text"))
                                }
                            }
                            else -> ""
                        }
                        if (contentDelta.isNotEmpty()) {
                            accumulated.append(contentDelta)
                            onPartialText(accumulated.toString())
                        } else if (!notifiedReasoning) {
                            val reasoning = delta.optString("reasoning")
                                .ifBlank { delta.optString("reasoning_content") }
                            if (reasoning.isNotEmpty()) {
                                notifiedReasoning = true
                                onPartialText("Razonando con NoMask AI ($modelId)…")
                            }
                        }
                    }
                }

                accumulated.toString()
            } finally {
                connection.disconnect()
            }
        }
    }

    private fun mapNoMaskHttpError(statusCode: Int, errorBody: String): IOException {
        val apiMessage = runCatching {
            val json = JSONObject(errorBody)
            json.optJSONObject("error")?.optString("message").orEmpty()
                .ifBlank { json.optString("message") }
        }.getOrDefault("").ifBlank { errorBody.take(180) }

        val friendly = when (statusCode) {
            401, 403 -> "Clave NOMASK_API_KEY inválida o sin autorización (HTTP $statusCode). Verifica Secrets en AI Studio."
            402 -> "Tu cuenta de NoMask AI no tiene saldo suficiente (HTTP 402): $apiMessage"
            404 -> "Modelo o ruta no disponible en NoMask AI (HTTP 404): $apiMessage"
            429 -> "Se alcanzó el límite de solicitudes de NoMask AI (HTTP 429). Espera unos segundos."
            else -> "Error HTTP $statusCode de NoMask AI: $apiMessage"
        }
        return IOException(friendly)
    }

    private fun formatModelLabel(id: String): String =
        id.substringAfterLast('/')
            .replace('-', ' ')
            .replace('_', ' ')
            .replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }

    private fun encodeBitmapAsBase64Jpeg(bitmap: Bitmap): String {
        val output = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 82, output)
        return Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP)
    }
}
