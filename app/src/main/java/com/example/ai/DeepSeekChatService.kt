package com.example.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.BuildConfig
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

private const val TAG = "DeepSeekChatService"
private const val DEEPSEEK_ENDPOINT = "https://api.deepseek.com/chat/completions"
private const val CONNECT_TIMEOUT_MS = 15_000
private const val READ_TIMEOUT_MS = 35_000
private const val TOTAL_TIMEOUT_MS = 45_000L
private const val MAX_HISTORY_TURNS = 16

enum class ChatAiProvider(
    val id: String,
    val label: String,
    val modelId: String?,
    val subtitle: String
) {
    CHEPE_IA(
        id = "chepe_ia",
        label = "Chepe IA",
        modelId = "qwen/qwen3.8-27b",
        subtitle = "GROQ_API_KEY · Ultra rápido (Groq)"
    ),
    GEMINI(
        id = "gemini",
        label = "Gemini",
        modelId = null,
        subtitle = "GEMINI_API_KEY · Texto e imágenes"
    ),
    CHATGPT(
        id = "chatgpt",
        label = "ChatGPT",
        modelId = "gpt-4.1-mini",
        subtitle = "OPENAI_API_KEY · Texto e imágenes"
    ),
    DEEPSEEK_CHAT(
        id = "deepseek_chat",
        label = "DeepSeek",
        modelId = "deepseek-chat",
        subtitle = "DEEPSEEK_API_KEY · Solo texto"
    ),
    DEEPSEEK_REASONER(
        id = "deepseek_reasoner",
        label = "DeepSeek R1",
        modelId = "deepseek-reasoner",
        subtitle = "DEEPSEEK_API_KEY · Razonamiento"
    ),
    MISTRAL(
        id = "mistral",
        label = "Mistral AI",
        modelId = "mistral-small-latest",
        subtitle = "MISTRAL_API_KEY · Texto e imágenes"
    ),
    NOMASK(
        id = "nomask",
        label = "NoMask AI",
        modelId = null,
        subtitle = "NOMASK_API_KEY · Todos los modelos"
    )
}

class DeepSeekChatService {

    private fun apiKey(): String = BuildConfig.DEEPSEEK_API_KEY.trim()

    fun isConfigured(): Boolean {
        val key = apiKey()
        return key.isNotBlank() &&
            key != "MY_DEEPSEEK_API_KEY" &&
            !key.startsWith("MY_")
    }

    suspend fun streamChatReply(
        provider: ChatAiProvider,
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
                    "Falta configurar DEEPSEEK_API_KEY en el panel de Secrets de AI Studio para usar ${provider.label}."
                )
            }
            if (attachedImage != null) {
                throw IllegalArgumentException(
                    "${provider.label} solo procesa texto. Quita la imagen adjunta o cambia a Gemini en Configuración para analizar imágenes."
                )
            }

            val modelId = provider.modelId ?: "deepseek-chat"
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

            val payload = JSONObject()
                .put("model", modelId)
                .put("stream", true)
                .put("messages", messages)

            val url = URL(DEEPSEEK_ENDPOINT)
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
                    Log.e(TAG, "DeepSeek HTTP $statusCode: $errorBody")
                    val apiMessage = runCatching {
                        JSONObject(errorBody).optJSONObject("error")?.optString("message").orEmpty()
                    }.getOrDefault("").ifBlank { errorBody.take(180) }

                    val friendly = when (statusCode) {
                        401, 403 -> "Clave DEEPSEEK_API_KEY inválida o sin autorización (HTTP $statusCode). Verifica Secrets en AI Studio."
                        402 -> "Tu cuenta de DeepSeek no tiene saldo suficiente (HTTP 402)."
                        429 -> "Se alcanzó el límite de solicitudes de DeepSeek (HTTP 429). Intenta de nuevo en unos momentos."
                        else -> "Error HTTP $statusCode de DeepSeek: $apiMessage"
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
                        } else if (!notifiedReasoning && !delta.isNull("reasoning_content")) {
                            val reasoning = delta.optString("reasoning_content")
                            if (reasoning.isNotEmpty()) {
                                notifiedReasoning = true
                                onPartialText("Razonando con ${provider.label}…")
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
}
