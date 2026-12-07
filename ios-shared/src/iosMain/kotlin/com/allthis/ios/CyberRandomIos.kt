package com.allthis.ios.data

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.Security.SecRandomCopyBytes
import platform.Security.errSecSuccess
import platform.Security.kSecRandomDefault

/** Azar del sistema de iOS (SecRandomCopyBytes). */
actual object SecureBytes {
    @OptIn(ExperimentalForeignApi::class)
    actual fun next(n: Int): ByteArray {
        val out = ByteArray(n)
        if (n == 0) return out
        val status = out.usePinned { SecRandomCopyBytes(kSecRandomDefault, n.toULong(), it.addressOf(0)) }
        check(status == errSecSuccess) { "No se pudo obtener azar seguro del sistema" }
        return out
    }
}
