package com.example.ai

import android.graphics.Bitmap
import android.os.SystemClock
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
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

private const val TAG = "ChepeAiService"
private const val PRIMARY_MODEL_NAME = "gemini-4-hydrogen"
private const val FALLBACK_MODEL_NAME = "gemini-3.5-flash-lite"
private const val TOTAL_TIMEOUT_MS = 30_000L
private const val PRIMARY_TIMEOUT_MS = 12_000L
private const val FALLBACK_TIMEOUT_MS = 18_000L
private const val MAX_HISTORY_TURNS = 16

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

data class ChatHistoryTurn(
    val role: String,
    val text: String
)

class ChepeAiService {
    private val sharedSystemInstruction: Content by lazy {
        content { text(ChepeSystemPrompt.OFFICIAL_INSTRUCTION) }
    }

    private fun createModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            systemInstruction = sharedSystemInstruction,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    private val primaryModel: GenerativeModel by lazy {
        // gemini-4-hydrogen defaults to HIGH and rejects MINIMAL with HTTP 400; LOW keeps latency responsive.
        createModel(modelName = PRIMARY_MODEL_NAME, level = ThinkingLevel.LOW)
    }

    private val fallbackModel: GenerativeModel by lazy {
        createModel(modelName = FALLBACK_MODEL_NAME, level = ThinkingLevel.MINIMAL)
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
        onFallbackStart: () -> Unit = {},
        block: suspend (GenerativeModel) -> T
    ): T = withTimeout(TOTAL_TIMEOUT_MS) {
        val startedAtMs = SystemClock.elapsedRealtime()
        try {
            return@withTimeout withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient failure; falling back", e)
        }
        currentCoroutineContext().ensureActive()
        val elapsedMs = SystemClock.elapsedRealtime() - startedAtMs
        val remainingMs = (TOTAL_TIMEOUT_MS - elapsedMs).coerceAtLeast(1_000L)
        val fallbackBudgetMs = minOf(FALLBACK_TIMEOUT_MS, remainingMs)
        onFallbackStart()
        return@withTimeout withTimeout(fallbackBudgetMs) { block(fallbackModel) }
    }

    suspend fun streamChatReply(
        historyTurns: List<ChatHistoryTurn>,
        userPrompt: String,
        attachedImage: Bitmap?,
        specialty: ChepeSpecialty,
        onPartialText: (String) -> Unit
    ): String {
        val recentTurns = historyTurns.takeLast(MAX_HISTORY_TURNS)
        val sdkHistory = recentTurns.map { turn ->
            content(role = turn.role) {
                text(turn.text)
            }
        }

        val effectivePrompt = buildString {
            if (specialty.contextHint.isNotBlank()) {
                append(specialty.contextHint)
                append("\n\n")
            }
            append(userPrompt.ifBlank {
                if (attachedImage != null) {
                    "Analiza esta imagen y describe su contenido principal con claridad."
                } else {
                    ""
                }
            })
        }

        val userMessageContent = content("user") {
            if (attachedImage != null) {
                image(attachedImage)
            }
            text(effectivePrompt)
        }

        return runWithFallback(
            onFallbackStart = { onPartialText("") }
        ) { model ->
            val chat = model.startChat(history = sdkHistory)
            val accumulatedText = StringBuilder()
            chat.sendMessageStream(userMessageContent).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    accumulatedText.append(delta)
                    onPartialText(accumulatedText.toString())
                }
            }
            accumulatedText.toString()
        }
    }
}
