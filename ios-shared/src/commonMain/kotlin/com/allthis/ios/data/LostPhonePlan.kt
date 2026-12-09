package com.allthis.ios.data

import kotlinx.serialization.Serializable

/**
 * Datos del plan «He perdido el iPhone» (9-dic). iOS no deja a las apps leer el IMEI ni el número de serie: los escribe la persona
 * (Ajustes › General › Información). Nada de esto sale del iPhone salvo en el PDF que ella misma comparte.
 */
@Serializable
data class LostPhoneInfo(
    val carrier: String = "",
    val carrierPhone: String = "",
    val bank: String = "",
    val bankPhone: String = "",
    val imei: String = "",
    val serial: String = "",
    val note: String = "",
    /** Huella de los datos con que se hizo el último PDF (para saber si ha quedado desactualizado). */
    val planHash: String = "",
    /** Cuándo se hizo el último PDF, en ms (0 = nunca). */
    val planAt: Long = 0,
)

/** Documento sencillo para el PDF: título, apartados con sus líneas y pie. */
data class PlanDoc(val title: String, val subtitle: String, val sections: List<PlanSection>, val footer: String)
data class PlanSection(val heading: String, val lines: List<String>)

/** Crea el PDF del plan con contraseña (iPhone: UIGraphicsPDFRenderer + PDFKit). null si no se pudo. */
expect object PlanPdf {
    fun build(doc: PlanDoc, password: String): ByteArray?
}

object LostPhonePlan {
    const val MIN_PASSWORD = 8
    /** Pasado un año conviene revisarlo aunque no haya cambiado nada (teléfonos del banco, compañía…). */
    const val MAX_AGE_DAYS = 365

    /** Contactos de emergencia de la ficha de emergencia: solo nombre y teléfono (nunca datos de salud). */
    fun contacts(d: AppData): List<Pair<String, String>> = d.records
        .filter { it.kind == "emergency" && it.status == "Contacto de emergencia" && it.title.isNotBlank() }
        .map { it.title.trim() to it.place.trim() }

    /** IMEI: 15 cifras (se aceptan espacios). null si está vacío; false si no tiene buena pinta. */
    fun imeiLooksRight(imei: String): Boolean? {
        val d = imei.filter { it.isDigit() }
        if (imei.isBlank()) return null
        if (d.length != 15) return false
        // Dígito de control de Luhn, como el de las tarjetas.
        val sum = d.reversed().mapIndexed { i, c -> val v = c - '0'; if (i % 2 == 1) (v * 2).let { if (it > 9) it - 9 else it } else v }.sum()
        return sum % 10 == 0
    }

    /** Lo que se usa en el PDF y, si cambia, lo deja desactualizado. Las fechas de las copias no: solo si hay copia o no. */
    fun fingerprint(d: AppData): String {
        val i = d.lostPhone
        val parts = listOf(i.carrier, i.carrierPhone, i.bank, i.bankPhone, i.imei, i.serial, i.note) +
            contacts(d).map { "${it.first}|${it.second}" } + listOf("copia=${d.backupLastAt > 0}", "boveda=${d.vaultBackupAt > 0}")
        return Docs.sha256(parts.joinToString("\u0001").encodeToByteArray()).take(16)
    }

    enum class State { NEVER, OUTDATED, OLD, OK }

    fun state(d: AppData, now: Long): State {
        val i = d.lostPhone
        if (i.planAt <= 0) return State.NEVER
        if (i.planHash != fingerprint(d)) return State.OUTDATED
        if ((now - i.planAt) / 86_400_000L > MAX_AGE_DAYS) return State.OLD
        return State.OK
    }

    fun stateText(d: AppData, now: Long): String = when (state(d, now)) {
        State.NEVER -> "Aún no lo has hecho. Hazlo ahora, con el iPhone a mano: si lo pierdes, ya no podrás."
        State.OUTDATED -> "Has cambiado datos desde que hiciste el PDF (el ${Format.date(Format.dayOf(d.lostPhone.planAt))}): conviene rehacerlo."
        State.OLD -> "El PDF tiene más de un año (es del ${Format.date(Format.dayOf(d.lostPhone.planAt))}): revisa los teléfonos y rehazlo."
        State.OK -> "Hecho el ${Format.date(Format.dayOf(d.lostPhone.planAt))}. Está al día."
    }

    /** ¿Se avisa en el Inicio? Solo si ya se hizo alguna vez y ha quedado desactualizado o viejo (no se insiste a quien no lo quiere). */
    fun shouldWarn(d: AppData, now: Long): Boolean = state(d, now).let { it == State.OUTDATED || it == State.OLD }

    private fun blank(v: String, hint: String) = v.trim().ifBlank { "________________  ($hint)" }

