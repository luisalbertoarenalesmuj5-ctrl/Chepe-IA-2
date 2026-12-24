package com.example.ai

import android.graphics.Bitmap
import android.os.SystemClock
import android.util.Base64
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
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

private const val TAG = "ChepeAiService"
private const val GEMINI_API_BASE = "https://generativelanguage.googleapis.com/v1beta/models"
private const val PRIMARY_MODEL_NAME = "gemini-3.5-flash-lite"
private const val FALLBACK_MODEL_NAME = "gemini-3.1-flash-lite"
private const val CONNECT_TIMEOUT_MS = 15_000
private const val READ_TIMEOUT_MS = 30_000
private const val TOTAL_TIMEOUT_MS = 35_000L
private const val PRIMARY_TIMEOUT_MS = 16_000L
private const val FALLBACK_TIMEOUT_MS = 19_000L
private const val MAX_HISTORY_TURNS = 16

data class ChatHistoryTurn(
    val role: String,
    val text: String
)

class ChepeAiService {

    private fun apiKey(): String = BuildConfig.GEMINI_API_KEY.trim()

    fun isConfigured(): Boolean {
        val key = apiKey()
        return key.isNotBlank() &&
            key != "MY_GEMINI_API_KEY" &&
            !key.startsWith("MY_")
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
        onFallbackStart: () -> Unit = {},
        block: suspend (String) -> T
    ): T = withTimeout(TOTAL_TIMEOUT_MS) {
        val startedAtMs = SystemClock.elapsedRealtime()
        try {
            return@withTimeout withTimeout(PRIMARY_TIMEOUT_MS) { block(PRIMARY_MODEL_NAME) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient failure; falling back", e)
        }
        currentCoroutineContext().ensureActive()
        val elapsedMs = SystemClock.elapsedRealtime() - startedAtMs
        val remainingMs = (TOTAL_TIMEOUT_MS - elapsedMs).coerceAtLeast(1_000L)
        val fallbackBudgetMs = minOf(FALLBACK_TIMEOUT_MS, remainingMs)
        onFallbackStart()
        return@withTimeout withTimeout(fallbackBudgetMs) { block(FALLBACK_MODEL_NAME) }
    }

    suspend fun streamChatReply(
        historyTurns: List<ChatHistoryTurn>,
        userPrompt: String,
        attachedImage: Bitmap?,
        specialty: ChepeSpecialty,
        onPartialText: (String) -> Unit
    ): String {
        val key = apiKey()
        if (!isConfigured()) {
            throw IllegalStateException(
                "Falta configurar GEMINI_API_KEY en el panel Secrets de AI Studio para usar Gemini. También puedes elegir ChatGPT, DeepSeek o Mistral AI en la barra superior."
            )
        }

        val effectivePrompt = buildString {
            if (specialty.contextHint.isNotBlank()) {
                append(specialty.contextHint)
                append("\n\n")
            }
            append(
                userPrompt.ifBlank {
                    if (attachedImage != null) {
                        "Analiza esta imagen y describe su contenido principal con claridad."
                    } else {
                        ""
                    }
                }
            )
        }

        val contents = JSONArray().apply {
            historyTurns.takeLast(MAX_HISTORY_TURNS).forEach { turn ->
                val geminiRole = if (turn.role == "model" || turn.role == "assistant") "model" else "user"
                put(
                    JSONObject()
                        .put("role", geminiRole)
                        .put("parts", JSONArray().put(JSONObject().put("text", turn.text)))
                )
            }

            val userParts = JSONArray().apply {
                if (attachedImage != null) {
                    val base64Jpeg = encodeBitmapAsBase64Jpeg(attachedImage)
                    put(
                        JSONObject().put(
                            "inline_data",
                            JSONObject()
                                .put("mime_type", "image/jpeg")
                                .put("data", base64Jpeg)
                        )
                    )
                }
                put(JSONObject().put("text", effectivePrompt))
            }
            put(
                JSONObject()
                    .put("role", "user")
                    .put("parts", userParts)
            )
        }

        val payload = JSONObject()
            .put(
                "system_instruction",
                JSONObject().put(
                    "parts",
                    JSONArray().put(JSONObject().put("text", ChepeSystemPrompt.OFFICIAL_INSTRUCTION))
                )
            )
            .put("contents", contents)

        return runWithFallback(
            onFallbackStart = { onPartialText("") }
        ) { modelName ->
            executeStreamingRequest(
                modelName = modelName,
                key = key,
                payload = payload,
                onPartialText = onPartialText
            )
        }
    }

    private suspend fun executeStreamingRequest(
        modelName: String,
        key: String,
        payload: JSONObject,
        onPartialText: (String) -> Unit
    ): String = withContext(Dispatchers.IO) {
        val url = URL("$GEMINI_API_BASE/$modelName:streamGenerateContent?alt=sse")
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
                Log.e(TAG, "Gemini HTTP $statusCode ($modelName): $errorBody")
                val apiMessage = runCatching {
                    JSONObject(errorBody).optJSONObject("error")?.optString("message").orEmpty()
                }.getOrDefault("").ifBlank { errorBody.take(180) }
                throw GeminiApiException(
                    statusCode = statusCode,
                    message = "Error HTTP $statusCode de Gemini: $apiMessage"
                )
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
                    val parts = chunkJson
                        .optJSONArray("candidates")
                        ?.optJSONObject(0)
                        ?.optJSONObject("content")
                        ?.optJSONArray("parts")
                        ?: continue

                    val chunkText = StringBuilder()
                    for (i in 0 until parts.length()) {
                        val part = parts.optJSONObject(i) ?: continue
                        val text = part.optString("text")
                        if (text.isNotEmpty() && !part.optBoolean("thought", false)) {
                            chunkText.append(text)
                        }
                    }

                    if (chunkText.isNotEmpty()) {
                        accumulated.append(chunkText)
                        onPartialText(accumulated.toString())
                    }
                }
            }

            accumulated.toString()
        } finally {
            connection.disconnect()
        }
    }

    private fun encodeBitmapAsBase64Jpeg(bitmap: Bitmap): String {
        val output = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 82, output)
        return Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP)
    }
}
