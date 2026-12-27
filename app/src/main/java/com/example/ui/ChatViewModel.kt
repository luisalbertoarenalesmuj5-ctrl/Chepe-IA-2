package com.example.ui

import android.app.Application
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.ai.ChatAiProvider
import com.example.ai.ChatHistoryTurn
import com.example.ai.ChepeAiService
import com.example.ai.ChepeSpecialty
import com.example.ai.DeepSeekChatService
import com.example.ai.GroqChatService
import com.example.ai.MistralChatService
import com.example.ai.NoMaskChatService
import com.example.ai.NoMaskModelInfo
import com.example.ai.OpenAiChatService
import com.example.ai.toChepeUserErrorMessage
import com.example.data.ChatRepository
import com.example.data.local.ChepeDatabase
import com.example.data.local.ConversationEntity
import com.example.data.local.MessageEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val TAG = "ChatViewModel"

data class NoMaskModelsState(
    val models: List<NoMaskModelInfo> = emptyList(),
    val selectedModelId: String? = null,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val hasLoaded: Boolean = false
) {
    val chatModels: List<NoMaskModelInfo>
        get() = models.filter { !it.isImageModel }
    val imageModelCount: Int
        get() = models.count { it.isImageModel }
}

data class ChatUiState(
    val conversations: List<ConversationEntity> = emptyList(),
    val activeConversationId: Long? = null,
    val messages: List<MessageEntity> = emptyList(),
    val streamingText: String? = null,
    val isGenerating: Boolean = false,
    val selectedSpecialty: ChepeSpecialty = ChepeSpecialty.GENERAL,
    val pendingImagePath: String? = null,
    val isProcessingImage: Boolean = false,
    val errorMessage: String? = null,
    val canRetryLastTurn: Boolean = false,
    val isDarkTheme: Boolean = true,
    val selectedChatProvider: ChatAiProvider = ChatAiProvider.GEMINI,
    val isGroqConfigured: Boolean = false,
    val isGeminiConfigured: Boolean = false,
    val isDeepSeekConfigured: Boolean = false,
    val isOpenAiConfigured: Boolean = false,
    val isMistralConfigured: Boolean = false,
    val isNoMaskConfigured: Boolean = false,
    val noMaskModelsState: NoMaskModelsState = NoMaskModelsState()
)

