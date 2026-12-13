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

class JapaneseTest {
    @Test
    fun juntaColumnasVerticalesDelMismoGlobo() {
        val boxes = listOf(
            intArrayOf(100, 100, 120, 300), // columna derecha
            intArrayOf(75, 100, 95, 260),   // columna izquierda, pegada
            intArrayOf(300, 100, 320, 300), // otro globo lejos
        )
        assertEquals(setOf(setOf(0, 1), setOf(2)), groupBubbles(boxes, intArrayOf(20, 20, 20)).map { it.toSet() }.toSet())
    }

    @Test
    fun uneLineasJaponesasSinEspacios() {
        assertEquals("怪我をして倒れていたので運んだ", prepareForTranslation("怪我をして\n倒れていたので\n運んだ"))
    }

    @Test
    fun agrandaLaZonaHastaElBordeDelGlobo() {
        val w = 100; val h = 100
        val white = 0xFFFFFFFF.toInt(); val black = 0xFF000000.toInt()
        val px = IntArray(w * h) { white }
        for (y in 0 until h) { px[y * w + 10] = black; px[y * w + 90] = black } // bordes del globo
        val area = bubbleArea(px, w, h, intArrayOf(45, 20, 55, 80), white)
        assertEquals(listOf(15, 9, 85, 91), area.toList()) // arriba y abajo crece como mucho 1/4 del alto
    }
}

class LiveTest {
    @Test
    fun ignoraRuidoChicoPeroNotaUnScroll() {
        val a = IntArray(36 * 64) { (it * 7) % 256 }
        val ruido = a.copyOf().also { for (i in 0 until 20) it[i] = 255 - it[i] } // ~1 %: un reloj, un cursor
        val scroll = IntArray(a.size) { a[(it + 36 * 5) % a.size] }
        assertTrue(!screenChanged(a, ruido))
        assertTrue(screenChanged(a, scroll))
    }
}