    /** Contenido del PDF con los datos de ahora. */
    fun content(d: AppData, now: Long): PlanDoc {
        val i = d.lostPhone
        val carrier = i.carrier.trim().ifBlank { "tu compañía de teléfono" }
        val bank = i.bank.trim().ifBlank { "tu banco" }
        val contacts = contacts(d)
        return PlanDoc(
            title = "Si pierdo el iPhone o me lo roban",
            subtitle = "Pasos en orden. Haz lo que puedas desde otro móvil, una tableta o un ordenador.",
            sections = listOf(
                PlanSection("1. Localizarlo y bloquearlo", listOf(
                    "Entra en icloud.com/find con tu cuenta de Apple (o usa la app Buscar en otro dispositivo de Apple).",
                    "Pon el iPhone en «Modo perdido»: se bloquea, se suspende Apple Pay y puedes enseñar un teléfono de contacto.",
                    "Si no lo vas a recuperar, bórralo desde ahí. No lo quites de tu cuenta: así nadie más puede usarlo.",
                )),
                PlanSection("2. Bloquear la línea", listOf(
                    "Llama a $carrier" + (i.carrierPhone.trim().takeIf { it.isNotBlank() }?.let { " ($it)" } ?: "") + " para bloquear la SIM y pedir un duplicado.",
                    "Así nadie puede recibir tus SMS de códigos ni llamar a tu cargo.",
                )),
                PlanSection("3. Datos del iPhone (para la denuncia y la compañía)", listOf(
                    "IMEI: " + blank(i.imei, "Ajustes › General › Información, o marca *#06#"),
                    "Número de serie: " + blank(i.serial, "Ajustes › General › Información"),
                    "También vienen en la caja y en la factura.",
                )),
                PlanSection("4. Cambiar contraseñas", listOf(
                    "Cuenta de Apple: appleid.apple.com (o desde otro dispositivo de Apple).",
                    "Cuenta de Google: myaccount.google.com/security, si la usas.",
                    "Correo, banca en línea y redes que tuvieras abiertas en el iPhone.",
                )),
                PlanSection("5. Banco y tarjetas", listOf(
                    "Llama a $bank" + (i.bankPhone.trim().takeIf { it.isNotBlank() }?.let { " ($it)" } ?: "") + " si crees que pueden usar tus tarjetas o la app del banco.",
                    "Desde icloud.com/find también se pueden quitar las tarjetas de Apple Pay.",
                )),
                PlanSection("6. Denuncia", listOf(
                    "Denuncia el robo o la pérdida en la Policía Nacional, la Guardia Civil o la policía autonómica, con el IMEI.",
                    "Guarda una copia: la piden la compañía y el seguro.",
                )),
                PlanSection("7. Personas de contacto", if (contacts.isEmpty()) listOf("No tienes contactos de emergencia en AllThis (Salud › Ficha de emergencia).")
                else contacts.map { (n, p) -> if (p.isBlank()) n else "$n: $p" }),
                PlanSection("8. Tus copias", listOf(
                    "Copia de AllThis: " + (if (d.backupLastAt > 0) "la última es del ${Format.date(Format.dayOf(d.backupLastAt))}" else "no habías hecho ninguna") + ".",
                    "Copia de la bóveda: " + (if (d.vaultBackupAt > 0) "la última es del ${Format.date(Format.dayOf(d.vaultBackupAt))}" else "no habías hecho ninguna") + ".",
                    "Están donde las guardaste (iCloud Drive, ordenador…): AllThis no sube nada a internet por su cuenta.",
                    "Para recuperarlas necesitas sus contraseñas. No van en este PDF.",
                )),
            ) + (i.note.trim().takeIf { it.isNotBlank() }?.let { listOf(PlanSection("Notas", it.lines().filter { l -> l.isNotBlank() })) } ?: emptyList()),
            footer = "Hecho con AllThis el ${Format.date(Format.dayOf(now))}. Imprímelo o dáselo a alguien de confianza. No lleva datos de salud ni contraseñas.",
        )
    }

    /** Texto plano del plan (vista previa en la pantalla). */
    fun text(doc: PlanDoc): String = buildString {
        appendLine(doc.title); appendLine(doc.subtitle)
        doc.sections.forEach { s -> appendLine(); appendLine(s.heading); s.lines.forEach { appendLine("• $it") } }
        appendLine(); append(doc.footer)
    }

    /** Problema con la contraseña del PDF, o null si vale. */
    fun passwordProblem(password: String, repeat: String): String? = when {
        password.length < MIN_PASSWORD -> "La contraseña del PDF debe tener al menos $MIN_PASSWORD caracteres."
        password != repeat -> "Las contraseñas no coinciden."
        else -> null
    }
}

/** Guarda los datos escritos a mano del plan (sin tocar cuándo se hizo el PDF). */
fun Store.saveLostPhoneInfo(info: LostPhoneInfo) = update { d ->
    d.copy(lostPhone = info.copy(carrier = info.carrier.trim(), carrierPhone = info.carrierPhone.trim(), bank = info.bank.trim(), bankPhone = info.bankPhone.trim(),
        imei = info.imei.trim(), serial = info.serial.trim(), note = info.note.trim(), planHash = d.lostPhone.planHash, planAt = d.lostPhone.planAt))
}

/** Anota que se ha hecho el PDF con los datos de ahora. */
fun Store.markLostPhonePlan(at: Long = Store.now()) = update { d -> d.copy(lostPhone = d.lostPhone.copy(planHash = LostPhonePlan.fingerprint(d), planAt = at)) }
