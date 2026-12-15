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
    init { Islands.use(IslandData(Files.createTempFile("isla", ".json").toFile().apply { delete() })) }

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
        assertTrue(m.text.startsWith("*")) // narra una acción, no solo habla
        assertTrue(splitActions(m.text).any { it.second } && splitActions(m.text).any { !it.second && it.first.isNotBlank() })
        assertEquals(listOf("A Liam le gusta el helado de fresa."), Offline.learn(c, "Me gusta el helado de fresa!"))
    }

    @Test
    fun laIslaArmaEscenasConLosHabitantes() {
        val a = char("Mona", "alegre"); val b = char("Ganyu", "tímida")
        val scenes = Offline.scenes(listOf(a, b), night = false, r = kotlin.random.Random(2))
        assertEquals(3, scenes.size)
        val order = Offline.orderScene("mona y ganyu se enamoran", emptyList(), listOf(a, b), kotlin.random.Random(2))
        assertEquals("pareja", order.changes.single().label)
        val arrival = Offline.arrival(char("Sacarosa", "tímida"), "llega en barco", listOf(a, b), kotlin.random.Random(3)).single()
        assertEquals("muelle", arrival.place)
        assertTrue(arrival.changes.all { it.label == "conocidos" }) // no se conocían: se presentan
        (scenes + order).forEach { s -> assertTrue(s.who.all { it in listOf("Mona", "Ganyu") }); assertTrue(s.lines.isNotEmpty()) }
    }
}

class PixelTest {
    @Test
    fun contornoYTransparencia() {
        // 1×1 rojo opaco → 3×3 con el rojo al centro y contorno alrededor (sin esquinas).
        val out = posterize(intArrayOf(0xFFFF0000.toInt()), 1, 1)
        val outline = 0xFF1A1426.toInt()
        assertEquals(9, out.size)
        assertEquals(0xFF, out[4] ushr 24)
        assertEquals(outline, out[1]); assertEquals(outline, out[3]); assertEquals(outline, out[5]); assertEquals(outline, out[7])
        assertEquals(0, out[0])
        // Semitransparente → no se dibuja.
        assertEquals(0, posterize(intArrayOf(0x40FFFFFF), 1, 1)[4])
    }
}

class EconomyTest {
    @Test
    fun dineroVentasYConstrucciones() {
        val isl = IslandData(Files.createTempFile("isla", ".json").toFile().apply { delete() })
        val ids = mapOf("Mona" to "m", "Ganyu" to "g")
        val s = Scene("plaza", listOf("Mona", "Ganyu"), "", emptyList(), emptyList(), "",
            money = listOf(Money("Mona", -20, "tragos")),
            trades = listOf(Trade("Mona", "Ganyu", "🐟", 30)),
            builds = listOf(Build("Ganyu", "Tienda", "🏪", 200)))
        isl.applyEconomy(s) { ids[it] }
        assertEquals(300 - 20 + 30, isl.coins("m"))
        assertEquals(300 - 30 - 200, isl.coins("g"))
        assertEquals(1000 + 20, isl.treasury)
        assertEquals(listOf("🐟"), isl.items["g"])
        assertTrue(isl.places.any { it.label == "Tienda" && it.emoji == "🏪" })
    }
}

class NamesTest {
    init { Islands.use(IslandData(Files.createTempFile("isla", ".json").toFile().apply { delete() })) }
    private fun c(n: String) = Character(Files.createTempDirectory("pj").toFile()).apply { name = n }

    @Test
    fun reconoceNombresAMediasYSinTildes() {
        val all = listOf(c("Mona"), c("Ganyu"), c("Sacarosa"), c("Constanza"))
        assertEquals(listOf("Ganyu", "Mona"), Offline.mentioned("que GANYU invite a mona al bar", all).map { it.name })
        assertEquals(listOf("Sacarosa"), Offline.mentioned("sacaro cocina algo", all).map { it.name })
        assertEquals(emptyList<String>(), Offline.mentioned("vamos con todos", all).map { it.name }) // "con" no es Constanza
    }

    @Test
    fun losElegidosHacenLaOrden() {
        val all = listOf(c("Mona"), c("Ganyu"), c("Sacarosa"))
        val s = Offline.orderScene("hagan una carrera", listOf("Sacarosa", "Mona"), all, kotlin.random.Random(1))
        assertEquals(setOf("Sacarosa", "Mona"), s.who.toSet())
    }
}

class KeysTest {
    private fun k(id: Long, adult: Boolean = false, on: Boolean = true, cd: Long = 0) = KeyEntry(id, "groq", "gsk_1234567890", "", "", on, adult, cd)

    @Test
    fun filaDeClavesConPausaYPlus18() {
        val all = listOf(k(1), k(2, adult = true), k(3, cd = 5_000), k(4, on = false), k(5))
        assertEquals(listOf(1L, 5L), Keys.candidates(all, adultScene = false, now = 1_000).map { it.id }) // la 3 está en pausa, la 4 apagada
        assertEquals(listOf(5L, 1L), Keys.candidates(all, adultScene = false, now = 1_000, start = 1).map { it.id }) // reparte el uso
        assertEquals(listOf(2L), Keys.candidates(all, adultScene = true, now = 1_000).map { it.id })
        assertEquals(listOf(1L, 5L), Keys.candidates(listOf(k(1), k(5)), adultScene = true, now = 0).map { it.id }) // sin claves +18 usa las otras
        assertEquals(listOf(1L, 3L, 5L), Keys.candidates(all, adultScene = false, now = 9_000).map { it.id }) // la pausa terminó
    }

    @Test
    fun pausaSegunElError() {
        assertEquals("sin tokens por ahora", Keys.cooldownFor(429, "You exceeded your current quota").second)
        assertEquals("límite por minuto", Keys.cooldownFor(429, "Too many requests").second)
        assertEquals("clave inválida", Keys.cooldownFor(401, "Invalid API key").second)
        assertEquals("error pasajero", Keys.cooldownFor(503, "overloaded").second)
    }

    @Test
    fun escenasCalientesYMascara() {
        assertTrue(Keys.isSpicy("*la besa despacio*"))
        assertTrue(!Keys.isSpicy("¿vamos a pescar al muelle?"))
        assertEquals("gsk_12…7890", Keys.mask("gsk_1234567890"))
    }
}

class GrokPromptTest {
    @Test
    fun mensajeParaGrokTieneLaCharla() {
        val c = Character(Files.createTempDirectory("pj").toFile()).apply { name = "Mona"; userName = "Liam"; adult = true }
        val p = grokPrompt(c, listOf(Message(false, "*sonríe* Hola, Liam."), Message(true, "*la abraza*")))
        assertTrue("Liam: *la abraza*" in p)
        assertTrue("Mona: *sonríe* Hola, Liam." in p)
        assertTrue(p.trimEnd().endsWith("sin explicaciones ni comentarios."))
    }
}
