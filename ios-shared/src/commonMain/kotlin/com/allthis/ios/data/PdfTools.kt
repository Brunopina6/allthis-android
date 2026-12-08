package com.allthis.ios.data

/** Un PDF elegido para unir: su ruta (copia temporal), el nombre que se enseña y sus páginas. */
data class PdfPick(val path: String, val name: String, val pages: Int)

/**
 * Lista de PDF para unir, como en Android (`PdfToolsScreen`): se añaden sin repetir, se reordenan (subir y bajar) y se
 * quitan antes de unir. Funciones puras: la pantalla guarda la lista y llama a estas.
 */
object PdfMergeList {
    /** Máximo de PDF en una unión (evita quedarse sin memoria en el iPhone). */
    const val max = 30

    fun add(list: List<PdfPick>, paths: List<String>, pages: (String) -> Int): List<PdfPick> {
        val out = list.toMutableList()
        for (p in paths) {
            if (out.size >= max) break
            if (out.none { it.path == p }) out += PdfPick(p, p.substringAfterLast('/'), pages(p))
        }
        return out
    }

    fun moveUp(list: List<PdfPick>, i: Int): List<PdfPick> =
        if (i <= 0 || i > list.lastIndex) list else list.toMutableList().also { it.add(i - 1, it.removeAt(i)) }

    fun moveDown(list: List<PdfPick>, i: Int): List<PdfPick> =
        if (i < 0 || i >= list.lastIndex) list else list.toMutableList().also { it.add(i + 1, it.removeAt(i)) }

    fun remove(list: List<PdfPick>, i: Int): List<PdfPick> =
        if (i !in list.indices) list else list.toMutableList().also { it.removeAt(i) }

    fun totalPages(list: List<PdfPick>): Int = list.sumOf { it.pages }
}

/**
 * Calidades de «Comprimir». Las dos primeras son las de Android (150 ppp con JPEG 0,75 y 100 ppp con 0,6); «Mínimo»
 * (72 ppp, 0,45) es nueva y sirve para enviar por mensajería. [dpi] es la resolución a la que se rehace cada página.
 */
enum class PdfQuality(val label: String, val dpi: Int, val jpeg: Double) {
    Good("Buena calidad", 150, 0.75),
    Light("Más ligero", 100, 0.6),
    Minimum("Mínimo", 72, 0.45),
    ;

    companion object {
        /** Lado mayor de la imagen de una página, en píxeles: más no aporta y gasta memoria. */
        const val maxSidePx = 2600.0

        /** Escala de puntos PDF (1/72 pulgada) a píxeles para una página de [w]×[h] puntos. */
        fun scale(q: PdfQuality, w: Double, h: Double): Double {
            val s = q.dpi / 72.0
            val side = maxOf(w, h)
            return if (side <= 0) s else minOf(s, maxSidePx / side)
        }
    }
}

object PdfCompress {
    /** Como Android: si el resultado no pesa menos que el original, no se guarda. */
    fun worthKeeping(before: Long?, after: Long): Boolean = before == null || after < before

    fun notWorthMessage(before: Long, after: Long): String =
        "Ese PDF ya es ligero: comprimido ocuparía ${SizeFormat.bytes(maxOf(after, before))}. No se ha creado nada."

    fun doneLabel(before: Long?, after: Long): String =
        "Comprimido (" + (before?.let { SizeFormat.bytes(it) + " → " } ?: "") + SizeFormat.bytes(after) + ")"
}

/** Quitar la ubicación de varias fotos a la vez, como Android (hasta 30). */
object PhotoClean {
    const val max = 30

    fun summary(done: Int, error: String?): String = when {
        done == 0 -> error ?: "No se eligió ninguna foto."
        error != null -> "$done ${if (done == 1) "foto lista" else "fotos listas"} sin ubicación. $error"
        else -> "$done ${if (done == 1) "foto lista" else "fotos listas"} sin ubicación ni datos de la cámara."
    }
}
