package com.example.ai

private val QUOTA_HTTP_REGEX = Regex("\\b429\\b")
private val TRANSIENT_HTTP_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_REGEX = Regex("\\b(?:400|401|403)\\b")

private val QUOTA_PHRASES = listOf(
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests"
)

private val BILLING_PHRASES = listOf(
    "billing",
    "pay-as-you-go",
    "payment required",
    "plan"
)

private val TRANSIENT_PHRASES = QUOTA_PHRASES + listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "deadline exceeded"
)

class GeminiApiException(
    val statusCode: Int,
    override val message: String
) : Exception(message)

fun isQuotaError(error: Exception): Boolean {
    if (error is GeminiApiException && error.statusCode == 429) return true
    val message = error.message.orEmpty().lowercase()
    return QUOTA_HTTP_REGEX.containsMatchIn(message) ||
        QUOTA_PHRASES.any { phrase -> phrase in message }
}

fun isBillingError(error: Exception): Boolean {
    val message = error.message.orEmpty().lowercase()
    return BILLING_PHRASES.any { phrase -> phrase in message }
}

fun isTransientImageError(error: Exception): Boolean {
    if (error is GeminiApiException) {
        if (error.statusCode in listOf(400, 401, 403, 404)) return false
        if (error.statusCode in listOf(429, 503, 504)) return true
    }
    val message = error.message.orEmpty().lowercase()
    if (NON_TRANSIENT_HTTP_REGEX.containsMatchIn(message) || isBillingError(error)) {
        return false
    }
    return TRANSIENT_HTTP_REGEX.containsMatchIn(message) ||
        TRANSIENT_PHRASES.any { phrase -> phrase in message }
}

fun toChepeUserErrorMessage(
    error: Exception,
    defaultMessage: String,
    isImageGeneration: Boolean = false
): String {
    if (error is GeminiApiException) {
        return when (error.statusCode) {
            401, 403 ->
                "Clave GEMINI_API_KEY inválida o sin autorización (HTTP ${error.statusCode}). Configúrala en el panel Secrets de AI Studio."
            429 ->
                if (isImageGeneration) {
                    "Se alcanzó el límite de cuota de Gemini para imágenes 3D (HTTP 429). Espera unos momentos o cambia a Flux (Gratis)."
                } else {
                    "Se alcanzó el límite de solicitudes de Gemini (HTTP 429). Espera un momento o cambia a ChatGPT, DeepSeek o Mistral AI."
                }
            else -> error.message
        }
    }
    if (isImageGeneration && (isQuotaError(error) || isBillingError(error))) {
        return "Se alcanzó el límite de cuota de Gemini para generar imágenes 3D. Espera unos momentos o cambia a Flux (Gratis)."
    }
    if (isQuotaError(error)) {
        return "Se agotó temporalmente la cuota de Gemini. Espera un momento o cambia a otro motor de IA."
    }
    return error.localizedMessage ?: defaultMessage
}
