package com.allthis.ios.data

import java.security.SecureRandom

/** En el ordenador (pruebas): SecureRandom de Java. */
actual object SecureBytes {
    private val random = SecureRandom()
    actual fun next(n: Int): ByteArray = ByteArray(n).also(random::nextBytes)
}
