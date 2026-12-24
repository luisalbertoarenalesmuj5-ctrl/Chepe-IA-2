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

private const val TAG = "OpenAiChatService"
private const val OPENAI_ENDPOINT = "https://api.openai.com/v1/chat/completions"
private const val DEFAULT_OPENAI_MODEL = "gpt-4.1-mini"
private const val CONNECT_TIMEOUT_MS = 15_000
private const val READ_TIMEOUT_MS = 35_000
private const val TOTAL_TIMEOUT_MS = 45_000L
private const val MAX_HISTORY_TURNS = 16

class OpenAiChatService {

    private fun apiKey(): String = BuildConfig.OPENAI_API_KEY.trim()

    fun isConfigured(): Boolean {
        val key = apiKey()
        return key.isNotBlank() &&
            key != "MY_OPENAI_API_KEY" &&
            !key.startsWith("MY_")
    }

    suspend fun streamChatReply(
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
                    "Falta configurar OPENAI_API_KEY en el panel de Secrets de AI Studio para usar ChatGPT."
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
                .put("model", ChatAiProvider.CHATGPT.modelId ?: DEFAULT_OPENAI_MODEL)
                .put("stream", true)
                .put("messages", messages)

            val url = URL(OPENAI_ENDPOINT)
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
                    Log.e(TAG, "OpenAI HTTP $statusCode: $errorBody")
                    val apiMessage = runCatching {
                        JSONObject(errorBody).optJSONObject("error")?.optString("message").orEmpty()
                    }.getOrDefault("").ifBlank { errorBody.take(180) }

                    val friendly = when (statusCode) {
                        401, 403 -> "Clave OPENAI_API_KEY inválida o sin autorización (HTTP $statusCode). Verifica Secrets en AI Studio."
                        402 -> "Tu cuenta de OpenAI no tiene crédito suficiente (HTTP 402)."
                        429 -> "Se alcanzó el límite de solicitudes o cuota de OpenAI (HTTP 429). Revisa tu saldo o intenta más tarde."
                        else -> "Error HTTP $statusCode de ChatGPT (OpenAI): $apiMessage"
                    }
                    throw IOException(friendly)
                }

                val accumulated = StringBuilder()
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

                        val contentDelta = if (delta.isNull("content")) "" else delta.optString("content")
                        if (contentDelta.isNotEmpty()) {
                            accumulated.append(contentDelta)
                            onPartialText(accumulated.toString())
                        }
                    }
                }

                accumulated.toString()
            } finally {
                connection.disconnect()
            }
        }
    }

    private fun encodeBitmapAsBase64Jpeg(bitmap: Bitmap): String {
        val output = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 82, output)
        return Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP)
    }
}
