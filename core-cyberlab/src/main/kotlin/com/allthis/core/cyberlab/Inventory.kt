package com.allthis.core.cyberlab

/**
 * Un equipo visto en la red propia. Android 10+ no deja leer la MAC de otros equipos (ni la tabla ARP), así que la
 * identidad es el nombre anunciado (mDNS/rDNS) si lo hay y, si no, la IP (que puede cambiar con el DHCP).
 */
data class Device(
    val ip: String,
    val names: List<String> = emptyList(),
    val services: List<String> = emptyList(),
    val alias: String? = null,
    val firstSeen: Long = 0,
    val lastSeen: Long = 0,
) {
    val displayName: String get() = alias?.takeIf { it.isNotBlank() } ?: names.firstOrNull() ?: ip
    /** Clave estable: primer nombre anunciado normalizado; si no hay, la IP. */
    val key: String get() = names.firstOrNull()?.let { "n:" + normName(it) } ?: "ip:$ip"
    override fun toString() = "Device(${Ipv4.mask(ip)}, names=${names.size}, services=${services.size})"

    companion object {
        fun normName(n: String) = n.trim().lowercase().removeSuffix(".").removeSuffix(".local")
    }
}

/** Un servicio anunciado por mDNS/DNS-SD (NsdManager). */
data class MdnsService(val name: String, val type: String, val ip: String?)

data class InventorySnapshot(val id: String, val at: Long, val subnet: String, val devices: List<Device>) {
    override fun toString() = "InventorySnapshot($subnet, devices=${devices.size})"
}

data class InventoryDiff(val added: List<Device>, val gone: List<Device>, val kept: List<Device>)

object Inventory {
    /** Tipos mDNS que se buscan (DNS-SD). */
    val MDNS_TYPES = listOf(
        "_http._tcp", "_https._tcp", "_ipp._tcp", "_ipps._tcp", "_printer._tcp", "_pdl-datastream._tcp", "_googlecast._tcp",
        "_airplay._tcp", "_raop._tcp", "_adb._tcp", "_adb-tls-connect._tcp", "_smb._tcp", "_afpovertcp._tcp", "_ssh._tcp",
        "_sftp-ssh._tcp", "_workstation._tcp", "_hap._tcp", "_spotify-connect._tcp", "_androidtvremote2._tcp", "_homekit._tcp",
        "_device-info._tcp", "_companion-link._tcp", "_mqtt._tcp", "_rfb._tcp",
    )

    private val serviceLabels = mapOf(
        "_http._tcp" to "Web", "_https._tcp" to "Web cifrada", "_ipp._tcp" to "Impresora", "_ipps._tcp" to "Impresora",
        "_printer._tcp" to "Impresora", "_pdl-datastream._tcp" to "Impresora", "_googlecast._tcp" to "Chromecast / Google Cast",
        "_airplay._tcp" to "AirPlay", "_raop._tcp" to "AirPlay audio", "_adb._tcp" to "Depuración ADB",
        "_adb-tls-connect._tcp" to "Depuración inalámbrica ADB", "_smb._tcp" to "Carpetas compartidas (SMB)",
        "_afpovertcp._tcp" to "Carpetas compartidas (AFP)", "_ssh._tcp" to "SSH", "_sftp-ssh._tcp" to "SFTP",
        "_workstation._tcp" to "Ordenador", "_hap._tcp" to "HomeKit", "_homekit._tcp" to "HomeKit",
        "_spotify-connect._tcp" to "Spotify Connect", "_androidtvremote2._tcp" to "Android TV", "_device-info._tcp" to "Información de equipo",
        "_companion-link._tcp" to "Apple", "_mqtt._tcp" to "MQTT", "_rfb._tcp" to "Pantalla remota (VNC)",
    )

    fun serviceLabel(type: String): String {
        val t = type.trim().trimEnd('.').lowercase().removeSuffix(".local")
        return serviceLabels[t] ?: t
    }

