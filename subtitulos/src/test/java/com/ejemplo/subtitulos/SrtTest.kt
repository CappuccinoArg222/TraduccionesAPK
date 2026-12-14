package com.ejemplo.subtitulos

import org.junit.Assert.assertEquals
import org.junit.Test

class SrtTest {
    @Test
    fun armaSrtOrdenadoYCorrigeFinales() {
        val srt = toSrt(listOf(
            Cue(3725.5, 3727.25, "¿Dónde estoy?"),
            Cue(1.0, 0.5, "Hola"), // final antes del inicio: se corrige a +2 s
            Cue(2.0, 3.0, "  "),   // vacía: se descarta
        ))
        assertEquals(
            "1\n00:00:01,000 --> 00:00:03,000\nHola\n\n" +
                "2\n01:02:05,500 --> 01:02:07,250\n¿Dónde estoy?\n",
            srt,
        )
    }
}
