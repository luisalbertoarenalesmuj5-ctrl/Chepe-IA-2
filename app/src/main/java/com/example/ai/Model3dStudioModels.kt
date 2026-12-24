package com.example.ai

import android.graphics.Bitmap

enum class GameAssetCategory(val id: String, val label: String, val promptFragment: String) {
    CHARACTER(
        "character",
        "Personaje",
        "playable 3D video game character miniature, full body silhouette, clear proportions"
    ),
    WEAPON(
        "weapon",
        "Arma / Equipo",
        "3D video game weapon or shield equipment prop, crisp beveled edges, iconic silhouette"
    ),
    ITEM_LOOT(
        "item_loot",
        "Ítem / Loot",
        "3D video game collectible item or treasure prop, glossy readable game materials"
    ),
    ENVIRONMENT(
        "environment",
        "Escenario",
        "3D video game environment prop or modular architectural piece for level design"
    ),
    VEHICLE(
        "vehicle",
        "Vehículo / Robot",
        "3D video game vehicle or mech unit, clean hard-surface modeling, distinct panels"
    ),
    PACK_SHEET(
        "pack_sheet",
        "Paquete (4 en 1)",
        "organized 2x2 grid game asset pack sprite sheet featuring 4 matching 3D props with generous margins between each asset"
    )
}

enum class Game3dStyle(val id: String, val label: String, val promptFragment: String) {
    LOW_POLY(
        "low_poly",
        "Low Poly",
        "clean low-poly faceted 3D game model, vibrant flat-shaded polygons, mobile game ready"
    ),
    STYLIZED_PBR(
        "stylized_pbr",
        "Estilizado PBR",
        "stylized PBR 3D game render, hand-painted crisp textures, soft ambient occlusion, AAA indie quality"
    ),
    REALISTIC(
        "realistic",
        "Realista 3D",
        "high-detail realistic 3D game asset render, Unreal Engine 5 physically based materials, subtle wear and specular highlights"
    ),
    ISOMETRIC(
        "isometric",
        "Isométrico",
        "orthographic isometric 3D game render, sharp readability for RPG and strategy games"
    ),
    VOXEL(
        "voxel",
        "Voxel",
        "3D voxel cube art game model, crisp colorful blocks, charming retro-modern aesthetic"
    ),
    CARTOON_3D(
        "cartoon_3d",
        "Cartoon 3D",
        "chunky rounded cartoon 3D render, playful toy-like proportions, smooth soft studio shading"
    )
}

enum class Game3dViewMode(val id: String, val label: String, val promptFragment: String) {
    STUDIO_CLEAN(
        "studio_clean",
        "Fondo limpio",
        "centered single subject on a solid uniform dark-neutral studio background with soft floor shadow, easy to cut out"
    ),
    TURNAROUND(
        "turnaround",
        "3 vistas (Blender)",
        "character/object 3D modeling turnaround sheet showing front, side, and back orthographic views aligned horizontally on a clean solid background"
    ),
    THREE_QUARTER(
        "three_quarter",
        "Vista 3/4",
        "heroic three-quarter perspective showcase render with soft rim lighting on a clean plain backdrop"
    ),
    PACK_ICON(
        "pack_icon",
        "Ícono inventario",
        "bold centered inventory icon composition with strong outline contrast and generous padding on a clean solid background"
    )
}

enum class Model3dEngine(
    val id: String,
    val label: String,
    val providerHint: String,
    val supportsReferenceImage: Boolean
) {
    POLLINATIONS_FLUX(
        id = "pollinations_flux",
        label = "Flux (Gratis)",
        providerHint = "Sin clave",
        supportsReferenceImage = false
    ),
    GEMINI_NANO_BANANA(
        id = "gemini_nano_banana",
        label = "Nano Banana",
        providerHint = "GEMINI_API_KEY",
        supportsReferenceImage = true
    ),
    GEMINI_PRO_IMAGE(
        id = "gemini_pro_image",
        label = "Nano Banana Pro",
        providerHint = "GEMINI_API_KEY · HD",
        supportsReferenceImage = true
    ),
    GEMINI_LITE_IMAGE(
        id = "gemini_lite_image",
        label = "Nano Banana Rápido",
        providerHint = "GEMINI_API_KEY · rápido",
        supportsReferenceImage = true
    )
}

data class Generated3dAsset(
    val id: Long,
    val title: String,
    val description: String,
    val category: GameAssetCategory,
    val style: Game3dStyle,
    val viewMode: Game3dViewMode,
    val bitmap: Bitmap,
    val promptUsed: String,
    val engineLabel: String = Model3dEngine.POLLINATIONS_FLUX.label,
    val createdAt: Long = System.currentTimeMillis()
)

fun build3dGameAssetPrompt(
    description: String,
    category: GameAssetCategory,
    style: Game3dStyle,
    viewMode: Game3dViewMode,
    hasReferenceImage: Boolean
): String {
    val referenceLine = if (hasReferenceImage) {
        "Transform and adapt the attached reference image into a cohesive 3D game asset while preserving its key silhouette, colors, and theme."
    } else {
        "Create a brand-new original 3D game asset render ready to guide modeling or use directly in a game asset pack."
    }

    return """
        $referenceLine
        Subject description: $description
        Asset category: ${category.promptFragment}
        Art style: ${style.promptFragment}
        Framing and background: ${viewMode.promptFragment}
        Quality constraints: sharp focus, cohesive game-ready color palette, clean studio lighting, no watermarks, no UI text, no random letters, no logos.
    """.trimIndent()
}
