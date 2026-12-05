package com.allthis.core.designsystem.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

/** Distribución de Inicio y de la barra inferior de cada tema (propuestas del propietario del 5-dic). */
enum class HomeLayout { CLASSIC, SAGE, TERRACOTTA, EMERALD, AMETHYST, BLUE, NEON }

/** Colores de pastel de la app: contenedor y acento de cada tono. */
@Immutable
data class Pastels(
    val blueC: Color, val blue: Color,
    val lavenderC: Color, val lavender: Color,
    val yellowC: Color, val yellow: Color,
    val pinkC: Color, val pink: Color,
    val peachC: Color, val peach: Color,
    val tealC: Color, val teal: Color,
)

/**
 * Tema completo de la app. Todos los componentes leen sus colores de [AllThisColors], que a su vez lee el tema activo
 * ([ThemeState]); por eso cambiar de tema cambia toda la app, no solo Inicio.
 *
 * Los nombres «sage*» se conservan por compatibilidad: son el color de identidad (acento) de cada tema.
 */
@Immutable
data class AppTheme(
    val key: String,
    val name: String,
    val isDark: Boolean,
    val layout: HomeLayout,
    /** Frase bajo el saludo (null: se muestra la fecha). */
    val tagline: String?,
    val background: Color,
    val backgroundAlt: Color,
    val surface: Color,
    val surfaceSubtle: Color,
    val outline: Color,
    val outlineStrong: Color,
    /** Acento principal (botones, iconos activos). */
    val accent: Color,
    /** Acento para texto e iconos sobre [accentContainer] o el fondo. */
    val accentDark: Color,
    /** Títulos sobre contenedores del acento. */
    val accentDeep: Color,
    val accentLight: Color,
    val accentContainer: Color,
    /** Parte alta de los degradados del acento. */
    val accentTop: Color,
    /** Texto e iconos encima del acento. */
    val onAccent: Color,
    val ink: Color,
    val inkSoft: Color,
    val inkMuted: Color,
    /** Saludo y nombre de la app. */
    val heading: Color,
    val pastels: Pastels,
    val danger: Color,
    /** Líquido de la cápsula de Inicio. */
    val liquidTop: Color,
    val liquidBottom: Color,
    /** Detalle secundario (borde dorado de Esmeralda, brillo de Neón…). */
    val highlight: Color,
    /** Color de la sombra de las tarjetas. */
    val shadow: Color,
    /** Brillo de la ola y halo de la cápsula en los acabados oscuros. */
    val liquidGlow: Color = Color.White,
)

private val LightPastels = Pastels(
    blueC = Color(0xFFE4F0FB), blue = Color(0xFF3F86D6),
    lavenderC = Color(0xFFEFEBF8), lavender = Color(0xFF7C6BB8),
    yellowC = Color(0xFFFCF3E1), yellow = Color(0xFFC08A2E),
    pinkC = Color(0xFFFBE7E8), pink = Color(0xFFD86A78),
    peachC = Color(0xFFFDEBDD), peach = Color(0xFFE08A4C),
    tealC = Color(0xFFE1F2F0), teal = Color(0xFF3E9A8F),
)

private val DarkPastels = Pastels(
    blueC = Color(0xFF1C2B44), blue = Color(0xFF8DB8F5),
    lavenderC = Color(0xFF2D2546), lavender = Color(0xFFB9A8F0),
    yellowC = Color(0xFF362E1B), yellow = Color(0xFFE8C170),
    pinkC = Color(0xFF3D2231), pink = Color(0xFFF09AAE),
    peachC = Color(0xFF3B2A1F), peach = Color(0xFFF3A872),
    tealC = Color(0xFF17343A), teal = Color(0xFF6FD3C6),
)

object AppThemes {
    /** El diseño de siempre (por defecto hasta que el propietario elija otro). */
    val Classic = AppTheme(
        key = "classic", name = "Clásico", isDark = false, layout = HomeLayout.CLASSIC, tagline = null,
        background = Color(0xFFF8F6F1), backgroundAlt = Color(0xFFF2EFE8), surface = Color(0xFFFFFFFF), surfaceSubtle = Color(0xFFF5F3EE),
        outline = Color(0xFFE7E3DA), outlineStrong = Color(0xFFD5D0C5),
        accent = Color(0xFF5E8F62), accentDark = Color(0xFF3E6B45), accentDeep = Color(0xFF2F5236), accentLight = Color(0xFFDDEBDB),
        accentContainer = Color(0xFFE9F2E7), accentTop = Color(0xFF7DAE7F), onAccent = Color.White,
        ink = Color(0xFF1F2420), inkSoft = Color(0xFF5B615C), inkMuted = Color(0xFF8C918C), heading = Color(0xFF2F5236),
        pastels = LightPastels, danger = Color(0xFFC6514F),
        liquidTop = Color(0xFFA8D8A0), liquidBottom = Color(0xFF4E9A57), highlight = Color(0xFFD9A441), shadow = Color(0xFF6B6250),
    )

