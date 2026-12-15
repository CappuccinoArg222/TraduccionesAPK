package com.ejemplo.personajes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class PromptTest {
    @Test
    fun separaAccionesDelDialogo() {
        assertEquals(
            listOf("Hola " to false, "saluda con la mano" to true, " ¿cómo estás?" to false),
            splitActions("Hola *saluda con la mano* ¿cómo estás?"),
        )
    }

    @Test
    fun emocionDesconocidaEsNeutral() {
        assertEquals("feliz", normalizeEmotion(" Feliz "))
        assertEquals("neutral", normalizeEmotion("eufórico"))
        assertEquals("neutral", normalizeEmotion(null))
    }

    @Test
    fun fichaYMemoriaVanAlPrompt() {
        val c = Character(Files.createTempDirectory("pj").toFile()).apply {
            name = "Ganyu"; userName = "Cappu"; personality = "Tímida y trabajadora"
            memories += "Cappu le regaló una flor de cristal"
        }
        val p = systemPrompt(c)
        assertTrue(p.startsWith("You are Ganyu."))
        assertTrue("Tímida y trabajadora" in p)
        assertTrue("- Cappu le regaló una flor de cristal" in p)
        assertTrue("chat with Cappu" in p)
    }
}
