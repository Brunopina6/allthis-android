package com.allthis.core.designsystem.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * Paletas de la VISTA PREVIA del diseño nuevo de Inicio (pendiente del visto bueno del propietario).
 * Todas son claras y pastel, como pide DESIGN_SYSTEM.md; solo cambian el fondo y el color de acento.
 */
@Immutable
data class HomePalette(
    val key: String,
    val name: String,
    /** Fondo de la pantalla. */
    val background: Color,
    /** Tarjeta del saludo y fichas seleccionadas. */
    val container: Color,
    val containerBorder: Color,
    /** Anillo, iconos y botones. */
    val accent: Color,
    /** Botón «+» (degradado de arriba a abajo). */
    val accentTop: Color,
    /** Títulos sobre [container]. */
    val deep: Color,
)

object HomePalettes {
    val Sage = HomePalette("sage", "Salvia", AllThisColors.Background, AllThisColors.SageContainer, AllThisColors.SageLight,
        AllThisColors.Sage, Color(0xFF6E9E70), AllThisColors.SageDeep)
    /** Crema cálida con terracota suave. */
    val Sand = HomePalette("sand", "Arena", Color(0xFFFBF6EF), Color(0xFFF7E6D8), Color(0xFFEFD3BE),
        Color(0xFFC0714A), Color(0xFFD68B62), Color(0xFF7E3F22))
    /** Azules de mar claros. */
    val Sea = HomePalette("sea", "Mar", Color(0xFFF4F8FA), Color(0xFFDDEDF4), Color(0xFFC4DFEA),
        Color(0xFF3F84A8), Color(0xFF5E9EC0), Color(0xFF214F67))
    val Lavender = HomePalette("lavender", "Lavanda", Color(0xFFF8F6FB), Color(0xFFEAE4F6), Color(0xFFD9CFEE),
        Color(0xFF7562B3), Color(0xFF8E7DC7), Color(0xFF45367F))

    val all = listOf(Sand, Sea, Lavender, Sage)

    fun byKey(key: String?) = all.firstOrNull { it.key == key } ?: Sand
}
