package com.allthis.core.cyberlab

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class Severity(val label: String, val rank: Int) {
    INFO("Informativo", 0), LOW("Bajo", 1), MEDIUM("Medio", 2), HIGH("Alto", 3)
}

/** Un hallazgo: [confirmed] = comprobado (p. ej. el puerto responde); si no, es un indicio que hay que verificar. */
data class Finding(
    val title: String,
    val detail: String,
    val severity: Severity,
    val confirmed: Boolean,
    val recommendation: String = "",
)

enum class ReportKind(val label: String) {
    INVENTORY("Inventario de la red"), PORTS("Puertos de un equipo"), DIAGNOSIS("Diagnóstico de conexión"),
    URL("Inspección de URL"), APK("Señales de una app"), CERT("Certificado TLS"),
}

/**
 * Informe de un análisis. [target] y [scope] los escribe la app (equipo y alcance autorizado); no se incluyen
 * datos personales innecesarios: ni SSID, ni MAC, ni nombres de archivos.
 */
data class Report(
    val id: String,
    val kind: ReportKind,
    val createdAt: Long,
    val target: String,
    val scope: String,
    val findings: List<Finding>,
    val notes: List<String> = emptyList(),
) {
    val maxSeverity: Severity get() = findings.maxByOrNull { it.severity.rank }?.severity ?: Severity.INFO
    override fun toString() = "Report(${kind.name}, findings=${findings.size})"
}

object ReportFormatter {
    private fun date(ms: Long, zone: ZoneId) =
        DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.forLanguageTag("es-ES")).withZone(zone).format(Instant.ofEpochMilli(ms))

    private fun sorted(r: Report) = r.findings.sortedWith(compareByDescending<Finding> { it.severity.rank }.thenByDescending { it.confirmed })

    /** Markdown compartible. */
    fun markdown(r: Report, zone: ZoneId = ZoneId.systemDefault()): String = buildString {
        appendLine("# CyberLab · ${r.kind.label}")
        appendLine()
        appendLine("- **Fecha:** ${date(r.createdAt, zone)}")
        appendLine("- **Equipo o destino:** ${r.target}")
        appendLine("- **Alcance autorizado:** ${r.scope}")
        appendLine("- **Severidad máxima:** ${r.maxSeverity.label}")
        appendLine()
        appendLine("## Hallazgos (${r.findings.size})")
        appendLine()
        if (r.findings.isEmpty()) appendLine("Sin hallazgos.")
        sorted(r).forEachIndexed { i, f ->
            appendLine("${i + 1}. **${f.title}** — ${f.severity.label} · ${if (f.confirmed) "confirmado" else "indicio"}")
            if (f.detail.isNotBlank()) appendLine("   - ${f.detail}")
            if (f.recommendation.isNotBlank()) appendLine("   - Recomendación: ${f.recommendation}")
        }
        if (r.notes.isNotEmpty()) {
            appendLine()
            appendLine("## Notas")
            appendLine()
            r.notes.forEach { appendLine("- $it") }
        }
        appendLine()
        appendLine("_Generado con AllThis CyberLab. Uso defensivo sobre equipos propios o autorizados. «Confirmado» = comprobado por la app; «indicio» = señal que conviene verificar._")
    }

    /** Texto plano (sin marcas de Markdown). */
    fun plain(r: Report, zone: ZoneId = ZoneId.systemDefault()): String = buildString {
        appendLine("CyberLab · ${r.kind.label}")
        appendLine("Fecha: ${date(r.createdAt, zone)}")
        appendLine("Equipo o destino: ${r.target}")
        appendLine("Alcance autorizado: ${r.scope}")
        appendLine("Severidad máxima: ${r.maxSeverity.label}")
        appendLine()
        appendLine("Hallazgos (${r.findings.size}):")
        if (r.findings.isEmpty()) appendLine("Sin hallazgos.")
        sorted(r).forEachIndexed { i, f ->
            appendLine("${i + 1}. [${f.severity.label}] [${if (f.confirmed) "confirmado" else "indicio"}] ${f.title}")
            if (f.detail.isNotBlank()) appendLine("   ${f.detail}")
            if (f.recommendation.isNotBlank()) appendLine("   Recomendación: ${f.recommendation}")
        }
        if (r.notes.isNotEmpty()) { appendLine(); appendLine("Notas:"); r.notes.forEach { appendLine("- $it") } }
    }

    /** Nombre de archivo seguro para compartir. */
    fun fileName(r: Report, markdown: Boolean, zone: ZoneId = ZoneId.systemDefault()): String {
        val d = DateTimeFormatter.ofPattern("yyyyMMdd-HHmm").withZone(zone).format(Instant.ofEpochMilli(r.createdAt))
        return "cyberlab-${r.kind.name.lowercase()}-$d." + if (markdown) "md" else "txt"
    }
}
