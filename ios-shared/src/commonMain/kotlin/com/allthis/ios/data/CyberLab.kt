package com.allthis.ios.data

// CyberLab en el iPhone: la parte que iOS permite (contraseñas, inspección de URL/QR sin abrirlos y huella y tipo real
// de un archivo). Adaptado de core-cyberlab (Android) a Kotlin común. En iPhone no se escanea la red ni los puertos ni
// se inspeccionan apps: iOS no lo permite a las apps.

/** Bytes aleatorios criptográficamente seguros del sistema (SecRandomCopyBytes en iOS; SecureRandom en el ordenador). */
expect object SecureBytes {
    fun next(n: Int): ByteArray
}

/** Enteros uniformes a partir de [SecureBytes], sin sesgo de módulo (se descartan los valores sobrantes). */
object CyberRandom {
    /** Número uniforme en 0 until [bound]. */
    fun below(bound: Int): Int {
        require(bound > 0)
        if (bound == 1) return 0
        val range = 1L shl 32
        // Mayor múltiplo de [bound] que cabe en 32 bits: lo que queda por encima se rechaza.
        val limit = range - range % bound
        while (true) {
            val b = SecureBytes.next(4)
            val v = ((b[0].toLong() and 255) shl 24) or ((b[1].toLong() and 255) shl 16) or ((b[2].toLong() and 255) shl 8) or (b[3].toLong() and 255)
            if (v < limit) return (v % bound).toInt()
        }
    }
}

enum class Severity(val label: String, val rank: Int) {
    INFO("Informativo", 0), LOW("Bajo", 1), MEDIUM("Medio", 2), HIGH("Alto", 3)
}

/** Un hallazgo: [confirmed] = comprobado; si no, es un indicio que hay que verificar. */
data class Finding(
    val title: String,
    val detail: String,
    val severity: Severity,
    val confirmed: Boolean,
    val recommendation: String = "",
)

/** Informe en texto plano para compartir. No incluye nombres de archivo ni datos personales innecesarios. */
object CyberReport {
    fun plain(kind: String, target: String, findings: List<Finding>, notes: List<String> = emptyList()): String = buildString {
        val now = Format.nowLocal()
        val max = findings.maxByOrNull { it.severity.rank }?.severity ?: Severity.INFO
        appendLine("CyberLab · $kind")
        appendLine("Fecha: ${Format.date(now.date.toString())}, ${now.hour.toString().padStart(2, '0')}:${now.minute.toString().padStart(2, '0')}")
        appendLine("Destino: $target")
        appendLine("Severidad máxima: ${max.label}")
        appendLine()
        appendLine("Hallazgos (${findings.size}):")
        if (findings.isEmpty()) appendLine("Sin hallazgos.")
        findings.sortedWith(compareByDescending<Finding> { it.severity.rank }.thenByDescending { it.confirmed }).forEachIndexed { i, f ->
            appendLine("${i + 1}. [${f.severity.label}] [${if (f.confirmed) "confirmado" else "indicio"}] ${f.title}")
            if (f.detail.isNotBlank()) appendLine("   ${f.detail}")
            if (f.recommendation.isNotBlank()) appendLine("   Recomendación: ${f.recommendation}")
        }
        if (notes.isNotEmpty()) { appendLine(); appendLine("Notas:"); notes.forEach { appendLine("- $it") } }
        appendLine()
        append("Generado con AllThis CyberLab en el iPhone. «Indicio» = señal que conviene verificar.")
    }

    /** El mismo informe en Markdown, con el formato del de Android (`ReportFormatter.markdown`). */
    fun markdown(kind: String, target: String, findings: List<Finding>, notes: List<String> = emptyList(), at: Long = Store.now(), scope: String = defaultScope): String = buildString {
        val max = findings.maxByOrNull { it.severity.rank }?.severity ?: Severity.INFO
        appendLine("# CyberLab · $kind")
        appendLine()
        appendLine("- **Fecha:** ${formatMillis(at)}")
        appendLine("- **Equipo o destino:** ${md(target)}")
        appendLine("- **Alcance autorizado:** ${md(scope)}")
        appendLine("- **Severidad máxima:** ${max.label}")
        appendLine()
        appendLine("## Hallazgos (${findings.size})")
        appendLine()
        if (findings.isEmpty()) appendLine("Sin hallazgos.")
        findings.sortedWith(compareByDescending<Finding> { it.severity.rank }.thenByDescending { it.confirmed }).forEachIndexed { i, f ->
            appendLine("${i + 1}. **${md(f.title)}** — ${f.severity.label} · ${if (f.confirmed) "confirmado" else "indicio"}")
            if (f.detail.isNotBlank()) appendLine("   - ${md(f.detail)}")
            if (f.recommendation.isNotBlank()) appendLine("   - Recomendación: ${md(f.recommendation)}")
        }
        if (notes.isNotEmpty()) {
            appendLine()
            appendLine("## Notas")
            appendLine()
            notes.forEach { appendLine("- ${md(it)}") }
        }
        appendLine()
        append("_Generado con AllThis CyberLab en el iPhone. Uso defensivo sobre equipos propios o autorizados. «Confirmado» = comprobado por la app; «indicio» = señal que conviene verificar._")
    }

    /** Alcance por defecto: CyberLab en iPhone solo mira el propio teléfono y lo que la persona elige. */
    const val defaultScope = "Este iPhone y el destino elegido por el usuario"

    /** Evita que un texto con `*`, `_` o saltos de línea rompa el Markdown. */
    private fun md(s: String): String = s.replace("\r", " ").replace("\n", " ").replace("*", "\\*").replace("_", "\\_")

    /** Nombre de archivo seguro: «cyberlab-certificado-tls-20261208-1015.md». */
    fun fileName(kind: String, at: Long): String {
        val slug = kind.lowercase().map { c ->
            when (c) { 'á' -> 'a'; 'é' -> 'e'; 'í' -> 'i'; 'ó' -> 'o'; 'ú', 'ü' -> 'u'; 'ñ' -> 'n'; else -> if (c in 'a'..'z' || c in '0'..'9') c else '-' }
        }.joinToString("").split('-').filter { it.isNotEmpty() }.joinToString("-").take(40).ifEmpty { "informe" }
        val dt = Time.local(at)
        fun two(n: Int) = n.toString().padStart(2, '0')
        return "cyberlab-$slug-${dt.date.toString().replace("-", "")}-${two(dt.hour)}${two(dt.minute)}.md"
    }
}
