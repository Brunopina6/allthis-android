package com.allthis.core.cyberlab

/** Qué suele haber detrás de un puerto TCP y qué conviene hacer. El servicio es probable, no comprobado. */
data class PortInfo(val port: Int, val service: String, val severity: Severity, val advice: String)

object PortAdvice {
    private val table: Map<Int, PortInfo> = listOf(
        PortInfo(21, "FTP", Severity.MEDIUM, "FTP envía usuario y contraseña sin cifrar. Usa SFTP o desactívalo si no lo usas."),
        PortInfo(22, "SSH", Severity.LOW, "Normal en servidores y NAS. Usa claves en lugar de contraseñas y no lo abras a Internet en el router."),
        PortInfo(23, "Telnet", Severity.HIGH, "Telnet abierto es un riesgo: todo viaja sin cifrar y es un objetivo habitual de malware. Desactívalo en el equipo."),
        PortInfo(25, "SMTP", Severity.LOW, "Servidor de correo. Raro en casa: comprueba que el equipo debe tenerlo."),
        PortInfo(53, "DNS", Severity.INFO, "Normal en el router. En otro equipo, comprueba que es un servidor DNS tuyo (p. ej. Pi-hole)."),
        PortInfo(80, "HTTP (web sin cifrar)", Severity.LOW, "Panel web sin cifrar: cambia la contraseña por defecto y usa HTTPS si el equipo lo permite."),
        PortInfo(110, "POP3", Severity.LOW, "Correo sin cifrar. Usa la versión cifrada (995)."),
        PortInfo(139, "NetBIOS/SMB", Severity.MEDIUM, "Compartir archivos de Windows (antiguo). Desactiva SMBv1 y comparte solo lo necesario."),
        PortInfo(143, "IMAP", Severity.LOW, "Correo sin cifrar. Usa la versión cifrada (993)."),
        PortInfo(443, "HTTPS", Severity.INFO, "Web cifrada. Mantén el equipo actualizado y con contraseña propia."),
        PortInfo(445, "SMB (carpetas compartidas)", Severity.MEDIUM, "Carpetas compartidas. Desactiva SMBv1, usa contraseña y no lo abras nunca a Internet."),
        PortInfo(548, "AFP", Severity.LOW, "Compartir archivos de Apple (antiguo). Si no lo usas, desactívalo."),
        PortInfo(554, "RTSP (vídeo)", Severity.MEDIUM, "Típico de cámaras. Cambia la contraseña por defecto y actualiza el firmware."),
        PortInfo(631, "IPP (impresora)", Severity.INFO, "Impresión en red. Normal en impresoras."),
        PortInfo(1883, "MQTT", Severity.MEDIUM, "Domótica sin cifrar. Activa usuario y contraseña o usa MQTT con TLS (8883)."),
        PortInfo(2323, "Telnet alternativo", Severity.HIGH, "Telnet en un puerto alternativo: riesgo alto. Desactívalo."),
        PortInfo(3306, "MySQL/MariaDB", Severity.MEDIUM, "Base de datos accesible desde la red. Limítala al propio equipo si no hace falta."),
        PortInfo(3389, "Escritorio remoto (RDP)", Severity.HIGH, "Escritorio remoto abierto: actívalo solo cuando lo uses, con contraseña fuerte y nunca hacia Internet."),
        PortInfo(5000, "UPnP / panel web", Severity.LOW, "Suele ser un panel o UPnP. Si no lo reconoces, revisa el equipo."),
        PortInfo(5432, "PostgreSQL", Severity.MEDIUM, "Base de datos accesible desde la red. Limítala si no hace falta."),
        PortInfo(5555, "ADB (depuración Android)", Severity.HIGH, "Depuración ADB por red abierta: cualquiera de la red podría pedir control. Desactívala cuando no la uses."),
        PortInfo(5900, "VNC", Severity.HIGH, "Control remoto VNC. Úsalo con contraseña fuerte y desactívalo cuando no lo uses."),
        PortInfo(6379, "Redis", Severity.HIGH, "Redis suele venir sin contraseña. No debería ser accesible desde otros equipos."),
        PortInfo(7547, "TR-069 (gestión del operador)", Severity.MEDIUM, "Gestión remota del router por el operador. Normal solo en el router."),
        PortInfo(8008, "Chromecast / HTTP alternativo", Severity.INFO, "Habitual en Chromecast y televisores."),
        PortInfo(8009, "Chromecast", Severity.INFO, "Habitual en Chromecast y televisores."),
        PortInfo(8080, "HTTP alternativo", Severity.LOW, "Panel web o proxy sin cifrar. Cambia la contraseña por defecto."),
        PortInfo(8443, "HTTPS alternativo", Severity.INFO, "Panel web cifrado. Mantén el equipo actualizado."),
        PortInfo(8883, "MQTT con TLS", Severity.INFO, "Domótica cifrada."),
        PortInfo(9000, "Panel web / servicios varios", Severity.LOW, "Suele ser un panel (Portainer, NAS…). Comprueba que tiene contraseña propia."),
        PortInfo(9100, "Impresión directa (JetDirect)", Severity.LOW, "Impresora. Normal, pero cualquiera de la red puede imprimir."),
        PortInfo(27017, "MongoDB", Severity.HIGH, "Base de datos que a menudo viene sin contraseña. No debería ser accesible desde la red."),
        PortInfo(62078, "Sincronización de iPhone", Severity.INFO, "Normal en un iPhone o iPad."),
    ).associateBy { it.port }

    /** Lista corta de puertos comunes que se comprueban por defecto. */
    val common: List<Int> = table.keys.sorted()

    fun of(port: Int): PortInfo = table[port] ?: PortInfo(port, "Desconocido", Severity.LOW, "Puerto abierto sin servicio conocido. Si no sabes qué es, revisa qué programa lo usa en ese equipo.")
}

/** Lista de puertos escrita por el usuario: «22, 80, 8000-8100». Máximo [MAX_PORTS]. */
object PortSpec {
    const val MAX_PORTS = 1024

    sealed interface Parsed {
        data class Ok(val ports: List<Int>) : Parsed
        data class Error(val message: String) : Parsed
    }

    fun parse(text: String): Parsed {
        val out = sortedSetOf<Int>()
        val parts = text.split(',', ' ', ';').map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.isEmpty()) return Parsed.Error("Escribe al menos un puerto.")
        for (p in parts) {
            val range = p.split('-')
            if (range.size > 2) return Parsed.Error("«$p» no es un puerto ni un rango.")
            val a = range[0].toIntOrNull()
            val b = range.getOrNull(1)?.toIntOrNull() ?: if (range.size == 1) a else null
            if (a == null || b == null || a !in 1..65535 || b !in 1..65535 || b < a) return Parsed.Error("«$p» no es válido (1–65535).")
            if (b - a + 1 > MAX_PORTS) return Parsed.Error("Como mucho $MAX_PORTS puertos por análisis.")
            for (x in a..b) { out += x; if (out.size > MAX_PORTS) return Parsed.Error("Como mucho $MAX_PORTS puertos por análisis.") }
        }
        return Parsed.Ok(out.toList())
    }
}
