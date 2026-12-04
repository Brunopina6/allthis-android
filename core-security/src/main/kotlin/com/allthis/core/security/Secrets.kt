package com.allthis.core.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.io.File
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Protege secretos pequeños con una clave ligada al dispositivo. */
interface KeyWrapper {
    fun wrap(plain: ByteArray): ByteArray
    fun unwrap(wrapped: ByteArray): ByteArray
}

/**
 * Clave AES-256 no exportable en Android Keystore. No exige autenticación por uso para que las copias
 * automáticas funcionen en segundo plano; la protección de acceso la da el bloqueo de la app.
 * Al ser no exportable, lo que protege NO sirve en otro teléfono: por eso las copias usan la contraseña de recuperación.
 */
class AndroidKeystoreWrapper(private val alias: String = "allthis-master-v1") : KeyWrapper {
    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(alias, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return gen.generateKey()
    }

    override fun wrap(plain: ByteArray): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key())
        return c.iv + c.doFinal(plain)
    }

    override fun unwrap(wrapped: ByteArray): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, wrapped, 0, 12))
        return c.doFinal(wrapped, 12, wrapped.size - 12)
    }
}

/** Sólo pruebas / entornos sin Keystore (Robolectric). Nunca se usa en la app. */
class InsecureTestWrapper(seed: Byte = 7) : KeyWrapper {
    private val key = SecretKeySpec(ByteArray(32) { (it + seed).toByte() }, "AES")
    override fun wrap(plain: ByteArray): ByteArray {
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
        return iv + c.doFinal(plain)
    }
    override fun unwrap(wrapped: ByteArray): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, wrapped, 0, 12))
        return c.doFinal(wrapped, 12, wrapped.size - 12)
    }
}

/**
 * Secretos envueltos guardados en `noBackupFilesDir/secrets` (excluido de cualquier copia del sistema:
 * no tendría sentido fuera de este dispositivo).
 */
class SecretStore(context: Context, private val wrapper: KeyWrapper) {
    private val dir = File(context.applicationContext.noBackupFilesDir, "secrets").apply { mkdirs() }
    private fun file(name: String) = File(dir, name.filter { it.isLetterOrDigit() || it == '-' } + ".bin")

    @Synchronized fun get(name: String): ByteArray? = file(name).takeIf { it.exists() }?.let { runCatching { wrapper.unwrap(it.readBytes()) }.getOrNull() }

    @Synchronized fun put(name: String, value: ByteArray) {
        val f = file(name)
        val tmp = File(dir, f.name + ".tmp")
        tmp.writeBytes(wrapper.wrap(value))
        if (!tmp.renameTo(f)) { tmp.copyTo(f, overwrite = true); tmp.delete() }
    }

    @Synchronized fun remove(name: String) { file(name).delete() }

    fun has(name: String) = file(name).exists()

    @Synchronized fun getOrCreateKey(name: String): ByteArray = get(name) ?: SecureStream.newRawKey().also { put(name, it) }

    fun putString(name: String, value: String) = put(name, value.toByteArray(Charsets.UTF_8))
    fun getString(name: String): String? = get(name)?.toString(Charsets.UTF_8)
}

/** Cifrado de la bóveda: una clave de datos aleatoria, protegida por Keystore. */
class VaultCipher(private val secrets: SecretStore) {
    private val key: ByteArray get() = secrets.getOrCreateKey("vault-dek")

    fun encryptingStream(out: java.io.OutputStream) = SecureStream.encrypt(out, key)
    fun decryptingStream(input: java.io.InputStream) = SecureStream.decrypt(input, key)

    fun encryptString(s: String): String {
        if (s.isEmpty() || s.startsWith(PREFIX)) return s
        val bo = java.io.ByteArrayOutputStream()
        encryptingStream(bo).use { it.write(s.toByteArray(Charsets.UTF_8)) }
        return PREFIX + Base64.encodeToString(bo.toByteArray(), Base64.NO_WRAP)
    }

    fun decryptString(s: String): String {
        if (!s.startsWith(PREFIX)) return s
        val bytes = Base64.decode(s.removePrefix(PREFIX), Base64.NO_WRAP)
        return decryptingStream(bytes.inputStream()).use { it.readBytes() }.toString(Charsets.UTF_8)
    }

    companion object {
        const val PREFIX = "enc1:"
        fun isEncrypted(s: String) = s.startsWith(PREFIX)
    }
}
