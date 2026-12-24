package com.example.ai

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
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
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.random.Random

private const val TAG = "Chepe3dImageService"
private const val GEMINI_API_BASE = "https://generativelanguage.googleapis.com/v1beta/models"
private const val NANO_BANANA_MODEL_NAME = "gemini-2.5-flash-image"
private const val PRO_IMAGE_MODEL_NAME = "gemini-3-pro-image-preview"
private const val LITE_IMAGE_MODEL_NAME = "gemini-2.5-flash-image"
private const val POLLINATIONS_BASE_URL = "https://image.pollinations.ai/prompt"
private const val POLLINATIONS_MAX_PROMPT_CHARS = 900
private const val POLLINATIONS_CONNECT_TIMEOUT_MS = 20_000
private const val POLLINATIONS_READ_TIMEOUT_MS = 60_000
private const val IMAGE_TIMEOUT_MS = 60_000L

class Chepe3dImageService {

    private fun apiKey(): String = BuildConfig.GEMINI_API_KEY.trim()

    fun isGeminiConfigured(): Boolean {
        val key = apiKey()
        return key.isNotBlank() &&
            key != "MY_GEMINI_API_KEY" &&
            !key.startsWith("MY_")
    }

    private fun modelNameForEngine(engine: Model3dEngine): String = when (engine) {
        Model3dEngine.GEMINI_PRO_IMAGE -> PRO_IMAGE_MODEL_NAME
        Model3dEngine.GEMINI_LITE_IMAGE -> LITE_IMAGE_MODEL_NAME
        Model3dEngine.GEMINI_NANO_BANANA,
        Model3dEngine.POLLINATIONS_FLUX -> NANO_BANANA_MODEL_NAME
    }

