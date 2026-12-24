package com.example.ui

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.ChepeVideoStudioService
import com.example.ai.FalVideoModelOption
import com.example.ai.FalVideoService
import com.example.ai.MagicHourResolution
import com.example.ai.MagicHourVideoService
import com.example.ai.VideoAiProvider
import com.example.ai.VideoAspectRatio
import com.example.ai.VideoClipResult
import com.example.ai.VideoGenre
import com.example.ai.VideoProductionPlan
import com.example.ai.VideoProjectType
import com.example.ai.VivideoResolution
import com.example.ai.VivideoService
import com.example.ai.toChepeUserErrorMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

private const val TAG = "VideoStudioViewModel"

sealed interface VideoStudioUiState {
    data object Idle : VideoStudioUiState
    data object Loading : VideoStudioUiState
    data class Success(val plan: VideoProductionPlan) : VideoStudioUiState
    data class Error(val message: String) : VideoStudioUiState
}

sealed interface VideoClipState {
    data object Idle : VideoClipState
    data class Generating(
        val statusMessage: String,
        val prompt: String,
        val taskId: String? = null
    ) : VideoClipState
    data class Success(
        val result: VideoClipResult,
        val isSaving: Boolean = false,
        val savedFileName: String? = null
    ) : VideoClipState
    data class Error(val message: String) : VideoClipState
}

class VideoStudioViewModel(application: Application) : AndroidViewModel(application) {

    private val scriptService = ChepeVideoStudioService()
    private val videoService = VivideoService()
    private val falVideoService = FalVideoService()
    private val magicHourVideoService = MagicHourVideoService()

    private val _uiState = MutableStateFlow<VideoStudioUiState>(VideoStudioUiState.Idle)
    val uiState: StateFlow<VideoStudioUiState> = _uiState.asStateFlow()

    private val _videoClipState = MutableStateFlow<VideoClipState>(VideoClipState.Idle)
    val videoClipState: StateFlow<VideoClipState> = _videoClipState.asStateFlow()

    val isVivideoConfigured: Boolean
        get() = videoService.isConfigured()

    val isFalConfigured: Boolean
        get() = falVideoService.isConfigured()

    val isMagicHourConfigured: Boolean
        get() = magicHourVideoService.isConfigured()

    private var activeClipJob: Job? = null

