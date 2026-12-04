package com.allthis.core.security

/** Reglas para la contraseña de recuperación de las copias. */
object PasswordPolicy {
    const val MIN_LENGTH = 10

    /** null si es válida; si no, el motivo en español. */
    fun problem(password: String, confirm: String? = null): String? = when {
        password.length < MIN_LENGTH -> "Usa al menos $MIN_LENGTH caracteres"
        password.isBlank() -> "La contraseña no puede estar vacía"
        password.toSet().size < 4 -> "Demasiado repetitiva"
        password.lowercase() in COMMON -> "Es demasiado común"
        confirm != null && confirm != password -> "Las contraseñas no coinciden"
        else -> null
    }

    private val COMMON = setOf("1234567890", "contraseña", "contrasena1", "password12", "qwertyuiop", "allthis123", "0123456789", "1111111111")
}
