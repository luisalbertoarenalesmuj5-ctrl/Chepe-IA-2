package com.example.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.Chepe3dImageService
import com.example.ai.Game3dStyle
import com.example.ai.Game3dViewMode
import com.example.ai.GameAssetCategory
import com.example.ai.Generated3dAsset
import com.example.ai.Model3dEngine
import com.example.ai.toChepeUserErrorMessage
import com.google.firebase.ai.type.QuotaExceededException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.roundToInt

private const val TAG = "Model3dStudioVM"
private const val MAX_REF_DIMENSION_PX = 1024

data class Model3dStudioState(
    val isGenerating: Boolean = false,
    val errorMessage: String? = null,
    val referenceBitmap: Bitmap? = null,
    val packAssets: List<Generated3dAsset> = emptyList(),
    val selectedAssetId: Long? = null,
    val lastSavedFileName: String? = null
) {
    val activeAsset: Generated3dAsset?
        get() = packAssets.find { it.id == selectedAssetId } ?: packAssets.firstOrNull()
}

class Model3dStudioViewModel(application: Application) : AndroidViewModel(application) {
    private val service = Chepe3dImageService()
    private val _uiState = MutableStateFlow(Model3dStudioState())
    val uiState: StateFlow<Model3dStudioState> = _uiState.asStateFlow()

    fun attachReferenceUri(uri: Uri) {
        viewModelScope.launch {
            try {
                val bitmap = withContext(Dispatchers.IO) {
                    decodeScaledBitmap(uri)
                }
                _uiState.update { it.copy(referenceBitmap = bitmap, errorMessage = null) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to load reference image", e)
                _uiState.update {
                    it.copy(errorMessage = "No se pudo cargar la imagen de referencia.")
                }
            }
        }
    }

    fun useAssetAsReference(asset: Generated3dAsset) {
        _uiState.update {
            it.copy(
                referenceBitmap = asset.bitmap,
                selectedAssetId = null,
                errorMessage = null
            )
        }
    }

    fun clearReference() {
        _uiState.update { it.copy(referenceBitmap = null) }
    }

    fun selectAsset(assetId: Long) {
        _uiState.update { it.copy(selectedAssetId = assetId, lastSavedFileName = null) }
    }

    fun showForm() {
        _uiState.update { it.copy(selectedAssetId = null, errorMessage = null) }
    }

    fun generateAsset(
        description: String,
        category: GameAssetCategory,
        style: Game3dStyle,
        viewMode: Game3dViewMode,
        engine: Model3dEngine = Model3dEngine.POLLINATIONS_FLUX
    ) {
        val cleaned = description.trim()
        val refBitmap = _uiState.value.referenceBitmap
        if (cleaned.isEmpty() && refBitmap == null) {
            _uiState.update {
                it.copy(errorMessage = "Describe tu modelo 3D o adjunta una imagen de referencia.")
            }
            return
        }
        if (refBitmap != null && !engine.supportsReferenceImage) {
            _uiState.update {
                it.copy(
                    errorMessage = "${engine.label} solo genera desde texto. Quita la imagen de referencia o elige Nano Banana 2.1, Pro o Lite."
                )
            }
            return
        }

        val effectiveDescription = cleaned.ifBlank {
            "Adapta esta imagen de referencia a un modelo 3D listo para paquete de videojuego."
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isGenerating = true, errorMessage = null, lastSavedFileName = null) }
            try {
                val (bitmap, promptUsed) = service.generate3dAssetImage(
                    description = effectiveDescription,
                    category = category,
                    style = style,
                    viewMode = viewMode,
                    engine = engine,
                    referenceBitmap = refBitmap
                )
                val newAsset = Generated3dAsset(
                    id = System.currentTimeMillis(),
                    title = effectiveDescription.take(36).let {
                        if (effectiveDescription.length > 36) "$it…" else it
                    },
                    description = effectiveDescription,
                    category = category,
                    style = style,
                    viewMode = viewMode,
                    bitmap = bitmap,
                    promptUsed = promptUsed,
                    engineLabel = engine.label
                )
                _uiState.update { current ->
                    current.copy(
                        isGenerating = false,
                        packAssets = listOf(newAsset) + current.packAssets,
                        selectedAssetId = newAsset.id,
                        errorMessage = null
                    )
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "3D asset image generation timed out after 60s", e)
                _uiState.update {
                    it.copy(
                        isGenerating = false,
                        errorMessage = "La generación tardó más de 60 segundos con ${engine.label}. Reintenta o cambia de motor."
                    )
                }
            } catch (e: QuotaExceededException) {
                Log.e(TAG, "Quota exceeded for image generation", e)
                _uiState.update {
                    it.copy(
                        isGenerating = false,
                        errorMessage = "Se alcanzó el límite de cuota de Firebase para ${engine.label}. Puedes cambiar a Flux (Gratis) o verificar el plan Blaze."
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "3D asset generation failed with ${engine.label}", e)
                val message = if (engine == Model3dEngine.POLLINATIONS_FLUX) {
                    e.localizedMessage
                        ?: "No se pudo generar la imagen con Flux (Gratis). Revisa tu conexión o prueba Nano Banana."
                } else {
                    toChepeUserErrorMessage(
                        error = e,
                        defaultMessage = "No se pudo generar la imagen 3D con ${engine.label}. Revisa la conexión, el plan Blaze o prueba Flux (Gratis).",
                        isImageGeneration = true
                    )
                }
                _uiState.update {
                    it.copy(
                        isGenerating = false,
                        errorMessage = message
                    )
                }
            }
        }
    }

    fun saveAssetToGallery(asset: Generated3dAsset, onSuccess: (String) -> Unit, onError: (String) -> Unit) {
        viewModelScope.launch {
            try {
                val fileName = service.saveAssetToGallery(
                    context = getApplication(),
                    bitmap = asset.bitmap,
                    fileBaseName = asset.title
                )
                _uiState.update { it.copy(lastSavedFileName = fileName) }
                onSuccess(fileName)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to save 3D asset to gallery", e)
                onError(e.localizedMessage ?: "No se pudo guardar la imagen en la galería.")
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun decodeScaledBitmap(uri: Uri): Bitmap {
        val resolver = getApplication<Application>().contentResolver
        val raw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(resolver, uri)
            ImageDecoder.decodeBitmap(source) { decoder, _, _ ->
                decoder.isMutableRequired = false
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        } else {
            MediaStore.Images.Media.getBitmap(resolver, uri)
        }
        val largest = max(raw.width, raw.height)
        if (largest <= MAX_REF_DIMENSION_PX) return raw
        val ratio = MAX_REF_DIMENSION_PX.toFloat() / largest.toFloat()
        val w = (raw.width * ratio).roundToInt().coerceAtLeast(1)
        val h = (raw.height * ratio).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(raw, w, h, true).also {
            if (it !== raw) raw.recycle()
        }
    }
}
