package com.example.ai

import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.ServerException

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
    "blaze",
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

fun isQuotaError(error: Exception): Boolean {
    if (error is QuotaExceededException) return true
    val message = error.message.orEmpty().lowercase()
    return QUOTA_HTTP_REGEX.containsMatchIn(message) ||
        QUOTA_PHRASES.any { phrase -> phrase in message }
}

fun isBillingError(error: Exception): Boolean {
    val message = error.message.orEmpty().lowercase()
    return BILLING_PHRASES.any { phrase -> phrase in message }
}

fun isTransientImageError(error: Exception): Boolean {
    if (error is QuotaExceededException) return true
    if (error is ServerException) {
        val message = error.message.orEmpty().lowercase()
        if ("app check" in message || NON_TRANSIENT_HTTP_REGEX.containsMatchIn(message)) {
            return false
        }
        if (isBillingError(error)) {
            return false
        }
        return TRANSIENT_HTTP_REGEX.containsMatchIn(message) ||
            TRANSIENT_PHRASES.any { phrase -> phrase in message }
    }
    return false
}

fun isAppCheckError(error: Exception): Boolean {
    val message = error.message.orEmpty().lowercase()
    return "app check" in message || "appcheck" in message
}

fun toChepeUserErrorMessage(
    error: Exception,
    defaultMessage: String,
    isImageGeneration: Boolean = false
): String {
    if (isAppCheckError(error)) {
        val raw = error.localizedMessage.orEmpty()
        return "Token de seguridad de Firebase App Check inválido. Si instalaste el APK fuera de AI Studio, asegúrate de usar la versión más reciente o registra este dispositivo en Firebase Console (App Check).${if (raw.isNotBlank()) "\nDetalle: $raw" else ""}"
    }
    if (isImageGeneration && (isQuotaError(error) || isBillingError(error))) {
        return "Se alcanzó el límite de cuota o facturación de Firebase para generar imágenes 3D. Esta función requiere el plan Blaze (pago por uso) en Firebase Console o esperar a que se restablezca tu cuota."
    }
    if (isQuotaError(error)) {
        return "Se agotó temporalmente la cuota de Firebase AI. Espera un momento a que se restablezca el límite de solicitudes o revisa el plan de tu proyecto en Firebase Console."
    }
    return error.localizedMessage ?: defaultMessage
}
