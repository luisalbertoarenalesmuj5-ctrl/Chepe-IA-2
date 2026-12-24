package com.example.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

private const val TAG = "GroqChatService"
private const val GROQ_ENDPOINT = "https://api.groq.com/openai/v1/chat/completions"
private const val PRIMARY_GROQ_MODEL = "qwen/qwen3.8-27b"
private const val FALLBACK_GROQ_MODEL = "openai/gpt-oss-120b"
private const val CONNECT_TIMEOUT_MS = 15_000
private const val READ_TIMEOUT_MS = 35_000
private const val TOTAL_TIMEOUT_MS = 45_000L
private const val MAX_HISTORY_TURNS = 16

class GroqChatService {

    private fun apiKey(): String = BuildConfig.GROQ_API_KEY.trim()

    fun isConfigured(): Boolean {
        val key = apiKey()
        return key.isNotBlank() &&
            key != "MY_GROQ_API_KEY" &&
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
                    "Falta configurar GROQ_API_KEY en el panel Secrets de AI Studio para activar Chepe IA (Groq)."
                )
            }
            if (attachedImage != null) {
                throw IllegalArgumentException(
                    "Chepe IA (Groq) solo procesa texto. Quita la imagen adjunta o cambia a Gemini para analizar imágenes."
                )
            }

            val messages = buildMessagesJson(
                historyTurns = historyTurns,
                userPrompt = userPrompt,
                specialty = specialty
            )

            try {
                executeStreamingCompletion(
                    apiKey = key,
                    modelId = ChatAiProvider.CHEPE_IA.modelId ?: PRIMARY_GROQ_MODEL,
                    messages = messages,
                    onPartialText = onPartialText
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: GroqTransientException) {
                currentCoroutineContext().ensureActive()
                Log.w(TAG, "Primary Groq model hit transient error (HTTP ${e.statusCode}); falling back to $FALLBACK_GROQ_MODEL", e)
                onPartialText("")
                executeStreamingCompletion(
                    apiKey = key,
                    modelId = FALLBACK_GROQ_MODEL,
                    messages = messages,
                    onPartialText = onPartialText
                )
            }
        }
    }

    private fun buildMessagesJson(
        historyTurns: List<ChatHistoryTurn>,
        userPrompt: String,
        specialty: ChepeSpecialty
    ): JSONArray = JSONArray().apply {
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
        val effectivePrompt = buildString {
            if (specialty.contextHint.isNotBlank()) {
                append(specialty.contextHint)
                append("\n\n")
            }
            append(userPrompt)
        }
        put(
            JSONObject()
                .put("role", "user")
                .put("content", effectivePrompt)
        )
    }

    private suspend fun executeStreamingCompletion(
        apiKey: String,
        modelId: String,
        messages: JSONArray,
        onPartialText: (String) -> Unit
    ): String {
        val payload = JSONObject()
            .put("model", modelId)
            .put("stream", true)
            .put("messages", messages)

        val url = URL(GROQ_ENDPOINT)
        if (!url.protocol.equals("https", ignoreCase = true)) {
            throw IOException("Solo se permiten conexiones HTTPS seguras.")
        }

        val connection = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            doOutput = true
            setRequestProperty("Authorization", "Bearer $apiKey")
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
                Log.e(TAG, "Groq HTTP $statusCode ($modelId): $errorBody")
                val apiMessage = runCatching {
                    JSONObject(errorBody).optJSONObject("error")?.optString("message").orEmpty()
                }.getOrDefault("").ifBlank { errorBody.take(180) }

                if (statusCode in listOf(404, 429, 503, 504)) {
                    throw GroqTransientException(
                        statusCode = statusCode,
                        message = "Error temporal o modelo no disponible en Chepe IA (Groq, HTTP $statusCode): $apiMessage"
                    )
                }

                val friendly = when (statusCode) {
                    401, 403 -> "Clave GROQ_API_KEY inválida o sin autorización (HTTP $statusCode). Verifica Secrets en AI Studio."
                    else -> "Error HTTP $statusCode de Chepe IA (Groq): $apiMessage"
                }
                throw IOException(friendly)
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

                    val contentDelta = if (delta.isNull("content")) "" else delta.optString("content")
                    if (contentDelta.isNotEmpty()) {
                        accumulated.append(contentDelta)
                        onPartialText(accumulated.toString())
                    } else if (!notifiedReasoning && !delta.isNull("reasoning") && delta.optString("reasoning").isNotEmpty()) {
                        notifiedReasoning = true
                        onPartialText("Razonando con Chepe IA…")
                    }
                }
            }

            return accumulated.toString()
        } finally {
            connection.disconnect()
        }
    }

    private class GroqTransientException(
        val statusCode: Int,
        override val message: String
    ) : IOException(message)
}