class ChatViewModel(
    private val repository: ChatRepository,
    private val aiService: ChepeAiService,
    private val groqService: GroqChatService = GroqChatService(),
    private val deepSeekService: DeepSeekChatService = DeepSeekChatService(),
    private val openAiService: OpenAiChatService = OpenAiChatService(),
    private val mistralService: MistralChatService = MistralChatService(),
    private val noMaskService: NoMaskChatService = NoMaskChatService()
) : ViewModel() {

    private val activeConversationIdFlow = MutableStateFlow<Long?>(null)
    private val streamingTextFlow = MutableStateFlow<String?>(null)
    private val isGeneratingFlow = MutableStateFlow(false)
    private val selectedSpecialtyFlow = MutableStateFlow(ChepeSpecialty.GENERAL)
    private val pendingImagePathFlow = MutableStateFlow<String?>(null)
    private val isProcessingImageFlow = MutableStateFlow(false)
    private val errorMessageFlow = MutableStateFlow<String?>(null)
    private val canRetryFlow = MutableStateFlow(false)
    private val isDarkThemeFlow = MutableStateFlow(true)
    private val selectedChatProviderFlow = MutableStateFlow(ChatAiProvider.GEMINI)
    private val noMaskModelsFlow = MutableStateFlow(NoMaskModelsState())

    private var activeGenerationJob: Job? = null

    @OptIn(ExperimentalCoroutinesApi::class)
    private val activeMessagesFlow = activeConversationIdFlow
        .flatMapLatest { conversationId ->
            if (conversationId == null) {
                flowOf(emptyList())
            } else {
                repository.observeMessages(conversationId)
            }
        }

    val uiState: StateFlow<ChatUiState> = combine(
        repository.conversations,
        activeConversationIdFlow,
        activeMessagesFlow,
        streamingTextFlow,
        isGeneratingFlow,
        selectedSpecialtyFlow,
        pendingImagePathFlow,
        isProcessingImageFlow,
        errorMessageFlow,
        canRetryFlow,
        isDarkThemeFlow,
        selectedChatProviderFlow,
        noMaskModelsFlow
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        ChatUiState(
            conversations = values[0] as List<ConversationEntity>,
            activeConversationId = values[1] as Long?,
            messages = values[2] as List<MessageEntity>,
            streamingText = values[3] as String?,
            isGenerating = values[4] as Boolean,
            selectedSpecialty = values[5] as ChepeSpecialty,
            pendingImagePath = values[6] as String?,
            isProcessingImage = values[7] as Boolean,
            errorMessage = values[8] as String?,
            canRetryLastTurn = values[9] as Boolean,
            isDarkTheme = values[10] as Boolean,
            selectedChatProvider = values[11] as ChatAiProvider,
            isGroqConfigured = groqService.isConfigured(),
            isGeminiConfigured = aiService.isConfigured(),
            isDeepSeekConfigured = deepSeekService.isConfigured(),
            isOpenAiConfigured = openAiService.isConfigured(),
            isMistralConfigured = mistralService.isConfigured(),
            isNoMaskConfigured = noMaskService.isConfigured(),
            noMaskModelsState = values[12] as NoMaskModelsState
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = ChatUiState(
            isGroqConfigured = groqService.isConfigured(),
            isGeminiConfigured = aiService.isConfigured(),
            isDeepSeekConfigured = deepSeekService.isConfigured(),
            isOpenAiConfigured = openAiService.isConfigured(),
            isMistralConfigured = mistralService.isConfigured(),
            isNoMaskConfigured = noMaskService.isConfigured()
        )
    )

    fun toggleTheme() {
        isDarkThemeFlow.value = !isDarkThemeFlow.value
    }

    fun setDarkTheme(dark: Boolean) {
        isDarkThemeFlow.value = dark
    }

    fun selectChatProvider(provider: ChatAiProvider) {
        selectedChatProviderFlow.value = provider
        if (provider == ChatAiProvider.NOMASK && !noMaskModelsFlow.value.hasLoaded && !noMaskModelsFlow.value.isLoading) {
            loadNoMaskModels()
        }
    }

    fun selectNoMaskModel(modelId: String) {
        noMaskModelsFlow.value = noMaskModelsFlow.value.copy(selectedModelId = modelId)
    }

    fun loadNoMaskModels(forceRefresh: Boolean = false) {
        if (noMaskModelsFlow.value.isLoading) return
        if (!forceRefresh && noMaskModelsFlow.value.hasLoaded && noMaskModelsFlow.value.models.isNotEmpty()) return
        if (!noMaskService.isConfigured()) {
            noMaskModelsFlow.value = NoMaskModelsState(
                errorMessage = "Agrega NOMASK_API_KEY en el panel Secrets de AI Studio para cargar todos los modelos de NoMask AI."
            )
            return
        }
        viewModelScope.launch {
            noMaskModelsFlow.value = noMaskModelsFlow.value.copy(isLoading = true, errorMessage = null)
            try {
                val models = noMaskService.fetchModels()
                val chatModels = models.filter { !it.isImageModel }
                val previousId = noMaskModelsFlow.value.selectedModelId
                val nextSelected = chatModels.find { it.id == previousId }?.id
                    ?: chatModels.firstOrNull()?.id
                    ?: models.firstOrNull()?.id
                noMaskModelsFlow.value = NoMaskModelsState(
                    models = models,
                    selectedModelId = nextSelected,
                    isLoading = false,
                    errorMessage = null,
                    hasLoaded = true
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to load NoMask models", e)
                noMaskModelsFlow.value = noMaskModelsFlow.value.copy(
                    isLoading = false,
                    errorMessage = e.localizedMessage ?: "No se pudieron cargar los modelos de NoMask AI.",
                    hasLoaded = false
                )
            }
        }
    }

    fun selectSpecialty(specialty: ChepeSpecialty) {
        selectedSpecialtyFlow.value = specialty
        val currentId = activeConversationIdFlow.value
        if (currentId != null) {
            viewModelScope.launch {
                repository.updateConversationSpecialty(currentId, specialty)
            }
        }
    }

    fun startNewConversation() {
        activeGenerationJob?.cancel()
        activeGenerationJob = null
        activeConversationIdFlow.value = null
        streamingTextFlow.value = null
        isGeneratingFlow.value = false
        pendingImagePathFlow.value = null
        errorMessageFlow.value = null
        canRetryFlow.value = false
        selectedSpecialtyFlow.value = ChepeSpecialty.GENERAL
    }

    fun selectConversation(conversationId: Long) {
        if (activeConversationIdFlow.value == conversationId) return
        activeGenerationJob?.cancel()
        activeGenerationJob = null
        streamingTextFlow.value = null
        isGeneratingFlow.value = false
        pendingImagePathFlow.value = null
        errorMessageFlow.value = null
        canRetryFlow.value = false
        activeConversationIdFlow.value = conversationId

        viewModelScope.launch {
            val conversation = repository.getConversation(conversationId)
            if (conversation != null) {
                val matched = ChepeSpecialty.entries.find { it.id == conversation.specialtyId }
                    ?: ChepeSpecialty.GENERAL
                selectedSpecialtyFlow.value = matched
            }
        }
    }

    fun deleteConversation(conversationId: Long) {
        viewModelScope.launch {
            if (activeConversationIdFlow.value == conversationId) {
                startNewConversation()
            }
            repository.deleteConversation(conversationId)
        }
    }

    fun clearAllConversations() {
        viewModelScope.launch {
            startNewConversation()
            repository.clearAllConversations()
        }
    }

    fun attachImage(uri: Uri) {
        viewModelScope.launch {
            isProcessingImageFlow.value = true
            errorMessageFlow.value = null
            try {
                val path = repository.persistCompressedImage(uri)
                pendingImagePathFlow.value = path
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to process selected image", e)
                errorMessageFlow.value = "No se pudo cargar la imagen seleccionada. Intenta con otra."
            } finally {
                isProcessingImageFlow.value = false
            }
        }
    }

    fun clearAttachedImage() {
        pendingImagePathFlow.value = null
    }

    fun dismissError() {
        errorMessageFlow.value = null
        canRetryFlow.value = false
    }

    fun sendMessage(rawPrompt: String, overrideSpecialty: ChepeSpecialty? = null) {
        if (isGeneratingFlow.value) return
        val promptText = rawPrompt.trim()
        val imagePath = pendingImagePathFlow.value
        if (promptText.isEmpty() && imagePath == null) return

        val specialty = overrideSpecialty ?: selectedSpecialtyFlow.value
        selectedSpecialtyFlow.value = specialty
        pendingImagePathFlow.value = null
        errorMessageFlow.value = null
        canRetryFlow.value = false

        activeGenerationJob = viewModelScope.launch {
            isGeneratingFlow.value = true
            streamingTextFlow.value = null

            try {
                val conversationId = activeConversationIdFlow.value ?: repository.createConversation(
                    firstPrompt = promptText,
                    specialty = specialty,
                    hasImage = imagePath != null
                ).also { newId ->
                    activeConversationIdFlow.value = newId
                }

                val priorMessages = repository.getMessages(conversationId)
                    .filter { !it.isError && it.text.isNotBlank() }
                    .map { msg -> ChatHistoryTurn(role = msg.role, text = msg.text) }

                val userVisibleText = promptText.ifBlank {
                    "Analiza esta imagen y describe su contenido principal."
                }
                repository.saveMessage(
                    conversationId = conversationId,
                    role = "user",
                    text = userVisibleText,
                    imagePath = imagePath
                )

                executeInference(
                    conversationId = conversationId,
                    historyTurns = priorMessages,
                    userPrompt = userVisibleText,
                    imagePath = imagePath,
                    specialty = specialty
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Unexpected error preparing message", e)
                errorMessageFlow.value = e.localizedMessage ?: "No se pudo enviar tu mensaje."
                canRetryFlow.value = false
            } finally {
                isGeneratingFlow.value = false
                streamingTextFlow.value = null
            }
        }
    }

    fun retryLastMessage() {
        if (isGeneratingFlow.value) return
        val conversationId = activeConversationIdFlow.value ?: return
        errorMessageFlow.value = null
        canRetryFlow.value = false

        activeGenerationJob = viewModelScope.launch {
            isGeneratingFlow.value = true
            streamingTextFlow.value = null

            try {
                val allMessages = repository.getMessages(conversationId)
                val lastUserIndex = allMessages.indexOfLast { it.role == "user" }
                if (lastUserIndex == -1) {
                    errorMessageFlow.value = "No hay ningún mensaje previo para reintentar."
                    return@launch
                }

                val lastUserMsg = allMessages[lastUserIndex]
                val historyTurns = allMessages
                    .take(lastUserIndex)
                    .filter { !it.isError && it.text.isNotBlank() }
                    .map { ChatHistoryTurn(role = it.role, text = it.text) }

                executeInference(
                    conversationId = conversationId,
                    historyTurns = historyTurns,
                    userPrompt = lastUserMsg.text,
                    imagePath = lastUserMsg.imagePath,
                    specialty = selectedSpecialtyFlow.value
                )
            } catch (e: CancellationException) {
                throw e
            } finally {
                isGeneratingFlow.value = false
                streamingTextFlow.value = null
            }
        }
    }

    private suspend fun executeInference(
        conversationId: Long,
        historyTurns: List<ChatHistoryTurn>,
        userPrompt: String,
        imagePath: String?,
        specialty: ChepeSpecialty
    ) {
        try {
            val bitmap = if (imagePath != null) {
                repository.loadBitmapFromPath(imagePath)
            } else {
                null
            }

            val activeProvider = selectedChatProviderFlow.value
            val fullReply = when (activeProvider) {
                ChatAiProvider.CHEPE_IA -> groqService.streamChatReply(
                    historyTurns = historyTurns,
                    userPrompt = userPrompt,
                    attachedImage = bitmap,
                    specialty = specialty,
                    onPartialText = { partial ->
                        streamingTextFlow.value = partial.ifEmpty { null }
                    }
                )
                ChatAiProvider.GEMINI -> aiService.streamChatReply(
                    historyTurns = historyTurns,
                    userPrompt = userPrompt,
                    attachedImage = bitmap,
                    specialty = specialty,
                    onPartialText = { partial ->
                        streamingTextFlow.value = partial.ifEmpty { null }
                    }
                )
                ChatAiProvider.CHATGPT -> openAiService.streamChatReply(
                    historyTurns = historyTurns,
                    userPrompt = userPrompt,
                    attachedImage = bitmap,
                    specialty = specialty,
                    onPartialText = { partial ->
                        streamingTextFlow.value = partial.ifEmpty { null }
                    }
                )
                ChatAiProvider.DEEPSEEK_CHAT,
                ChatAiProvider.DEEPSEEK_REASONER -> deepSeekService.streamChatReply(
                    provider = activeProvider,
                    historyTurns = historyTurns,
                    userPrompt = userPrompt,
                    attachedImage = bitmap,
                    specialty = specialty,
                    onPartialText = { partial ->
                        streamingTextFlow.value = partial.ifEmpty { null }
                    }
                )
                ChatAiProvider.MISTRAL -> mistralService.streamChatReply(
                    historyTurns = historyTurns,
                    userPrompt = userPrompt,
                    attachedImage = bitmap,
                    specialty = specialty,
                    onPartialText = { partial ->
                        streamingTextFlow.value = partial.ifEmpty { null }
                    }
                )
                ChatAiProvider.NOMASK -> {
                    val activeModelId = noMaskModelsFlow.value.selectedModelId
                        ?: throw IllegalStateException(
                            "Primero carga y selecciona un modelo de NoMask AI."
                        )
                    noMaskService.streamChatReply(
                        modelId = activeModelId,
                        historyTurns = historyTurns,
                        userPrompt = userPrompt,
                        attachedImage = bitmap,
                        specialty = specialty,
                        onPartialText = { partial ->
                            streamingTextFlow.value = partial.ifEmpty { null }
                        }
                    )
                }
            }
            bitmap?.recycle()

            if (fullReply.isNotBlank()) {
                repository.saveMessage(
                    conversationId = conversationId,
                    role = "model",
                    text = fullReply.trim()
                )
                repository.updateConversationAfterReply(
                    conversationId = conversationId,
                    specialty = specialty,
                    previewText = fullReply
                )
            } else {
                errorMessageFlow.value = "CHEPE IA devolvió una respuesta vacía. Inténtalo de nuevo."
                canRetryFlow.value = true
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "AI inference timed out", e)
            val limitLabel = if (selectedChatProviderFlow.value == ChatAiProvider.GEMINI) "30" else "45"
            errorMessageFlow.value = "La respuesta superó el límite de $limitLabel segundos. Verifica tu conexión y reintenta."
            canRetryFlow.value = true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val activeProvider = selectedChatProviderFlow.value
            Log.e(TAG, "AI inference failed with ${activeProvider.label}", e)
            errorMessageFlow.value = if (activeProvider == ChatAiProvider.GEMINI) {
                toChepeUserErrorMessage(
                    error = e,
                    defaultMessage = "Error al conectar con CHEPE IA. Revisa tu conexión e inténtalo de nuevo."
                )
            } else {
                e.localizedMessage ?: "Error al conectar con ${activeProvider.label}."
            }
            canRetryFlow.value = true
        }
    }
}

class ChepeViewModelFactory(
    private val application: Application
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(ChatViewModel::class.java)) {
            val database = ChepeDatabase.getInstance(application)
            val repository = ChatRepository(
                context = application.applicationContext,
                dao = database.chepeDao()
            )
            return ChatViewModel(
                repository = repository,
                aiService = ChepeAiService()
            ) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
}
