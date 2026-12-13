package com.ejemplo.traductorpantalla

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LetteringTest {
    private val white = 0xFFFFFFFF.toInt()
    private val black = 0xFF000000.toInt()

    @Test
    fun borraTextoNegroSobreGloboBlanco() {
        val w = 20; val h = 10
        val px = IntArray(w * h) { white }
        for (y in 3..6) for (x in 5..14) px[y * w + x] = black
        assertEquals(black, eraseText(px, w, h))
        assertTrue(px.all { it == white })
    }

    @Test
    fun rellenaConDegradeSobreFondoDeColor() {
        val w = 3; val h = 3
        val red = 0xFFC80000.toInt()
        val px = IntArray(w * h) { red }
        px[4] = black // letra en el centro
        eraseText(px, w, h)
        assertTrue(px.all { it == red })
    }
}

class TextPrepTest {
    @Test
    fun juntaPiezasDelMismoGloboYSeparaGlobosVecinos() {
        val boxes = listOf(
            intArrayOf(760, 790, 830, 810), // "AH, OF"
            intArrayOf(770, 815, 820, 835), // "COURSE."
            intArrayOf(860, 610, 1000, 760), // otro globo al lado
        )
        assertEquals(setOf(listOf(0, 1), listOf(2)), groupBubbles(boxes, intArrayOf(20, 20, 25)).toSet())
    }

    @Test
    fun pasaMayusculasDeComicATextoNormal() {
        assertEquals("Lady ganyu, could you please look over these documents?",
            prepareForTranslation("LADY GANYU,\nCOULD YOU\nPLEASE LOOOK\nOVER THESE\nDOCUMENTS?"))
        assertEquals("Umm... Since everyone is gone. I think", prepareForTranslation("UMM... SINCE\nEVERYONE IS\nGONE. I THINK"))
        assertEquals("Ganyu-sama", prepareForTranslation("GANYU-\nSAMA"))
    }
}
