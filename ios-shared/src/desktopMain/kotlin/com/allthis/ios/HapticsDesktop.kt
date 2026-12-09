package com.allthis.ios.data

/** En el ordenador no vibra nada: se apunta lo que vibraría en el iPhone. */
actual object Haptics {
    val played = mutableListOf<HapticKind>()
    actual fun play(kind: HapticKind) { played += kind }
}
