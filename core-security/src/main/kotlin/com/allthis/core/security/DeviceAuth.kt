package com.allthis.core.security

import android.app.KeyguardManager
import android.content.Context
import android.content.ContextWrapper
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

enum class AuthAvailability(val label: String) {
    BIOMETRIC("Huella, rostro o bloqueo de pantalla"),
    CREDENTIAL_ONLY("Bloqueo de pantalla (PIN, patrón o contraseña)"),
    NOT_SECURE("El teléfono no tiene bloqueo de pantalla"),
}

sealed interface AuthResult {
    data object Success : AuthResult
    data object Cancelled : AuthResult
    data class Error(val message: String) : AuthResult
}

/** Autenticación con huella/rostro o, si no hay, con el PIN/patrón del teléfono. */
object DeviceAuth {
    private const val AUTHENTICATORS = BIOMETRIC_WEAK or DEVICE_CREDENTIAL

    fun availability(context: Context): AuthAvailability {
        val km = context.getSystemService(KeyguardManager::class.java)
        if (km?.isDeviceSecure != true) return AuthAvailability.NOT_SECURE
        val bio = BiometricManager.from(context).canAuthenticate(BIOMETRIC_WEAK)
        return if (bio == BiometricManager.BIOMETRIC_SUCCESS) AuthAvailability.BIOMETRIC else AuthAvailability.CREDENTIAL_ONLY
    }

    fun findActivity(context: Context): FragmentActivity? {
        var c = context
        while (c is ContextWrapper) { if (c is FragmentActivity) return c; c = c.baseContext }
        return null
    }

    suspend fun authenticate(activity: FragmentActivity, title: String, subtitle: String? = null): AuthResult {
        if (availability(activity) == AuthAvailability.NOT_SECURE) return AuthResult.Error("Configura un bloqueo de pantalla en el teléfono para usar esta protección")
        UnlockSession.authInProgress = true
        try { return prompt(activity, title, subtitle) } finally {
            UnlockSession.authInProgress = false
            UnlockSession.lastAuthEndedAt = System.currentTimeMillis()
        }
    }

    /** Pide autenticación y, si es correcta, desbloquea [key] en la sesión. */
    suspend fun unlock(activity: FragmentActivity, key: String, title: String, subtitle: String? = null): AuthResult =
        authenticate(activity, title, subtitle).also { if (it == AuthResult.Success) UnlockSession.unlock(key) }

    /** Una sola autenticación desbloquea varios módulos (p. ej. desde el buscador). */
    suspend fun unlockAll(activity: FragmentActivity, keys: Collection<String>, title: String, subtitle: String? = null): AuthResult =
        authenticate(activity, title, subtitle).also { if (it == AuthResult.Success) keys.forEach(UnlockSession::unlock) }

    private suspend fun prompt(activity: FragmentActivity, title: String, subtitle: String?): AuthResult {
        return suspendCancellableCoroutine { cont ->
            val prompt = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) { if (cont.isActive) cont.resume(AuthResult.Success) }
                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    if (!cont.isActive) return
                    val cancelled = errorCode == BiometricPrompt.ERROR_USER_CANCELED || errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON || errorCode == BiometricPrompt.ERROR_CANCELED
                    cont.resume(if (cancelled) AuthResult.Cancelled else AuthResult.Error(errString.toString()))
                }
            })
            val info = BiometricPrompt.PromptInfo.Builder()
                .setTitle(title)
                .apply { subtitle?.let(::setSubtitle) }
                .setAllowedAuthenticators(AUTHENTICATORS)
                .setConfirmationRequired(false)
                .build()
            prompt.authenticate(info)
            cont.invokeOnCancellation { runCatching { prompt.cancelAuthentication() } }
        }
    }
}
