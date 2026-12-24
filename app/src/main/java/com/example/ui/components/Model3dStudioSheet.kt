package com.example.ui.components

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.ai.Game3dStyle
import com.example.ai.Game3dViewMode
import com.example.ai.GameAssetCategory
import com.example.ai.Generated3dAsset
import com.example.ai.Model3dEngine
import com.example.ui.Model3dStudioState
import com.example.ui.theme.CyanGlowAccent
import com.example.ui.theme.ElectricBlueBright
import com.example.ui.theme.ElectricBluePrimary
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Chepe3dStudioSheet(
    uiState: Model3dStudioState,
    onAttachReferenceUri: (android.net.Uri) -> Unit,
    onClearReference: () -> Unit,
    onUseAssetAsReference: (Generated3dAsset) -> Unit,
    onSelectAsset: (Long) -> Unit,
    onShowForm: () -> Unit,
    onGenerate: (
        description: String,
        category: GameAssetCategory,
        style: Game3dStyle,
        viewMode: Game3dViewMode,
        engine: Model3dEngine
    ) -> Unit,
    onSaveAsset: (Generated3dAsset) -> Unit,
    onSendToChat: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var description by rememberSaveable { mutableStateOf("") }
    var categoryName by rememberSaveable { mutableStateOf(GameAssetCategory.CHARACTER.name) }
    var styleName by rememberSaveable { mutableStateOf(Game3dStyle.STYLIZED_PBR.name) }
    var viewModeName by rememberSaveable { mutableStateOf(Game3dViewMode.STUDIO_CLEAN.name) }
    var engineName by rememberSaveable { mutableStateOf(Model3dEngine.POLLINATIONS_FLUX.name) }

    val selectedCategory = remember(categoryName) {
        GameAssetCategory.entries.find { it.name == categoryName } ?: GameAssetCategory.CHARACTER
    }
    val selectedStyle = remember(styleName) {
        Game3dStyle.entries.find { it.name == styleName } ?: Game3dStyle.STYLIZED_PBR
    }
    val selectedViewMode = remember(viewModeName) {
        Game3dViewMode.entries.find { it.name == viewModeName } ?: Game3dViewMode.STUDIO_CLEAN
    }
    val selectedEngine = remember(engineName) {
        Model3dEngine.entries.find { it.name == engineName } ?: Model3dEngine.POLLINATIONS_FLUX
    }

    val referencePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri ->
            if (uri != null) {
                onAttachReferenceUri(uri)
            }
        }
    )

    val showingSelectedAsset = uiState.selectedAssetId != null && uiState.activeAsset != null

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 730.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    border = BorderStroke(1.dp, CyanGlowAccent.copy(alpha = 0.6f)),
                    modifier = Modifier.size(44.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.ViewInAr,
                            contentDescription = null,
                            tint = CyanGlowAccent,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Estudio 3D para Juegos",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Imágenes, paquetes e íconos 3D generados con IA",
                        style = MaterialTheme.typography.bodySmall,
                        color = CyanGlowAccent
                    )
                }
            }

            // Honest scope note
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Info,
                        contentDescription = null,
                        tint = CyanGlowAccent,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Genera imágenes 3D (1024×1024) listas para Blender, Unity y Godot. Elige entre Flux (Gratis, sin clave) o los motores Nano Banana de Gemini (requieren GEMINI_API_KEY y aceptan imagen de referencia).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Current session asset pack thumbnail strip
            if (uiState.packAssets.isNotEmpty() && !uiState.isGenerating) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Layers,
                            contentDescription = null,
                            tint = CyanGlowAccent,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Paquete de sesión (${uiState.packAssets.size})",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item(key = "add_new_asset") {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                border = BorderStroke(1.dp, ElectricBluePrimary.copy(alpha = 0.6f)),
                                modifier = Modifier
                                    .size(64.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onShowForm() }
                                    .testTag("new_3d_asset_tile")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.Add,
                                        contentDescription = "Crear nuevo modelo 3D",
                                        tint = CyanGlowAccent
                                    )
                                }
                            }
                        }
                        items(uiState.packAssets, key = { it.id }) { asset ->
                            val isSelected = asset.id == uiState.selectedAssetId
                            Image(
                                bitmap = asset.bitmap.asImageBitmap(),
                                contentDescription = asset.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(64.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .border(
                                        width = if (isSelected) 2.dp else 1.dp,
                                        color = if (isSelected) CyanGlowAccent else MaterialTheme.colorScheme.outlineVariant,
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    .clickable { onSelectAsset(asset.id) }
                            )
                        }
                    }
                }
            }

            if (uiState.isGenerating) {
                Model3dLoadingCard(engineLabel = selectedEngine.label)
            } else if (showingSelectedAsset) {
                val asset = uiState.activeAsset!!
                Model3dAssetPreview(
                    asset = asset,
                    savedFileName = uiState.lastSavedFileName,
                    onSave = { onSaveAsset(asset) },
                    onUseAsReference = { onUseAssetAsReference(asset) },
                    onSendToChat = {
                        onSendToChat(
                            "Acabo de generar una imagen de modelo 3D para mi paquete de juego:\n" +
                                "- Descripción: ${asset.description}\n" +
                                "- Categoría: ${asset.category.label}\n" +
                                "- Estilo: ${asset.style.label}\n" +
                                "- Vista: ${asset.viewMode.label}\n\n" +
                                "Dame recomendaciones para modelarlo, optimizarlo (polígonos/UV) e importarlo en Unity o Godot."
                        )
                        onDismiss()
                    },
                    onCreateAnother = onShowForm
                )
            } else {
                if (uiState.errorMessage != null) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("model3d_error_card")
                    ) {
                        Text(
                            text = uiState.errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                // Description input
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Describe tu modelo 3D o paquete") },
                    placeholder = {
                        Text("Ej: Guerrero maya con armadura de jade, escudo luminoso y espada de obsidiana")
                    },
                    minLines = 3,
                    maxLines = 4,
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = ElectricBluePrimary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("model3d_description_input")
                )

                // Optional Reference Image row
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (uiState.referenceBitmap != null) {
                        Box {
                            Image(
                                bitmap = uiState.referenceBitmap.asImageBitmap(),
                                contentDescription = "Imagen de referencia 3D",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(58.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .border(1.5.dp, CyanGlowAccent, RoundedCornerShape(12.dp))
                            )
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .minimumInteractiveComponentSize()
                                    .padding(2.dp)
                                    .size(20.dp)
                                    .clickable { onClearReference() }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Quitar referencia",
                                        modifier = Modifier.size(13.dp)
                                    )
                                }
                            }
                        }
                        Text(
                            text = if (selectedEngine.supportsReferenceImage) {
                                "Imagen de referencia activa (modo imagen a 3D)"
                            } else {
                                "Referencia adjunta · requiere Nano Banana"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selectedEngine.supportsReferenceImage) {
                                CyanGlowAccent
                            } else {
                                MaterialTheme.colorScheme.error
                            },
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        OutlinedButton(
                            onClick = {
                                referencePickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("model3d_pick_reference_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Image,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Adjuntar boceto o foto de referencia (opcional)")
                        }
                    }
                }

                if (uiState.referenceBitmap != null && !selectedEngine.supportsReferenceImage) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = "Flux (Gratis) solo genera desde texto. Usa Nano Banana para imagen a 3D.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = { engineName = Model3dEngine.GEMINI_NANO_BANANA.name },
                                modifier = Modifier.testTag("switch_to_nano_banana_button")
                            ) {
                                Text("Cambiar", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }

                // AI Engine Selector Chips
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Motor de IA (${selectedEngine.providerHint})",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(Model3dEngine.entries, key = { it.id }) { engine ->
                            FilterChip(
                                selected = engine == selectedEngine,
                                onClick = { engineName = engine.name },
                                label = { Text(engine.label) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = CyanGlowAccent
                                ),
                                modifier = Modifier.testTag("model3d_engine_${engine.id}")
                            )
                        }
                    }
                }

                // Category Chips
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Tipo de asset",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(GameAssetCategory.entries, key = { it.id }) { category ->
                            FilterChip(
                                selected = category == selectedCategory,
                                onClick = { categoryName = category.name },
                                label = { Text(category.label) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = CyanGlowAccent
                                )
                            )
                        }
                    }
                }

                // 3D Art Style Chips
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Estilo 3D",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(Game3dStyle.entries, key = { it.id }) { style ->
                            FilterChip(
                                selected = style == selectedStyle,
                                onClick = { styleName = style.name },
                                label = { Text(style.label) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = CyanGlowAccent
                                )
                            )
                        }
                    }
                }

                // View / Background Mode Chips
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Vista y fondo",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(Game3dViewMode.entries, key = { it.id }) { viewMode ->
                            FilterChip(
                                selected = viewMode == selectedViewMode,
                                onClick = { viewModeName = viewMode.name },
                                label = { Text(viewMode.label) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = CyanGlowAccent
                                )
                            )
                        }
                    }
                }

                // Generate Button
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(
                            brush = Brush.horizontalGradient(
                                colors = listOf(ElectricBlueBright, ElectricBluePrimary, Color(0xFF0055D4))
                            )
                        )
                        .clickable {
                            onGenerate(
                                description,
                                selectedCategory,
                                selectedStyle,
                                selectedViewMode,
                                selectedEngine
                            )
                        }
                        .padding(vertical = 14.dp)
                        .testTag("generate_3d_asset_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Generar con ${selectedEngine.label}",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = Color.White
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun Model3dLoadingCard(engineLabel: String) {
    var elapsedSeconds by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (elapsedSeconds < 60) {
            delay(1_000L)
            elapsedSeconds += 1
        }
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, ElectricBluePrimary.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 42.dp, horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CircularProgressIndicator(
                color = CyanGlowAccent,
                modifier = Modifier.size(38.dp),
                strokeWidth = 3.dp
            )
            Text(
                text = "Renderizando con $engineLabel…",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
            Text(
                text = "La síntesis de imagen suele tardar 30–60s • ${elapsedSeconds}s / 60s",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun Model3dAssetPreview(
    asset: Generated3dAsset,
    savedFileName: String?,
    onSave: () -> Unit,
    onUseAsReference: () -> Unit,
    onSendToChat: () -> Unit,
    onCreateAnother: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.background,
            border = BorderStroke(1.5.dp, CyanGlowAccent.copy(alpha = 0.55f)),
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
        ) {
            Image(
                bitmap = asset.bitmap.asImageBitmap(),
                contentDescription = asset.title,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = asset.title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "${asset.category.label} · ${asset.style.label} · ${asset.viewMode.label} · ${asset.engineLabel}",
                style = MaterialTheme.typography.labelMedium,
                color = CyanGlowAccent
            )
            if (!savedFileName.isNullOrBlank()) {
                Text(
                    text = "Guardado en galería: Pictures/ChepeIA_3D/$savedFileName",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.tertiary
                )
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Button(
                onClick = onSave,
                modifier = Modifier
                    .weight(1f)
                    .testTag("save_3d_asset_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Download,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Guardar PNG", maxLines = 1)
            }
            OutlinedButton(
                onClick = onUseAsReference,
                modifier = Modifier
                    .weight(1f)
                    .testTag("use_3d_as_reference_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Layers,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Variación", maxLines = 1)
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            FilledTonalButton(
                onClick = onSendToChat,
                modifier = Modifier
                    .weight(1f)
                    .testTag("send_3d_to_chat_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.Send,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Guía Unity/Blender", maxLines = 1)
            }
            OutlinedButton(
                onClick = onCreateAnother,
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Nuevo asset", maxLines = 1)
            }
        }
    }
}
