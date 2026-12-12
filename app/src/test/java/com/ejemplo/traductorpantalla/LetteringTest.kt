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
