package com.example.ai

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.ImagePart
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.random.Random

private const val TAG = "Chepe3dImageService"
private const val NANO_BANANA_MODEL_NAME = "gemini-nano-banana-2.1"
private const val PRO_IMAGE_MODEL_NAME = "gemini-3-pro-image"
private const val LITE_IMAGE_MODEL_NAME = "gemini-3.1-flash-lite-image"
private const val POLLINATIONS_BASE_URL = "https://image.pollinations.ai/prompt"
private const val POLLINATIONS_MAX_PROMPT_CHARS = 900
private const val POLLINATIONS_CONNECT_TIMEOUT_MS = 20_000
private const val POLLINATIONS_READ_TIMEOUT_MS = 60_000
private const val IMAGE_TIMEOUT_MS = 60_000L

class Chepe3dImageService {
    private fun createImageModel(modelName: String): GenerativeModel {
        // Minimal safe baseline omitting imageConfig -> reliable 1:1 1K (1024x1024) for game assets.
        val config = generationConfig {
            responseModalities = listOf(ResponseModality.IMAGE)
        }
        return Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = config
        )
    }

    private val nanoBananaModel: GenerativeModel by lazy {
        createImageModel(NANO_BANANA_MODEL_NAME)
    }

    private val proImageModel: GenerativeModel by lazy {
        createImageModel(PRO_IMAGE_MODEL_NAME)
    }

    private val liteImageModel: GenerativeModel by lazy {
        createImageModel(LITE_IMAGE_MODEL_NAME)
    }

    private fun modelForEngine(engine: Model3dEngine): GenerativeModel = when (engine) {
        Model3dEngine.GEMINI_PRO_IMAGE -> proImageModel
        Model3dEngine.GEMINI_LITE_IMAGE -> liteImageModel
        Model3dEngine.GEMINI_NANO_BANANA,
        Model3dEngine.POLLINATIONS_FLUX -> nanoBananaModel
    }

    private suspend fun requestImage(
        model: GenerativeModel,
        promptText: String,
        referenceBitmap: Bitmap?
    ) = withTimeout(IMAGE_TIMEOUT_MS) {
        if (referenceBitmap != null) {
            model.generateContent(
                content {
                    image(referenceBitmap)
                    text(promptText)
                }
            )
        } else {
            model.generateContent(promptText)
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
                    "Flux (Gratis) solo genera imágenes desde texto. Quita la referencia o elige Nano Banana 2.1, Pro o Lite."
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

        val primaryModel = modelForEngine(engine)
        val response = try {
            requestImage(primaryModel, promptText, referenceBitmap)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (engine == Model3dEngine.GEMINI_LITE_IMAGE || !isTransientImageError(e)) {
                throw e
            }
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "${engine.label} hit transient/quota error; falling back to lite model", e)
            requestImage(liteImageModel, promptText, referenceBitmap)
        }

        val imagePart = response.candidates
            .firstOrNull()
            ?.content
            ?.parts
            ?.filterIsInstance<ImagePart>()
            ?.firstOrNull()

        val generatedBitmap = imagePart?.image
            ?: throw IllegalStateException(
                "El modelo no devolvió ninguna imagen. Verifica la conexión, el plan Blaze de Firebase o prueba Flux (Gratis)."
            )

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
