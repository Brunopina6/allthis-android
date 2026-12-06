package com.allthis.feature.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VoiceNotesTest {
    @Test fun safeNames() {
        assertEquals("Idea para el viaje", VoiceNotes.safeName("  Idea para el viaje "))
        assertEquals("ab", VoiceNotes.safeName("a/b"))
        assertEquals("nota 1", VoiceNotes.safeName("nota: 1?"))
        assertNull(VoiceNotes.safeName("  /:*  "))
        assertEquals(80, VoiceNotes.safeName("x".repeat(200))!!.length)
    }

    @Test fun timeFormat() {
        assertEquals("0:05", VoiceNotes.time(5_400))
        assertEquals("12:03", VoiceNotes.time(723_000))
    }
}
