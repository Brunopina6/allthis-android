package com.allthis.ios.data

/** Doble determinista: las pruebas eligen la conexión. */
actual object NetPath {
    var link: NetLink = NetLink.UNKNOWN
    actual fun current(): NetLink = link
}
