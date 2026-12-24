package com.example.ai

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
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

private const val TAG = "Chepe3dImageService"
private const val PRIMARY_IMAGE_MODEL_NAME = "gemini-nano-banana-2.1"
private const val FALLBACK_IMAGE_MODEL_NAME = "gemini-3.1-flash-lite-image"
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

    private val primaryImageModel: GenerativeModel by lazy {
        createImageModel(PRIMARY_IMAGE_MODEL_NAME)
    }

    private val fallbackImageModel: GenerativeModel by lazy {
        createImageModel(FALLBACK_IMAGE_MODEL_NAME)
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

    suspend fun generate3dAssetImage(
        description: String,
        category: GameAssetCategory,
        style: Game3dStyle,
        viewMode: Game3dViewMode,
        referenceBitmap: Bitmap? = null
    ): Pair<Bitmap, String> {
        val promptText = build3dGameAssetPrompt(
            description = description,
            category = category,
            style = style,
            viewMode = viewMode,
            hasReferenceImage = referenceBitmap != null
        )

        val response = try {
            requestImage(primaryImageModel, promptText, referenceBitmap)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientImageError(e)) {
                throw e
            }
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary 3D image model hit transient/quota error; falling back to lite model", e)
            requestImage(fallbackImageModel, promptText, referenceBitmap)
        }

        val imagePart = response.candidates
            .firstOrNull()
            ?.content
            ?.parts
            ?.filterIsInstance<ImagePart>()
            ?.firstOrNull()

        val generatedBitmap = imagePart?.image
            ?: throw IllegalStateException(
                "El modelo no devolvió ninguna imagen. Verifica la conexión o el plan de facturación de Firebase."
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