    val Sage = Classic.copy(key = "sage", name = "Salvia", layout = HomeLayout.SAGE, heading = Color(0xFF1F2420))

    val Terracotta = AppTheme(
        key = "terracotta", name = "Terracota", isDark = false, layout = HomeLayout.TERRACOTTA, tagline = "Organiza tu vida con claridad.",
        background = Color(0xFFF6ECE4), backgroundAlt = Color(0xFFF0E2D7), surface = Color(0xFFFCF6F1), surfaceSubtle = Color(0xFFF4E8DF),
        outline = Color(0xFFEBD9CB), outlineStrong = Color(0xFFDDC4B1),
        accent = Color(0xFFB85A3A), accentDark = Color(0xFF9A4529), accentDeep = Color(0xFF5B2216), accentLight = Color(0xFFF1D6C6),
        accentContainer = Color(0xFFF6E3D7), accentTop = Color(0xFFD98A64), onAccent = Color.White,
        ink = Color(0xFF2E1A14), inkSoft = Color(0xFF6E5148), inkMuted = Color(0xFFA38D83), heading = Color(0xFF4A1C12),
        pastels = LightPastels, danger = Color(0xFFC0443F),
        liquidTop = Color(0xFFEBA684), liquidBottom = Color(0xFFB4532F), highlight = Color(0xFFE7B79C), shadow = Color(0xFF7A4A33),
    )

    val Emerald = AppTheme(
        key = "emerald", name = "Esmeralda", isDark = false, layout = HomeLayout.EMERALD, tagline = "Tu vida, bien organizada.",
        background = Color(0xFFF5F0E6), backgroundAlt = Color(0xFFEEE7DA), surface = Color(0xFFFCF9F3), surfaceSubtle = Color(0xFFF3EDE2),
        outline = Color(0xFFE6DDCB), outlineStrong = Color(0xFFD5C8AE),
        accent = Color(0xFF0E7A46), accentDark = Color(0xFF0B5E36), accentDeep = Color(0xFF08341F), accentLight = Color(0xFFCFE8D9),
        accentContainer = Color(0xFFE3F1E8), accentTop = Color(0xFF22A565), onAccent = Color.White,
        ink = Color(0xFF13241B), inkSoft = Color(0xFF4F5E55), inkMuted = Color(0xFF8B948C), heading = Color(0xFF0A2E1D),
        pastels = LightPastels, danger = Color(0xFFB9443F),
        liquidTop = Color(0xFF1E9E62), liquidBottom = Color(0xFF07402A), highlight = Color(0xFFC9A24A), shadow = Color(0xFF3B4A33), liquidGlow = Color(0xFF3DDC97),
    )

    val Amethyst = AppTheme(
        key = "amethyst", name = "Amatista", isDark = true, layout = HomeLayout.AMETHYST, tagline = "Planifica, gestiona y avanza.",
        background = Color(0xFF170D20), backgroundAlt = Color(0xFF1E1229), surface = Color(0xFF2A1A38), surfaceSubtle = Color(0xFF32213F),
        outline = Color(0xFF45305A), outlineStrong = Color(0xFF5E4478),
        accent = Color(0xFFB48CF2), accentDark = Color(0xFFCDB0FA), accentDeep = Color(0xFFEBDDFF), accentLight = Color(0xFF4A3466),
        accentContainer = Color(0xFF3A2853), accentTop = Color(0xFFD0B2FC), onAccent = Color(0xFF1B0F26),
        ink = Color(0xFFF4EEFB), inkSoft = Color(0xFFCDBFDD), inkMuted = Color(0xFF9A8AAE), heading = Color(0xFFF3E9FF),
        pastels = DarkPastels, danger = Color(0xFFF28B8B),
        liquidTop = Color(0xFF9466E0), liquidBottom = Color(0xFF34195F), highlight = Color(0xFFB48CF2), shadow = Color(0xFF000000), liquidGlow = Color(0xFFCDB8FF),
    )

