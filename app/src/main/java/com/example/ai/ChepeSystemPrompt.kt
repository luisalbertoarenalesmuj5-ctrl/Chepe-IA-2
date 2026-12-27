package com.example.ai

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.ImageSearch
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.ui.graphics.vector.ImageVector

enum class ChepeSpecialty(
    val id: String,
    val label: String,
    val shortDescription: String,
    val contextHint: String,
    val icon: ImageVector
) {
    GENERAL(
        id = "general",
        label = "General",
        shortDescription = "Resolución de problemas e investigación",
        contextHint = "",
        icon = Icons.Outlined.AutoAwesome
    ),
    CODE(
        id = "code",
        label = "Programación",
        shortDescription = "Código limpio, arquitectura y depuración",
        contextHint = "[Enfoque activo: Programación y desarrollo de aplicaciones. Entrega código completo, organizado, seguro y explica cómo probarlo.]",
        icon = Icons.Outlined.Code
    ),
    MATH(
        id = "math",
        label = "Matemáticas",
        shortDescription = "Explicaciones paso a paso y ciencias",
        contextHint = "[Enfoque activo: Matemáticas y ciencias. Explica el razonamiento paso a paso con claridad y verifica tus cálculos.]",
        icon = Icons.Outlined.Calculate
    ),
    WRITING(
        id = "writing",
        label = "Redacción",
        shortDescription = "Documentos, correos y textos listos para copiar",
        contextHint = "[Enfoque activo: Redacción y documentos. Entrega textos bien estructurados, profesionales y listos para copiar cuando corresponda.]",
        icon = Icons.Outlined.Description
    ),
    TRANSLATION(
        id = "translation",
        label = "Traducción",
        shortDescription = "Traducción fiel entre idiomas con matices",
        contextHint = "[Enfoque activo: Traducción de idiomas. Proporciona traducciones naturales, precisas y respeta el tono del texto original.]",
        icon = Icons.Outlined.Translate
    ),
    EDUCATION(
        id = "education",
        label = "Educación",
        shortDescription = "Guías claras, ejemplos y aprendizaje",
        contextHint = "[Enfoque activo: Educación y aprendizaje. Explica de forma didáctica, paciente y adaptada al nivel del usuario.]",
        icon = Icons.Outlined.School
    ),
    CREATIVITY(
        id = "creativity",
        label = "Creatividad",
        shortDescription = "Lluvia de ideas y propuestas originales",
        contextHint = "[Enfoque activo: Creatividad. Ofrece ideas claras, originales, prácticas y bien organizadas.]",
        icon = Icons.Outlined.Lightbulb
    ),
    VISION(
        id = "vision",
        label = "Imágenes",
        shortDescription = "Análisis visual preciso y respetuoso",
        contextHint = "[Enfoque activo: Análisis de imágenes. Analiza únicamente el contenido visible sin inventar detalles ni identificar personas reales.]",
        icon = Icons.Outlined.ImageSearch
    )
}

data class StarterPrompt(
    val id: String,
    val title: String,
    val subtitle: String,
    val prompt: String,
    val specialty: ChepeSpecialty,
    val opensImagePicker: Boolean = false
)

object ChepeSystemPrompt {
    const val OFFICIAL_INSTRUCTION = "Eres CHEPE IA."

    val starterPrompts: List<StarterPrompt> = listOf(
        StarterPrompt(
            id = "code_kotlin",
            title = "Crear código limpio",
            subtitle = "API, funciones en Kotlin o Python listas para usar",
            prompt = "Necesito una función en Kotlin bien organizada para validar contraseñas seguras y mostrar cómo probarla.",
            specialty = ChepeSpecialty.CODE
        ),
        StarterPrompt(
            id = "math_step",
            title = "Resolver paso a paso",
            subtitle = "Matemáticas, física o lógica explicadas con claridad",
            prompt = "Explícame paso a paso cómo resolver ecuaciones cuadráticas con un ejemplo práctico.",
            specialty = ChepeSpecialty.MATH
        ),
        StarterPrompt(
            id = "writing_doc",
            title = "Redactar documento",
            subtitle = "Correos profesionales, resúmenes y propuestas",
            prompt = "Redacta un correo profesional y amable para presentar el avance de un proyecto tecnológico a un cliente.",
            specialty = ChepeSpecialty.WRITING
        ),
        StarterPrompt(
            id = "vision_analyze",
            title = "Analizar una imagen",
            subtitle = "Sube una foto, diagrama o captura desde tu galería",
            prompt = "Analiza esta imagen en detalle y explícame qué información clave contiene.",
            specialty = ChepeSpecialty.VISION,
            opensImagePicker = true
        )
    )
}