    /**
     * Une el barrido y los anuncios mDNS (solo los de IPs dentro de [subnet]) en una lista de equipos ordenada por IP.
     * [rdns]: nombres de la resolución inversa (si el router los da).
     */
    fun merge(subnet: Ipv4Subnet, alive: List<HostProbe>, mdns: List<MdnsService>, rdns: Map<String, String>, now: Long): List<Device> {
        val byIp = LinkedHashMap<String, Pair<MutableList<String>, MutableList<String>>>()
        fun slot(ip: String) = byIp.getOrPut(ip) { mutableListOf<String>() to mutableListOf() }
        alive.filter { subnet.contains(it.ip) }.forEach { slot(it.ip) }
        mdns.forEach { s ->
            val ip = s.ip ?: return@forEach
            if (!subnet.contains(ip)) return@forEach
            val (names, services) = slot(ip)
            val n = s.name.trim()
            if (n.isNotEmpty() && names.none { it.equals(n, true) }) names += n
            val label = serviceLabel(s.type)
            if (label !in services) services += label
        }
        rdns.forEach { (ip, name) ->
            if (ip in byIp && name.isNotBlank() && name != ip) {
                val names = byIp.getValue(ip).first
                if (names.none { it.equals(name, true) }) names += name
            }
        }
        return byIp.map { (ip, v) -> Device(ip, v.first.toList(), v.second.sorted(), null, now, now) }
            .sortedBy { Ipv4.parse(it.ip)?.toLong()?.and(0xFFFFFFFFL) ?: Long.MAX_VALUE }
    }

    /**
     * Compara con el inventario anterior: «nuevo» (no estaba), «ya no visto» (estaba y ahora no responde) y
     * los que siguen (conservan alias y primera vez vista). Se empareja primero por nombre y luego por IP.
     */
    fun diff(previous: List<Device>, current: List<Device>): InventoryDiff {
        val unmatchedPrev = previous.toMutableList()
        val added = ArrayList<Device>()
        val kept = ArrayList<Device>()
        // 1) por nombre anunciado
        val pending = ArrayList<Device>()
        for (c in current) {
            val m = if (c.names.isNotEmpty()) unmatchedPrev.firstOrNull { p -> p.names.any { pn -> c.names.any { Device.normName(it) == Device.normName(pn) } } } else null
            if (m != null) { unmatchedPrev.remove(m); kept += c.copy(alias = m.alias, firstSeen = m.firstSeen.takeIf { it > 0 } ?: c.firstSeen) } else pending += c
        }
        // 2) por IP (solo con anteriores sin nombre o cuyo nombre no apareció)
        for (c in pending) {
            val m = unmatchedPrev.firstOrNull { it.ip == c.ip && (it.names.isEmpty() || c.names.isEmpty()) }
            if (m != null) { unmatchedPrev.remove(m); kept += c.copy(alias = m.alias, names = (c.names + m.names).distinct(), firstSeen = m.firstSeen.takeIf { it > 0 } ?: c.firstSeen) }
            else added += c
        }
        return InventoryDiff(added, unmatchedPrev.toList(), kept)
    }

    fun findings(d: InventoryDiff, firstRun: Boolean): List<Finding> {
        val out = ArrayList<Finding>()
        out += Finding("${d.added.size + d.kept.size} equipos vistos", "Visibles en este análisis (equipos apagados o que no responden no aparecen).", Severity.INFO, true)
        if (!firstRun) {
            d.added.forEach { out += Finding("Dispositivo nuevo: ${it.displayName} (${it.ip})", "No estaba en el inventario anterior." + servicesText(it), Severity.LOW, true, "Comprueba que lo reconoces. Si no, cambia la contraseña de la Wi-Fi.") }
            d.gone.forEach { out += Finding("Ya no visto: ${it.displayName}", "Estaba en el inventario anterior (${it.ip}) y ahora no responde.", Severity.INFO, true) }
        }
        (d.added + d.kept).filter { dev -> dev.services.any { "ADB" in it } }.forEach {
            out += Finding("Depuración ADB anunciada en ${it.displayName}", "El equipo anuncia ADB por la red (indicio por mDNS).", Severity.MEDIUM, false, "Desactiva la depuración por red cuando no la uses.")
        }
        return out
    }

    private fun servicesText(d: Device) = if (d.services.isEmpty()) "" else " Servicios: ${d.services.joinToString()}."
}