    fun generatePlan(
        idea: String,
        projectType: VideoProjectType,
        hours: Int,
        minutes: Int,
        genre: VideoGenre,
        aspectRatio: VideoAspectRatio
    ) {
        val cleanedIdea = idea.trim()
        if (cleanedIdea.isEmpty()) {
            _uiState.value = VideoStudioUiState.Error(
                "Escribe una idea o tema para tu video o película."
            )
            return
        }

        val totalMinutes = hours * 60 + minutes
        if (totalMinutes <= 0) {
            _uiState.value = VideoStudioUiState.Error(
                "Selecciona una duración mínima de 1 minuto."
            )
            return
        }

        viewModelScope.launch {
            _uiState.value = VideoStudioUiState.Loading
            try {
                val plan = scriptService.generateProductionPlan(
                    idea = cleanedIdea,
                    projectType = projectType,
                    hours = hours,
                    minutes = minutes,
                    genre = genre,
                    aspectRatio = aspectRatio
                )
                _uiState.value = VideoStudioUiState.Success(plan)
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Video plan generation timed out", e)
                _uiState.value = VideoStudioUiState.Error(
                    "La generación superó los 30 segundos. Intenta nuevamente o simplifica la idea."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to generate video production plan", e)
                _uiState.value = VideoStudioUiState.Error(
                    toChepeUserErrorMessage(
                        error = e,
                        defaultMessage = "No se pudo generar el plan de video. Intenta de nuevo."
                    )
                )
            }
        }
    }

    fun generateVideoClip(
        provider: VideoAiProvider,
        falModel: FalVideoModelOption,
        prompt: String,
        durationSeconds: Int,
        resolution: VivideoResolution,
        aspectRatio: VideoAspectRatio
    ) {
        val cleanedPrompt = prompt.trim()
        if (cleanedPrompt.isEmpty()) {
            _videoClipState.value = VideoClipState.Error(
                "Escribe una descripción de la escena para generar el video MP4."
            )
            return
        }

        val providerConfigured = when (provider) {
            VideoAiProvider.VIVIDEO -> videoService.isConfigured()
            VideoAiProvider.FAL -> falVideoService.isConfigured()
            VideoAiProvider.MAGIC_HOUR -> magicHourVideoService.isConfigured()
        }
        if (!providerConfigured) {
            val missingKeyMessage = when (provider) {
                VideoAiProvider.VIVIDEO ->
                    "Falta configurar VIVIDEO_API_KEY en el panel de Secrets de AI Studio para generar videos MP4 con Vivideo AI."
                VideoAiProvider.FAL ->
                    "Falta configurar FAL_KEY en el panel de Secrets de AI Studio para generar videos MP4 con fal.ai."
                VideoAiProvider.MAGIC_HOUR ->
                    "Falta configurar MAGIC_HOUR_API_KEY en el panel de Secrets de AI Studio para generar videos MP4 con Magic Hour."
            }
            _videoClipState.value = VideoClipState.Error(missingKeyMessage)
            return
        }

        activeClipJob?.cancel()
        activeClipJob = viewModelScope.launch {
            _videoClipState.value = VideoClipState.Generating(
                statusMessage = "Iniciando solicitud en ${provider.label}…",
                prompt = cleanedPrompt
            )
            try {
                val result = when (provider) {
                    VideoAiProvider.VIVIDEO -> videoService.generateVideo(
                        prompt = cleanedPrompt,
                        durationSeconds = durationSeconds,
                        resolution = resolution,
                        aspectRatio = aspectRatio.ratioLabel,
                        onProgress = { statusLabel, taskId ->
                            _videoClipState.value = VideoClipState.Generating(
                                statusMessage = statusLabel,
                                prompt = cleanedPrompt,
                                taskId = taskId
                            )
                        }
                    )
                    VideoAiProvider.FAL -> falVideoService.generateVideo(
                        prompt = cleanedPrompt,
                        modelOption = falModel,
                        durationSeconds = durationSeconds,
                        aspectRatio = aspectRatio.ratioLabel,
                        onProgress = { statusLabel, taskId ->
                            _videoClipState.value = VideoClipState.Generating(
                                statusMessage = statusLabel,
                                prompt = cleanedPrompt,
                                taskId = taskId
                            )
                        }
                    )
                    VideoAiProvider.MAGIC_HOUR -> magicHourVideoService.generateVideo(
                        prompt = cleanedPrompt,
                        durationSeconds = durationSeconds,
                        resolution = if (resolution == VivideoResolution.FULL_HD_1080P) {
                            MagicHourResolution.HD_720P
                        } else {
                            MagicHourResolution.SD_480P
                        },
                        aspectRatio = aspectRatio.ratioLabel,
                        onProgress = { statusLabel, taskId ->
                            _videoClipState.value = VideoClipState.Generating(
                                statusMessage = statusLabel,
                                prompt = cleanedPrompt,
                                taskId = taskId
                            )
                        }
                    )
                }
                _videoClipState.value = VideoClipState.Success(result = result)
            } catch (e: CancellationException) {
                _videoClipState.value = VideoClipState.Idle
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "${provider.label} generation failed", e)
                _videoClipState.value = VideoClipState.Error(
                    e.localizedMessage ?: "No se pudo generar el video en ${provider.label}."
                )
            }
        }
    }

    fun cancelClipGeneration() {
        activeClipJob?.cancel()
        activeClipJob = null
        _videoClipState.value = VideoClipState.Idle
    }

    fun saveVideoClipToGallery(
        result: VideoClipResult,
        onSuccess: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        val current = _videoClipState.value
        if (current is VideoClipState.Success && current.isSaving) return

        viewModelScope.launch {
            if (current is VideoClipState.Success) {
                _videoClipState.value = current.copy(isSaving = true)
            }
            try {
                val fileName = videoService.downloadVideoToGallery(
                    context = getApplication(),
                    videoUrl = result.videoUrl,
                    titleHint = result.prompt
                )
                val latest = _videoClipState.value
                if (latest is VideoClipState.Success) {
                    _videoClipState.value = latest.copy(isSaving = false, savedFileName = fileName)
                }
                onSuccess(fileName)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to save Vivideo MP4", e)
                val latest = _videoClipState.value
                if (latest is VideoClipState.Success) {
                    _videoClipState.value = latest.copy(isSaving = false)
                }
                onError(e.localizedMessage ?: "No se pudo guardar el video MP4 en la galería.")
            }
        }
    }

    fun resetVideoClipState() {
        _videoClipState.value = VideoClipState.Idle
    }

    fun resetToForm() {
        _uiState.value = VideoStudioUiState.Idle
    }
}