    val Blue = AppTheme(
        key = "blue", name = "Azul", isDark = false, layout = HomeLayout.BLUE, tagline = "Organiza, haz y avanza.",
        background = Color(0xFFF1F4FA), backgroundAlt = Color(0xFFE8EDF7), surface = Color(0xFFFFFFFF), surfaceSubtle = Color(0xFFF4F6FB),
        outline = Color(0xFFE1E6F0), outlineStrong = Color(0xFFCBD3E2),
        accent = Color(0xFF1F5BEF), accentDark = Color(0xFF1747C2), accentDeep = Color(0xFF0C2A7A), accentLight = Color(0xFFD7E3FD),
        accentContainer = Color(0xFFE6EEFE), accentTop = Color(0xFF4C82FF), onAccent = Color.White,
        ink = Color(0xFF10142A), inkSoft = Color(0xFF505870), inkMuted = Color(0xFF8C93A6), heading = Color(0xFF0D1226),
        pastels = LightPastels, danger = Color(0xFFD0434A),
        liquidTop = Color(0xFF7FB0FF), liquidBottom = Color(0xFF1A4FE0), highlight = Color(0xFF4C82FF), shadow = Color(0xFF34406A),
    )

    val Neon = AppTheme(
        key = "neon", name = "Neón", isDark = true, layout = HomeLayout.NEON, tagline = "Tu organizador personal, en un solo lugar.",
        background = Color(0xFF07131F), backgroundAlt = Color(0xFF0B1A29), surface = Color(0xFF0F2133), surfaceSubtle = Color(0xFF13283C),
        outline = Color(0xFF1E3B55), outlineStrong = Color(0xFF2A5072),
        accent = Color(0xFF2ED3F2), accentDark = Color(0xFF6BE3FA), accentDeep = Color(0xFFCFF6FF), accentLight = Color(0xFF164257),
        accentContainer = Color(0xFF10344A), accentTop = Color(0xFF7FEAFF), onAccent = Color(0xFF032430),
        ink = Color(0xFFEAF5FF), inkSoft = Color(0xFFA9C0D3), inkMuted = Color(0xFF6F8AA0), heading = Color(0xFFFFFFFF),
        pastels = DarkPastels.copy(blueC = Color(0xFF12304A), tealC = Color(0xFF0F3440)), danger = Color(0xFFFF8A8A),
        liquidTop = Color(0xFF13A6CC), liquidBottom = Color(0xFF07304A), highlight = Color(0xFF2ED3F2), shadow = Color(0xFF000000), liquidGlow = Color(0xFF3BE6FF),
    )

    /** En el orden del selector: el actual, los nuevos y el clásico al final. */
    val all = listOf(Sage, Terracotta, Emerald, Amethyst, Blue, Neon, Classic)

    fun byKey(key: String?): AppTheme = all.firstOrNull { it.key == key } ?: Classic
}

/** Tema activo de toda la app. Lo fija la actividad a partir de las preferencias. */
object ThemeState {
    var current: AppTheme by mutableStateOf(AppThemes.Classic)
}

/** Tono alternativo de un tema: cambia el acento y el líquido de las cápsulas por un color de la misma familia. */
@Immutable
data class ThemeTint(
    val key: String,
    val name: String,
    val accent: Color,
    /** Colores del líquido y del brillo afinados a mano (si no, se derivan del acento). */
    val liquidTop: Color? = null,
    val liquidBottom: Color? = null,
    val glow: Color? = null,
)

