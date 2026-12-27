package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.PermanentNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.ai.ChatAiProvider
import com.example.ai.ChepeSpecialty
import com.example.ui.components.ChatProviderChipRow
import com.example.ui.components.Chepe3dStudioSheet
import com.example.ui.components.ChepeCapabilitiesSheet
import com.example.ui.components.ChepeComposerBar
import com.example.ui.components.ChepeDrawerContent
import com.example.ui.components.ChepeErrorCard
import com.example.ui.components.ChepeMessageBubble
import com.example.ui.components.ChepeModesSheet
import com.example.ui.components.ChepeSearchSheet
import com.example.ui.components.ChepeSettingsSheet
import com.example.ui.components.ChepeStreamingBubble
import com.example.ui.components.ChepeVideoStudioSheet
import com.example.ui.components.ChepeWelcomeHero
import com.example.ui.components.HeroActionPill
import com.example.ui.components.NoMaskModelChipRow
import com.example.ui.components.SpecialtyChipRow
import com.example.ui.theme.CyanGlowAccent
import com.example.ui.theme.ElectricBlueBright
import com.example.ui.theme.OnlineGreen
import kotlinx.coroutines.launch

@Composable
fun ChepeAppScreen(
    viewModel: ChatViewModel,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val videoStudioViewModel: VideoStudioViewModel = viewModel()
    val videoStudioState by videoStudioViewModel.uiState.collectAsStateWithLifecycle()
    val videoClipState by videoStudioViewModel.videoClipState.collectAsStateWithLifecycle()
    val model3dViewModel: Model3dStudioViewModel = viewModel()
    val model3dState by model3dViewModel.uiState.collectAsStateWithLifecycle()
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var inputText by rememberSaveable { mutableStateOf("") }
    var showCapabilitiesSheet by rememberSaveable { mutableStateOf(false) }
    var showModesSheet by rememberSaveable { mutableStateOf(false) }
    var showVideoStudioSheet by rememberSaveable { mutableStateOf(false) }
    var show3dStudioSheet by rememberSaveable { mutableStateOf(false) }
    var showSearchSheet by rememberSaveable { mutableStateOf(false) }
    var showSettingsSheet by rememberSaveable { mutableStateOf(false) }

    @Suppress("DEPRECATION")
    val clipboardManager = LocalClipboardManager.current
    val copiedFeedback = stringResource(R.string.copied_feedback)

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri ->
            if (uri != null) {
                viewModel.attachImage(uri)
            }
        }
    )

    val openImagePicker = {
        photoPickerLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    if (drawerState.isOpen) {
        BackHandler {
            coroutineScope.launch { drawerState.close() }
        }
    }

    if (showCapabilitiesSheet || showModesSheet || showVideoStudioSheet || show3dStudioSheet || showSearchSheet || showSettingsSheet) {
        BackHandler {
            showCapabilitiesSheet = false
            showModesSheet = false
            showVideoStudioSheet = false
            show3dStudioSheet = false
            showSearchSheet = false
            showSettingsSheet = false
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isExpandedLayout = maxWidth >= 840.dp

        val drawerContent: @Composable () -> Unit = {
            ChepeDrawerContent(
                conversations = uiState.conversations,
                activeConversationId = uiState.activeConversationId,
                onNewChat = {
                    viewModel.startNewConversation()
                    if (!isExpandedLayout) {
                        coroutineScope.launch { drawerState.close() }
                    }
                },
                onOpenModes = {
                    if (!isExpandedLayout) {
                        coroutineScope.launch { drawerState.close() }
                    }
                    showModesSheet = true
                },
                onOpenVideoStudio = {
                    if (!isExpandedLayout) {
                        coroutineScope.launch { drawerState.close() }
                    }
                    showVideoStudioSheet = true
                },
                onOpen3dStudio = {
                    if (!isExpandedLayout) {
                        coroutineScope.launch { drawerState.close() }
                    }
                    show3dStudioSheet = true
                },
                onOpenSettings = {
                    if (!isExpandedLayout) {
                        coroutineScope.launch { drawerState.close() }
                    }
                    showSettingsSheet = true
                },
                onOpenHelp = {
                    if (!isExpandedLayout) {
                        coroutineScope.launch { drawerState.close() }
                    }
                    showCapabilitiesSheet = true
                },
                onSelectConversation = { conversationId ->
                    viewModel.selectConversation(conversationId)
                    if (!isExpandedLayout) {
                        coroutineScope.launch { drawerState.close() }
                    }
                },
                onDeleteConversation = { conversationId ->
                    viewModel.deleteConversation(conversationId)
                }
            )
        }

        val workspaceContent: @Composable () -> Unit = {
            ChepeWorkspaceScaffold(
                uiState = uiState,
                isExpandedLayout = isExpandedLayout,
                inputText = inputText,
                onInputChange = { inputText = it },
                snackbarHostState = snackbarHostState,
                onOpenDrawer = {
                    coroutineScope.launch { drawerState.open() }
                },
                onOpenSearch = {
                    showSearchSheet = true
                },
                onToggleTheme = {
                    viewModel.toggleTheme()
                },
                onSelectSpecialty = { specialty ->
                    viewModel.selectSpecialty(specialty)
                },
                onSelectChatProvider = { provider ->
                    viewModel.selectChatProvider(provider)
                },
                onSelectNoMaskModel = { modelId ->
                    viewModel.selectNoMaskModel(modelId)
                },
                onRefreshNoMaskModels = {
                    viewModel.loadNoMaskModels(forceRefresh = true)
                },
                onHeroActionClicked = { pill ->
                    when {
                        pill.opensModesSheet -> showModesSheet = true
                        pill.opensImagePicker -> {
                            pill.specialty?.let { viewModel.selectSpecialty(it) }
                            if (inputText.isBlank()) {
                                inputText = pill.prompt.orEmpty()
                            }
                            openImagePicker()
                        }
                        pill.prompt != null -> {
                            val spec = pill.specialty ?: ChepeSpecialty.GENERAL
                            viewModel.selectSpecialty(spec)
                            viewModel.sendMessage(pill.prompt, overrideSpecialty = spec)
                        }
                    }
                },
                onOpenVideoStudio = { showVideoStudioSheet = true },
                onOpen3dStudio = { show3dStudioSheet = true },
                onAttachImageClick = openImagePicker,
                onRemoveImageClick = { viewModel.clearAttachedImage() },
                onSendClick = {
                    val textToSend = inputText
                    inputText = ""
                    viewModel.sendMessage(textToSend)
                },
                onRetry = { viewModel.retryLastMessage() },
                onDismissError = { viewModel.dismissError() },
                onCopyMessage = { text ->
                    clipboardManager.setText(AnnotatedString(text))
                    coroutineScope.launch {
                        snackbarHostState.showSnackbar(copiedFeedback)
                    }
                }
            )
        }

        if (isExpandedLayout) {
            PermanentNavigationDrawer(
                drawerContent = drawerContent,
                content = workspaceContent
            )
        } else {
            ModalNavigationDrawer(
                drawerState = drawerState,
                drawerContent = drawerContent,
                content = workspaceContent
            )
        }
    }

    if (showCapabilitiesSheet) {
        ChepeCapabilitiesSheet(onDismiss = { showCapabilitiesSheet = false })
    }

    if (showModesSheet) {
        ChepeModesSheet(
            selectedSpecialty = uiState.selectedSpecialty,
            onSelectSpecialty = { specialty -> viewModel.selectSpecialty(specialty) },
            onDismiss = { showModesSheet = false }
        )
    }

    if (showSearchSheet) {
        ChepeSearchSheet(
            conversations = uiState.conversations,
            onSelectConversation = { id -> viewModel.selectConversation(id) },
            onDismiss = { showSearchSheet = false }
        )
    }

    if (showSettingsSheet) {
        ChepeSettingsSheet(
            isDarkTheme = uiState.isDarkTheme,
            hasConversations = uiState.conversations.isNotEmpty(),
            selectedChatProvider = uiState.selectedChatProvider,
            isGroqConfigured = uiState.isGroqConfigured,
            isGeminiConfigured = uiState.isGeminiConfigured,
            isOpenAiConfigured = uiState.isOpenAiConfigured,
            isDeepSeekConfigured = uiState.isDeepSeekConfigured,
            isMistralConfigured = uiState.isMistralConfigured,
            isNoMaskConfigured = uiState.isNoMaskConfigured,
            onSelectChatProvider = { provider -> viewModel.selectChatProvider(provider) },
            onToggleTheme = { dark -> viewModel.setDarkTheme(dark) },
            onClearAllConversations = { viewModel.clearAllConversations() },
            onDismiss = { showSettingsSheet = false }
        )
    }

    if (showVideoStudioSheet) {
        ChepeVideoStudioSheet(
            uiState = videoStudioState,
            videoClipState = videoClipState,
            isVivideoConfigured = videoStudioViewModel.isVivideoConfigured,
            isFalConfigured = videoStudioViewModel.isFalConfigured,
            isMagicHourConfigured = videoStudioViewModel.isMagicHourConfigured,
            onGenerate = { idea, type, hours, minutes, genre, ratio ->
                videoStudioViewModel.generatePlan(
                    idea = idea,
                    projectType = type,
                    hours = hours,
                    minutes = minutes,
                    genre = genre,
                    aspectRatio = ratio
                )
            },
            onGenerateVideoClip = { provider, falModel, prompt, durationSeconds, resolution, ratio ->
                videoStudioViewModel.generateVideoClip(
                    provider = provider,
                    falModel = falModel,
                    prompt = prompt,
                    durationSeconds = durationSeconds,
                    resolution = resolution,
                    aspectRatio = ratio
                )
            },
            onCancelVideoClip = { videoStudioViewModel.cancelClipGeneration() },
            onSaveVideoClip = { result ->
                videoStudioViewModel.saveVideoClipToGallery(
                    result = result,
                    onSuccess = { fileName ->
                        coroutineScope.launch {
                            snackbarHostState.showSnackbar("Guardado en Movies/ChepeIA_Videos/$fileName")
                        }
                    },
                    onError = { error ->
                        coroutineScope.launch {
                            snackbarHostState.showSnackbar(error)
                        }
                    }
                )
            },
            onResetVideoClip = { videoStudioViewModel.resetVideoClipState() },
            onReset = { videoStudioViewModel.resetToForm() },
            onSendPlanToChat = { planMessage ->
                viewModel.selectSpecialty(ChepeSpecialty.CREATIVITY)
                viewModel.sendMessage(planMessage, overrideSpecialty = ChepeSpecialty.CREATIVITY)
            },
            onNotifyCopied = {
                coroutineScope.launch {
                    snackbarHostState.showSnackbar(copiedFeedback)
                }
            },
            onDismiss = { showVideoStudioSheet = false }
        )
    }

    if (show3dStudioSheet) {
        Chepe3dStudioSheet(
            uiState = model3dState,
            onAttachReferenceUri = { uri -> model3dViewModel.attachReferenceUri(uri) },
            onClearReference = { model3dViewModel.clearReference() },
            onUseAssetAsReference = { asset -> model3dViewModel.useAssetAsReference(asset) },
            onSelectAsset = { id -> model3dViewModel.selectAsset(id) },
            onShowForm = { model3dViewModel.showForm() },
            onGenerate = { description, category, style, viewMode, engine ->
                model3dViewModel.generateAsset(
                    description = description,
                    category = category,
                    style = style,
                    viewMode = viewMode,
                    engine = engine
                )
            },
            onSaveAsset = { asset ->
                model3dViewModel.saveAssetToGallery(
                    asset = asset,
                    onSuccess = { fileName ->
                        coroutineScope.launch {
                            snackbarHostState.showSnackbar("Guardado en Pictures/ChepeIA_3D/$fileName")
                        }
                    },
                    onError = { error ->
                        coroutineScope.launch {
                            snackbarHostState.showSnackbar(error)
                        }
                    }
                )
            },
            onSendToChat = { prompt ->
                viewModel.selectSpecialty(ChepeSpecialty.CODE)
                viewModel.sendMessage(prompt, overrideSpecialty = ChepeSpecialty.CODE)
                show3dStudioSheet = false
            },
            onDismiss = { show3dStudioSheet = false }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChepeWorkspaceScaffold(
    uiState: ChatUiState,
    isExpandedLayout: Boolean,
    inputText: String,
    onInputChange: (String) -> Unit,
    snackbarHostState: SnackbarHostState,
    onOpenDrawer: () -> Unit,
    onOpenSearch: () -> Unit,
    onToggleTheme: () -> Unit,
    onSelectSpecialty: (ChepeSpecialty) -> Unit,
    onSelectChatProvider: (ChatAiProvider) -> Unit,
    onSelectNoMaskModel: (String) -> Unit,
    onRefreshNoMaskModels: () -> Unit,
    onHeroActionClicked: (HeroActionPill) -> Unit,
    onOpenVideoStudio: () -> Unit,
    onOpen3dStudio: () -> Unit,
    onAttachImageClick: () -> Unit,
    onRemoveImageClick: () -> Unit,
    onSendClick: () -> Unit,
    onRetry: () -> Unit,
    onDismissError: () -> Unit,
    onCopyMessage: (String) -> Unit
) {
    val listState = rememberLazyListState()

    LaunchedEffect(uiState.messages.size, uiState.isGenerating, uiState.streamingText) {
        val totalItems = uiState.messages.size +
            (if (uiState.isGenerating) 1 else 0) +
            (if (uiState.errorMessage != null) 1 else 0)
        if (totalItems > 0) {
            listState.animateScrollToItem(totalItems - 1)
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            Column {
                TopAppBar(
                    windowInsets = WindowInsets.statusBars,
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    ),
                    title = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable(enabled = !isExpandedLayout) { onOpenDrawer() }
                                .padding(vertical = 2.dp)
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.img_chepe_avatar_v2),
                                contentDescription = stringResource(R.string.brand_title),
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .border(1.5.dp, CyanGlowAccent, CircleShape)
                            )
                            Column {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.brand_title),
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 18.sp
                                        ),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Icon(
                                        imageVector = Icons.Rounded.Verified,
                                        contentDescription = "Verificado",
                                        tint = ElectricBlueBright,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(OnlineGreen)
                                    )
                                    Text(
                                        text = stringResource(R.string.status_online),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = onOpenSearch,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("search_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = stringResource(R.string.search_desc)
                            )
                        }
                        IconButton(
                            onClick = onToggleTheme,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("theme_toggle_button")
                        ) {
                            Icon(
                                imageVector = if (uiState.isDarkTheme) {
                                    Icons.Outlined.WbSunny
                                } else {
                                    Icons.Outlined.DarkMode
                                },
                                contentDescription = stringResource(R.string.theme_toggle_desc)
                            )
                        }
                        if (!isExpandedLayout) {
                            IconButton(
                                onClick = onOpenDrawer,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("drawer_menu_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Menu,
                                    contentDescription = stringResource(R.string.menu_desc)
                                )
                            }
                        }
                    }
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                ChatProviderChipRow(
                    selectedProvider = uiState.selectedChatProvider,
                    isGroqConfigured = uiState.isGroqConfigured,
                    isGeminiConfigured = uiState.isGeminiConfigured,
                    isOpenAiConfigured = uiState.isOpenAiConfigured,
                    isDeepSeekConfigured = uiState.isDeepSeekConfigured,
                    isMistralConfigured = uiState.isMistralConfigured,
                    isNoMaskConfigured = uiState.isNoMaskConfigured,
                    onSelectProvider = onSelectChatProvider
                )
                if (uiState.selectedChatProvider == ChatAiProvider.NOMASK) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    NoMaskModelChipRow(
                        state = uiState.noMaskModelsState,
                        onSelectModel = onSelectNoMaskModel,
                        onRefresh = onRefreshNoMaskModels
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        },
        bottomBar = {
            ChepeComposerBar(
                inputText = inputText,
                onInputChange = onInputChange,
                pendingImagePath = uiState.pendingImagePath,
                isProcessingImage = uiState.isProcessingImage,
                isGenerating = uiState.isGenerating,
                onAttachImageClick = onAttachImageClick,
                onRemoveImageClick = onRemoveImageClick,
                onSendClick = onSendClick
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            if (uiState.messages.isEmpty() && !uiState.isGenerating && uiState.errorMessage == null) {
                ChepeWelcomeHero(
                    isDarkTheme = uiState.isDarkTheme,
                    selectedSpecialty = uiState.selectedSpecialty,
                    onHeroActionClicked = onHeroActionClicked,
                    onOpenVideoStudio = onOpenVideoStudio,
                    onOpen3dStudio = onOpen3dStudio
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 760.dp)
                ) {
                    SpecialtyChipRow(
                        selectedSpecialty = uiState.selectedSpecialty,
                        onSelectSpecialty = onSelectSpecialty,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )

                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(top = 6.dp, bottom = 16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    ) {
                        items(uiState.messages, key = { it.id }) { message ->
                            ChepeMessageBubble(
                                message = message,
                                onCopyMessage = onCopyMessage
                            )
                        }

                        if (uiState.isGenerating) {
                            item(key = "streaming_bubble") {
                                ChepeStreamingBubble(streamingText = uiState.streamingText)
                            }
                        }

                        if (uiState.errorMessage != null) {
                            item(key = "error_card") {
                                ChepeErrorCard(
                                    message = uiState.errorMessage,
                                    canRetry = uiState.canRetryLastTurn,
                                    onRetry = onRetry,
                                    onDismiss = onDismissError
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
