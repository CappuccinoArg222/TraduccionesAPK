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

class CutoutTest {
    @Test
    fun encuentraLosBordesVisibles() {
        val w = 6; val h = 5
        val px = IntArray(w * h) // todo transparente
        px[1 * w + 2] = 0xFF000000.toInt()
        px[3 * w + 4] = 0x80FFFFFF.toInt()
        assertEquals(listOf(2, 1, 4, 3), alphaBounds(px, w, h)!!.toList())
        assertEquals(null, alphaBounds(IntArray(4), 2, 2))
    }
}

class RelTest {
    @Test
    fun puntajeTopeYCambioDeEtiqueta() {
        val r = Rel(90, "amigos")
        assertEquals(false, r.change(30, null))
        assertEquals(100, r.score)
        assertEquals(true, r.change(-5, "Pareja"))
        assertEquals("pareja", r.label)
        assertEquals(false, r.change(0, "inventada"))
        assertEquals("pareja", r.label)
    }
}

class FishTest {
    @Test
    fun probabilidadesSuman100YCubrenTodo() {
        assertEquals(100, FISH.sumOf { it.third })
        assertEquals("🐟", rollFish(0).first)
        assertEquals("👢", rollFish(99).first)
    }
}

class OfflineTest {
    private fun char(name: String, personality: String) = Character(Files.createTempDirectory("pj").toFile()).apply {
        this.name = name; this.personality = personality; userName = "Liam"
    }

    @Test
    fun reconoceLaFormaDeSer() {
        assertEquals("tsundere", Offline.archetype(char("Mona", "Orgullosa y terca, nunca lo admite")))
        assertEquals("timida", Offline.archetype(char("Ganyu", "Tímida y nerviosa")))
        assertEquals("neutral", Offline.archetype(char("X", "")))
    }

    @Test
    fun entiendeLoQueEscribis() {
        assertEquals("greet", Offline.intent("Holaaa"))
        assertEquals("unwanted", Offline.intent("*le daba una nalgada*"))
        assertEquals("howareyou", Offline.intent("¿Cómo estás?"))
        assertEquals("question", Offline.intent("¿viste el mar?"))
    }

    @Test
    fun respondeYRecuerda() {
        val c = char("Mona", "Orgullosa")
        val m = Offline.reply(c, listOf(Message(true, "*le daba una nalgada*")), kotlin.random.Random(1))
        assertEquals("enojado", m.emotion)
        assertTrue(m.text.isNotBlank())
        assertEquals(listOf("A Liam le gusta el helado de fresa."), Offline.learn(c, "Me gusta el helado de fresa!"))
    }

    @Test
    fun laIslaArmaEscenasConLosHabitantes() {
        val a = char("Mona", "alegre"); val b = char("Ganyu", "tímida")
        val scenes = Offline.scenes(listOf(a, b), night = false, orders = listOf("Mona y Ganyu se enamoran"), r = kotlin.random.Random(2))
        assertEquals(3, scenes.size)
        assertEquals("pareja", scenes[0].changes.single().label)
        scenes.forEach { s -> assertTrue(s.who.all { it in listOf("Mona", "Ganyu") }); assertTrue(s.lines.isNotEmpty()) }
    }
}