object ThemeTints {
    /** Tonos de cada tema; el primero es el original de la propuesta. El clásico no tiene variantes. */
    fun forTheme(themeKey: String): List<ThemeTint> = when (themeKey) {
        "sage" -> listOf(ThemeTint("orig", "Salvia", AppThemes.Sage.accent), ThemeTint("eucalyptus", "Eucalipto", Color(0xFF4E9A86), liquidTop = Color(0xFF5FAE98), liquidBottom = Color(0xFF3E7F6E)), ThemeTint("moss", "Musgo", Color(0xFF76863E)), ThemeTint("sand", "Arena", Color(0xFFA9824F)))
        "terracotta" -> listOf(ThemeTint("orig", "Arcilla", AppThemes.Terracotta.accent), ThemeTint("coral", "Coral", Color(0xFFE0705A)), ThemeTint("cinnamon", "Canela", Color(0xFF9C6230)), ThemeTint("rose", "Rosa tostado", Color(0xFFB0566A)))
        "emerald" -> listOf(ThemeTint("orig", "Esmeralda", AppThemes.Emerald.accent), ThemeTint("jade", "Jade", Color(0xFF1A9C80), liquidTop = Color(0xFF1FA88A), liquidBottom = Color(0xFF0B5E4C), glow = Color(0xFF5EEAC4)), ThemeTint("forest", "Bosque", Color(0xFF2E6B39)), ThemeTint("olive", "Oliva", Color(0xFF5D7526)))
        "amethyst" -> listOf(ThemeTint("orig", "Amatista", AppThemes.Amethyst.accent), ThemeTint("orchid", "Orquídea", Color(0xFFD68CE6), liquidBottom = Color(0xFF5A2E6E)), ThemeTint("lavender", "Lavanda", Color(0xFF98A2F5)), ThemeTint("rose", "Rosa", Color(0xFFF08CB8)))
        "blue" -> listOf(ThemeTint("orig", "Azul", AppThemes.Blue.accent), ThemeTint("sky", "Cielo", Color(0xFF1C8BDA)), ThemeTint("indigo", "Índigo", Color(0xFF4A4CD6)), ThemeTint("teal", "Turquesa", Color(0xFF0E95A3)))
        "neon" -> listOf(ThemeTint("orig", "Cian", AppThemes.Neon.accent), ThemeTint("mint", "Menta", Color(0xFF3EEDB2)), ThemeTint("violet", "Violeta", Color(0xFFA88BFF)), ThemeTint("magenta", "Magenta", Color(0xFFFF4FD8)))
        else -> emptyList()
    }

    /** Lee «tema=tono;tema=tono» (el tono elegido se recuerda por tema). */
    fun parse(stored: String?): Map<String, String> = stored.orEmpty().split(';').mapNotNull { part ->
        part.split('=').takeIf { it.size == 2 && it[0].isNotBlank() }?.let { it[0] to it[1] }
    }.toMap()

    fun encode(map: Map<String, String>): String = map.entries.joinToString(";") { "${it.key}=${it.value}" }

    /** El tema con el tono guardado para él (o el original). */
    fun apply(theme: AppTheme, stored: String?): AppTheme {
        val key = parse(stored)[theme.key] ?: return theme
        val tint = forTheme(theme.key).firstOrNull { it.key == key } ?: return theme
        return theme.tinted(tint)
    }
}

/** Deriva el acento, sus variantes y el líquido a partir del color del tono, manteniendo fondos y textos del tema. */
fun AppTheme.tinted(tint: ThemeTint): AppTheme {
    if (tint.key == "orig") return this
    val a = tint.accent
    val black = Color.Black
    val white = Color.White
    val base = if (isDark) copy(
        accent = a, accentDark = lerp(a, white, 0.3f), accentDeep = lerp(a, white, 0.8f),
        accentLight = lerp(a, background, 0.66f), accentContainer = lerp(a, background, 0.76f), accentTop = lerp(a, white, 0.3f),
        liquidTop = lerp(a, black, 0.22f), liquidBottom = lerp(a, black, 0.74f), highlight = a, liquidGlow = lerp(a, white, 0.22f),
    ) else copy(
        accent = a, accentDark = lerp(a, black, 0.2f), accentDeep = lerp(a, black, 0.55f),
        accentLight = lerp(a, white, 0.78f), accentContainer = lerp(a, background, 0.86f), accentTop = lerp(a, white, 0.28f),
        liquidTop = if (layout == HomeLayout.EMERALD) lerp(a, white, 0.12f) else lerp(a, white, 0.42f),
        liquidBottom = if (layout == HomeLayout.EMERALD) lerp(a, black, 0.55f) else lerp(a, black, 0.06f),
        highlight = if (layout == HomeLayout.EMERALD) highlight else lerp(a, white, 0.3f),
        liquidGlow = if (layout == HomeLayout.EMERALD) lerp(a, white, 0.35f) else liquidGlow,
    )
    return base.copy(
        liquidTop = tint.liquidTop ?: base.liquidTop,
        liquidBottom = tint.liquidBottom ?: base.liquidBottom,
        liquidGlow = tint.glow ?: base.liquidGlow,
    )
}
