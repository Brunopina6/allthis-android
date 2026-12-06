package com.allthis.feature.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class VoiceTranscriberTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun stereoIsMixedToMono() {
        val out = VoiceTranscriber.toMono16k(shortArrayOf(100, 300, -200, 0), 16_000, 2)
        assertEquals(listOf<Short>(200, -100), out.toList())
    }

    @Test fun resamplesTo16k() {
        val out = VoiceTranscriber.toMono16k(ShortArray(44_100) { 1000 }, 44_100, 1)
        assertEquals(16_000, out.size)
        assertEquals(1000.toShort(), out[8_000])
    }

    @Test fun transcriptTravelsWithTheNote() {
        val audio = tmp.newFile("Nota.m4a").apply { writeBytes(byteArrayOf(1)) }
        assertNull(VoiceTranscriber.read(audio))
        VoiceTranscriber.transcriptFile(audio).writeText("hola mundo")
        assertEquals("hola mundo", VoiceTranscriber.read(audio))
        assertEquals("Nota.txt", VoiceTranscriber.transcriptFile(audio).name)
    }
}