    private suspend fun requestGeminiImage(
        modelName: String,
        promptText: String,
        referenceBitmap: Bitmap?
    ): Bitmap = withTimeout(IMAGE_TIMEOUT_MS) {
        withContext(Dispatchers.IO) {
            val key = apiKey()
            if (!isGeminiConfigured()) {
                throw IllegalStateException(
                    "Falta configurar GEMINI_API_KEY en el panel Secrets de AI Studio para usar Nano Banana. También puedes usar Flux (Gratis, sin clave)."
                )
            }

            val parts = JSONArray().apply {
                if (referenceBitmap != null) {
                    val out = ByteArrayOutputStream()
                    referenceBitmap.compress(Bitmap.CompressFormat.JPEG, 85, out)
                    val base64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                    put(
                        JSONObject().put(
                            "inline_data",
                            JSONObject()
                                .put("mime_type", "image/jpeg")
                                .put("data", base64)
                        )
                    )
                }
                put(JSONObject().put("text", promptText))
            }

            val payload = JSONObject()
                .put(
                    "contents",
                    JSONArray().put(
                        JSONObject()
                            .put("role", "user")
                            .put("parts", parts)
                    )
                )
                .put(
                    "generationConfig",
                    JSONObject()
                        .put("responseModalities", JSONArray().put("IMAGE"))
                        .put("imageConfig", JSONObject().put("aspectRatio", "1:1"))
                )

            val url = URL("$GEMINI_API_BASE/$modelName:generateContent")
            if (!url.protocol.equals("https", ignoreCase = true)) {
                throw IOException("Solo se permiten conexiones HTTPS seguras.")
            }

            val connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = POLLINATIONS_CONNECT_TIMEOUT_MS
                readTimeout = POLLINATIONS_READ_TIMEOUT_MS
                doOutput = true
                setRequestProperty("x-goog-api-key", key)
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("Accept", "application/json")
            }

            try {
                connection.outputStream.use { out ->
                    out.write(payload.toString().toByteArray(Charsets.UTF_8))
                }

                val statusCode = connection.responseCode
                val responseBody = (if (statusCode in 200..299) connection.inputStream else connection.errorStream)
                    ?.bufferedReader(Charsets.UTF_8)
                    ?.use { it.readText() }
                    .orEmpty()

                if (statusCode !in 200..299) {
                    Log.e(TAG, "Gemini Image HTTP $statusCode ($modelName): $responseBody")
                    val apiMessage = runCatching {
                        JSONObject(responseBody).optJSONObject("error")?.optString("message").orEmpty()
                    }.getOrDefault("").ifBlank { responseBody.take(180) }
                    throw GeminiApiException(
                        statusCode = statusCode,
                        message = "Error HTTP $statusCode de Gemini Imagen: $apiMessage"
                    )
                }

                val root = JSONObject(responseBody)
                val responseParts = root
                    .optJSONArray("candidates")
                    ?.optJSONObject(0)
                    ?.optJSONObject("content")
                    ?.optJSONArray("parts")
                    ?: throw IllegalStateException(
                        "El modelo no devolvió ninguna imagen. Verifica tu clave GEMINI_API_KEY o prueba Flux (Gratis)."
                    )

                for (i in 0 until responseParts.length()) {
                    val part = responseParts.optJSONObject(i) ?: continue
                    val inlineData = part.optJSONObject("inlineData") ?: part.optJSONObject("inline_data") ?: continue
                    val base64Data = inlineData.optString("data")
                    if (base64Data.isNotBlank()) {
                        val bytes = Base64.decode(base64Data, Base64.DEFAULT)
                        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                        if (bitmap != null) {
                            return@withContext bitmap
                        }
                    }
                }

                throw IllegalStateException(
                    "El modelo no devolvió una imagen válida. Verifica tu clave GEMINI_API_KEY o prueba Flux (Gratis)."
                )
            } finally {
                connection.disconnect()
            }
        }
    }

    private suspend fun generateWithPollinationsFlux(promptText: String): Bitmap =
        withTimeout(IMAGE_TIMEOUT_MS) {
            withContext(Dispatchers.IO) {
                val compactPrompt = promptText
                    .replace(Regex("\\s+"), " ")
                    .trim()
                    .take(POLLINATIONS_MAX_PROMPT_CHARS)
                val encodedPrompt = URLEncoder.encode(compactPrompt, "UTF-8")
                    .replace("+", "%20")
                val seed = Random.nextInt(1, 999_999_999)
                val urlString =
                    "$POLLINATIONS_BASE_URL/$encodedPrompt?model=flux&width=1024&height=1024&seed=$seed&nologo=true&enhance=true"

                val url = URL(urlString)
                if (!url.protocol.equals("https", ignoreCase = true)) {
                    throw IOException("Solo se permiten conexiones HTTPS seguras.")
                }

                val connection = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = POLLINATIONS_CONNECT_TIMEOUT_MS
                    readTimeout = POLLINATIONS_READ_TIMEOUT_MS
                    setRequestProperty("Accept", "image/*")
                    instanceFollowRedirects = true
                }

                try {
                    val statusCode = connection.responseCode
                    if (statusCode !in 200..299) {
                        val errorText = connection.errorStream
                            ?.bufferedReader(Charsets.UTF_8)
                            ?.use { it.readText() }
                            .orEmpty()
                            .take(180)
                        Log.e(TAG, "Pollinations Flux HTTP $statusCode: $errorText")
                        val friendly = when (statusCode) {
                            429 -> "Flux (Gratis) alcanzó su límite temporal de solicitudes (HTTP 429). Espera unos segundos o prueba Nano Banana."
                            401, 402, 403 -> "Pollinations Flux rechazó la solicitud (HTTP $statusCode). Prueba con otro motor de IA."
                            else -> "Error HTTP $statusCode al generar la imagen con Flux (Gratis)."
                        }
                        throw IOException(friendly)
                    }

                    val imageBytes = connection.inputStream.use { it.readBytes() }
                    if (imageBytes.isEmpty()) {
                        throw IOException("Flux (Gratis) devolvió una respuesta vacía.")
                    }
                    BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size)
                        ?: throw IOException(
                            "Flux (Gratis) no devolvió una imagen válida. Reintenta o cambia a Nano Banana."
                        )
                } finally {
                    connection.disconnect()
                }
            }
        }

    suspend fun generate3dAssetImage(
        description: String,
        category: GameAssetCategory,
        style: Game3dStyle,
        viewMode: Game3dViewMode,
        engine: Model3dEngine = Model3dEngine.POLLINATIONS_FLUX,
        referenceBitmap: Bitmap? = null
    ): Pair<Bitmap, String> {
        if (engine == Model3dEngine.POLLINATIONS_FLUX) {
            if (referenceBitmap != null) {
                throw IllegalArgumentException(
                    "Flux (Gratis) solo genera imágenes desde texto. Quita la referencia o elige Nano Banana."
                )
            }
            val promptText = build3dGameAssetPrompt(
                description = description,
                category = category,
                style = style,
                viewMode = viewMode,
                hasReferenceImage = false
            )
            val bitmap = generateWithPollinationsFlux(promptText)
            return bitmap to promptText
        }

        val promptText = build3dGameAssetPrompt(
            description = description,
            category = category,
            style = style,
            viewMode = viewMode,
            hasReferenceImage = referenceBitmap != null
        )

        val primaryModelName = modelNameForEngine(engine)
        val generatedBitmap = try {
            requestGeminiImage(primaryModelName, promptText, referenceBitmap)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (primaryModelName == NANO_BANANA_MODEL_NAME || !isTransientImageError(e)) {
                throw e
            }
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "${engine.label} hit transient/quota error; falling back to $NANO_BANANA_MODEL_NAME", e)
            requestGeminiImage(NANO_BANANA_MODEL_NAME, promptText, referenceBitmap)
        }

        return generatedBitmap to promptText
    }

    suspend fun saveAssetToGallery(
        context: Context,
        bitmap: Bitmap,
        fileBaseName: String
    ): String = withContext(Dispatchers.IO) {
        val sanitized = fileBaseName
            .lowercase()
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .take(28)
            .ifBlank { "asset_3d" }
        val fileName = "chepe3d_${sanitized}_${System.currentTimeMillis()}.png"

        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(
                    MediaStore.Images.Media.RELATIVE_PATH,
                    "${Environment.DIRECTORY_PICTURES}/ChepeIA_3D"
                )
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }

        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("No se pudo crear el archivo en la galería.")

        try {
            resolver.openOutputStream(uri)?.use { stream ->
                if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)) {
                    throw IOException("No se pudo comprimir la imagen PNG.")
                }
            } ?: throw IOException("No se pudo abrir la galería para guardar la imagen.")

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val finishValues = ContentValues().apply {
                    put(MediaStore.Images.Media.IS_PENDING, 0)
                }
                resolver.update(uri, finishValues, null, null)
            }
            Log.d(TAG, "Saved 3D asset to gallery: $fileName")
            fileName
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
    }
}
