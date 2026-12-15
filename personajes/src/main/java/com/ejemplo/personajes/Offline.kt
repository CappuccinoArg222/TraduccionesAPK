package com.ejemplo.personajes

import java.text.Normalizer
import kotlin.random.Random

/**
 * Cerebro sin conexión (sin Gemini): arma fichas, responde en el chat y dirige la isla con reglas
 * y frases según la forma de ser de cada personaje. Más simple que Gemini, pero funciona siempre.
 */
object Offline {
    private fun plain(s: String) = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}"), "")
    private fun <T> List<T>.pick(r: Random) = this[r.nextInt(size)]

    // ---------- Forma de ser ----------

    /** Tipo de personaje según su ficha: cambia cómo habla y reacciona. */
    fun archetype(c: Character): String {
        val t = plain("${c.tagline} ${c.personality} ${c.speech}")
        val score = mapOf(
            "tsundere" to listOf("tsundere", "orgullos", "terca", "terco", "no lo admite", "finge", "brusca"),
            "timida" to listOf("timid", "vergonz", "callad", "introvert", "nervios", "shy"),
            "arrogante" to listOf("arrogan", "soberbi", "presumid", "engreid", "superior", "egocentr", "vanidos"),
            "seria" to listOf("seri", "fria", "frio", "calmad", "estoic", "reservad", "distante", "tranquil"),
            "alegre" to listOf("alegre", "energ", "extrovert", "entusias", "divertid", "optimis", "hiperactiv", "cheerful"),
            "dulce" to listOf("dulce", "amable", "carinos", "tiern", "bondados", "gentil", "cariñ", "kind"),
        ).mapValues { (_, words) -> words.count { it in t } }
        return score.maxByOrNull { it.value }?.takeIf { it.value > 0 }?.key ?: "neutral"
    }

    /** Frases típicas que el usuario escribió entre comillas en "cómo habla". */
    private fun catchphrases(c: Character) = Regex("[\"“«]([^\"”»]{3,60})[\"”»]").findAll(c.speech).map { it.groupValues[1] }.toList()

    /** Le da el estilo del personaje a una frase. */
    private fun flavor(arch: String, line: String, r: Random): String = when (arch) {
        "timida" -> listOf("E-eh… ", "U-um… ", "").pick(r) + line + listOf(" *mira al piso*", " *juega con sus dedos*", "").pick(r)
        "tsundere" -> listOf("¡Hmph! ", "N-no es que me importe, pero… ", "").pick(r) + line + listOf(" *se cruza de brazos*", " ¡B-baka!", "").pick(r)
        "arrogante" -> listOf("Hmph. ", "Naturalmente, ", "").pick(r) + line + listOf(" Como era de esperarse de alguien como yo.", " *sonríe con superioridad*", "").pick(r)
        "seria" -> listOf("…", "", "").pick(r) + line + listOf(" *asiente*", "", "").pick(r)
        "alegre" -> listOf("¡Jeje! ", "¡Ey! ", "").pick(r) + line + listOf(" ✨", " *salta de emoción*", "!").pick(r)
        "dulce" -> listOf("Ay, ", "Mmm, ", "").pick(r) + line + listOf(" *sonríe con ternura*", " 💕", "").pick(r)
        else -> line
    }

    // ---------- Ficha ----------

    /** Ficha básica con lo que escribió el usuario y lo que se pueda sacar de la wiki. */
    fun sheet(name: String, wiki: String, notes: String, userName: String): Map<String, String> {
        val user = userName.ifBlank { "viajero" }
        fun section(vararg keys: String): String {
            val low = wiki.lowercase()
            val i = keys.map { low.indexOf(it) }.filter { it >= 0 }.minOrNull() ?: return ""
            return wiki.substring(i).drop(keys.first().length).take(700).trim()
        }
        val intro = wiki.indexOf(name).takeIf { it >= 0 }?.let { wiki.substring(it).take(500) }.orEmpty()
        val personality = notes.ifBlank { section("personalidad", "personality").ifBlank { intro } }
        val tagline = (notes.ifBlank { intro }).split('.', '\n').firstOrNull { it.isNotBlank() }?.trim()?.take(120).orEmpty().ifBlank { "Un personaje con mucha historia" }
        val tmp = Character(java.io.File("tmp")).apply { this.personality = personality; this.tagline = tagline }
        val greeting = when (archetype(tmp)) {
            "timida" -> "*se asoma con timidez* H-hola, $user… ¿quieres hablar conmigo?"
            "tsundere" -> "*te mira de reojo* ¿Qué haces aquí, $user? N-no es que te estuviera esperando…"
            "arrogante" -> "*levanta la barbilla* Así que viniste a verme, $user. Tienes buen gusto."
            "seria" -> "*te observa en silencio* …$user. ¿Necesitas algo?"
            "alegre" -> "*te saluda con las dos manos* ¡$user! ¡Qué bueno verte! ✨"
            "dulce" -> "*sonríe con calidez* Hola, $user. Me alegra mucho que estés aquí."
            else -> "*te saluda* Hola, $user. Soy $name."
        }
        return mapOf(
            "tagline" to tagline,
            "personality" to personality,
            "speech" to "",
            "background" to section("historia", "history", "background", "biografia").ifBlank { intro },
            "relationship" to "Conoce a $user y le cae bien.",
            "likes" to section("gustos", "likes").take(300),
            "greeting" to greeting,
        )
    }

    // ---------- Chat ----------

    private val intents = linkedMapOf(
        "unwanted" to Regex("nalgad|golpe|empuj|pellizc|pega |patea|toca el culo|manose"),
        "affection" to Regex("abraz|acaricia|beso|toma de la mano|mano|palmadit|cabeza"),
        "love" to Regex("te quiero|te amo|me gustas|estoy enamorad"),
        "insult" to Regex("tont|idiota|estupid|fea|feo|callate|te odio|boba|bobo|inutil|basura"),
        "compliment" to Regex("linda|lindo|hermos|bonit|precios|te ves bien|guap|genial|increible|adorable"),
        "bye" to Regex("chau|adios|nos vemos|me voy|hasta luego|hasta manana"),
        "greet" to Regex("^(hola|holi|buenas|hey|buen dia|que onda)|\\bhola\\b"),
        "howareyou" to Regex("como estas|que tal|como andas|como te va|como te sentis|como te sientes"),
        "whatdoing" to Regex("que haces|que estas haciendo|en que andas"),
        "thanks" to Regex("gracias|te lo agradezco"),
        "sad" to Regex("triste|me siento mal|llor|deprim|estoy sol|nadie me"),
        "laugh" to Regex("jaja|jeje|xd|lol|jsjs"),
        "food" to Regex("hambre|comer|comida|cocin|almorz|cenar|postre"),
        "about" to Regex("quien sos|quien eres|contame de vos|cuentame de ti|de donde sos|que te gusta|tu favorit"),
    )

    fun intent(text: String): String {
        val t = plain(text)
        return intents.entries.firstOrNull { it.value.containsMatchIn(t) }?.key ?: if (t.trim().endsWith("?")) "question" else "chat"
    }

    /** Respuesta del personaje sin Gemini. */
    fun reply(c: Character, history: List<Message>, r: Random = Random): Message {
        val last = history.lastOrNull { it.fromUser }?.text.orEmpty()
        val user = c.userName.ifBlank { "tú" }
        val arch = archetype(c)
        val close = c.relationship.contains("pareja", true)
        val (lines, emotion) = when (intent(last)) {
            "unwanted" -> listOf("¡¿Qué crees que estás haciendo, $user?! ¡Quieto!", "¡Oye! ¡No me toques así!", "¡Eso fue completamente inapropiado!") to "enojado"
            "affection" -> (if (arch in listOf("tsundere", "timida")) listOf("¡¿Q-qué haces?! …No te detengas, digo… ¡nada!", "E-esto es muy repentino…")
                else listOf("*se acurruca un poquito* Esto se siente bien…", "Jeje, qué cariñoso estás hoy, $user.")) to "sonrojado"
            "love" -> (if (close) listOf("Yo también te quiero, $user. Mucho.", "*te toma de la mano* Lo sé… y yo también.")
                else listOf("¡¿E-eh?! ¿L-lo dices en serio?", "*se pone colorado* No sé qué responder a eso…")) to "sonrojado"
            "insult" -> listOf("¿Disculpa? Retira eso ahora mismo.", "Qué grosero eres, $user.", "Hmph. No te voy a hablar por un rato.") to if (arch == "timida") "triste" else "enojado"
            "compliment" -> listOf("¿D-de verdad lo piensas?", "Gracias, $user… eso me alegra el día.", "Lo sé, lo sé. Pero gracias.") to if (arch == "arrogante") "feliz" else "sonrojado"
            "bye" -> listOf("¿Ya te vas? Bueno… vuelve pronto, ¿sí?", "Nos vemos, $user. Cuídate.", "Hasta luego. Te estaré esperando.") to "saluda"
            "greet" -> listOf("¡Hola, $user! ¿Cómo estás hoy?", "Ah, $user, llegaste. Te estaba esperando.", "Hola. ¿Qué te trae por aquí?") to "saluda"
            "howareyou" -> listOf("Bien, ahora que estás aquí. ¿Y tú?", "Un poco cansada, pero contenta. ¿Tú qué tal?", "Mejor que ayer. Gracias por preguntar.") to "feliz"
            "whatdoing" -> listOf("Nada especial… pensando en cosas.", "Estaba por salir a pasear por la isla. ¿Vienes?", "Esperándote, obviamente.") to "pensativo"
            "thanks" -> listOf("No hay de qué, $user.", "Para eso estoy.", "Me alegra poder ayudarte.") to "feliz"
            "sad" -> listOf("Oye… ven aquí. No estás solo, ¿sí?", "*se sienta a tu lado* Cuéntame qué pasó. Te escucho.", "Lo siento mucho, $user… me quedo contigo.") to "triste"
            "laugh" -> listOf("¡Jajaja! ¡Basta, me haces reír!", "Jeje, qué gracioso eres.", "¿De qué te ríes? …Bueno, yo también.") to "riendo"
            "food" -> listOf("¿Comida? ¡Me encanta la idea! ¿Cocinamos algo juntos?", "Tengo un poco de hambre también…", "Si invitas tú, voy.") to "feliz"
            "about" -> listOf(c.tagline.ifBlank { "Soy ${c.name}." } + " ¿Qué más quieres saber?", "Me gusta… ${c.likes.take(80).ifBlank { "pasar tiempo tranquila" }}.", "¿Sobre mí? Bueno… ${c.personality.take(90)}") to "pensativo"
            "question" -> listOf("Mmm… buena pregunta. Déjame pensarlo.", "No estoy segura… ¿tú qué opinas?", "¿Por qué lo preguntas, $user?") to "pensativo"
            else -> listOf("Ya veo… cuéntame más.", "Interesante. ¿Y entonces qué pasó?", "Mmm, entiendo, $user.", "¿En serio? No me lo esperaba.") to "neutral"
        }
        var text = flavor(arch, lines.pick(r), r)
        catchphrases(c).takeIf { it.isNotEmpty() && r.nextInt(4) == 0 }?.let { text += " ${it.pick(r)}" }
        if (c.memories.isNotEmpty() && r.nextInt(6) == 0) text += " Por cierto… me acuerdo de que ${c.memories.pick(r).replaceFirstChar { it.lowercase() }}"
        return Message(false, text, emotion)
    }

    private val likeRe = Regex("me gusta(?:n)? (?:mucho )?([^.!?,\\n]{2,40})", RegexOption.IGNORE_CASE)
    private val ageRe = Regex("tengo (\\d{1,3}) años", RegexOption.IGNORE_CASE)
    private val nameRe = Regex("me llamo ([\\p{L}]{2,20})", RegexOption.IGNORE_CASE)

    /** Recuerdos simples que se pueden sacar de lo que escribió el usuario (gustos, edad, nombre). */
    fun learn(c: Character, userText: String): List<String> {
        val user = c.userName.ifBlank { "Mi amigo" }
        val out = mutableListOf<String>()
        likeRe.find(userText)?.let { out += "A $user le gusta ${it.groupValues[1].trim()}." }
        ageRe.find(userText)?.let { out += "$user tiene ${it.groupValues[1]} años." }
        nameRe.find(userText)?.let { out += "Su nombre es ${it.groupValues[1]}." }
        return out.filter { it !in c.memories }
    }

    // ---------- Isla ----------

    private fun line(c: Character, text: String, emotion: String, r: Random) = Line(c.name, flavor(archetype(c), text, r).take(110), emotion)

    /** Escenas de la isla sin Gemini, según relaciones, hora y órdenes del jugador. */
    fun scenes(residents: List<Character>, night: Boolean, orders: List<String>, r: Random = Random): List<Scene> {
        if (residents.isEmpty()) return emptyList()
        val out = mutableListOf<Scene>()
        orders.forEach { out += orderScene(it, residents, r) }
        repeat(3 - out.size.coerceAtMost(3)) { out += randomScene(residents, night, r) }
        return out
    }

    private fun pair(residents: List<Character>, r: Random): Pair<Character, Character?> {
        val a = residents.pick(r)
        return a to residents.filter { it.id != a.id }.takeIf { it.isNotEmpty() }?.pick(r)
    }

    private fun randomScene(residents: List<Character>, night: Boolean, r: Random): Scene {
        val (a, b) = pair(residents, r)
        if (b == null || (night && r.nextInt(3) != 0)) {
            return Scene("casa:${a.name}", listOf(a.name), "💤 a dormir", listOf(line(a, "Qué día… a descansar. Zzz…", "neutral", r)), emptyList(), "🌙 ${a.name} se fue a dormir temprano")
        }
        val rel = Island.rel(a.id, b.id)
        val type = when {
            rel.label == "pareja" && rel.score < 15 -> "ruptura"
            rel.label in listOf("rivales", "enemigos") || rel.score < -25 -> listOf("pelea", "carrera").pick(r)
            rel.score >= 55 && rel.label !in listOf("pareja", "ex") && r.nextInt(3) == 0 -> "confesion"
            rel.label == "pareja" -> listOf("cita", "cocina", "bar").pick(r)
            residents.size >= 3 && r.nextInt(6) == 0 -> "fiesta"
            else -> listOf("charla", "pesca", "cocina", "carrera", "bar").pick(r)
        }
        return build(type, a, b, residents, r)
    }

    private fun build(type: String, a: Character, b: Character, residents: List<Character>, r: Random): Scene = when (type) {
        "pelea" -> Scene("plaza", listOf(a.name, b.name), "💢 discusión", listOf(
            line(a, "¡Tú otra vez, ${b.name}! ¡Siempre arruinas todo!", "enojado", r),
            line(b, "¿Yo? ¡Mírate al espejo, ${a.name}!", "enojado", r),
            line(a, "¡Hmph! ¡No quiero verte!", "enojado", r),
        ), listOf(Change(a.name, b.name, -12, if (r.nextInt(3) == 0) "rivales" else "")), "💢 ${a.name} y ${b.name} discutieron en la plaza")
        "carrera" -> { val win = listOf(a, b).pick(r); val lose = if (win == a) b else a
            Scene("pista", listOf(a.name, b.name), "🏁 carrera", listOf(
                line(a, "¡Te reto a una carrera, ${b.name}!", "feliz", r),
                line(b, "¡Prepárate para perder!", "feliz", r),
                line(win, "¡Gané! ¡Soy la más rápida de la isla!", "riendo", r),
                line(lose, "¡Exijo la revancha!", "enojado", r),
            ), listOf(Change(a.name, b.name, r.nextInt(-4, 7), "")), "🏁 ${win.name} le ganó una carrera a ${lose.name}") }
        "pesca" -> { val fish = rollFish(r.nextInt(100))
            Scene("muelle", listOf(a.name, b.name), "🎣 pescando", listOf(
                line(a, "Shh… creo que algo está picando…", "pensativo", r),
                line(b, "¡Tira, tira!", "sorprendido", r),
                line(a, "¡Saqué ${fish.first} ${fish.second}!", "feliz", r),
            ), listOf(Change(a.name, b.name, 5, "")), "🎣 ${a.name} pescó ${fish.first} ${fish.second} junto a ${b.name}") }
        "cocina" -> { val good = r.nextInt(4) != 0; val dish = listOf("ramen", "pastel de fresa", "curry", "panqueques", "sopa de hongos").pick(r)
            Scene("cafe", listOf(a.name, b.name), "🍳 cocinando", listOf(
                line(a, "¡Te preparé $dish, ${b.name}!", "feliz", r),
                if (good) line(b, "¡Mmm! ¡Está delicioso!", "feliz", r) else line(b, "…¿Esto es comestible?", "asustado", r),
                if (good) line(a, "¡Sabía que te iba a gustar!", "sonrojado", r) else line(a, "¡Oye! ¡Me esforcé mucho!", "triste", r),
            ), listOf(Change(a.name, b.name, if (good) 8 else -4, "")), if (good) "🍳 El $dish de ${a.name} fue un éxito" else "🍳 El $dish de ${a.name} fue un desastre") }
        "bar" -> Scene("bar", listOf(a.name, b.name), "🍹 en el bar", listOf(
            line(a, "Salud, ${b.name}. Por otro día en la isla.", "feliz", r),
            line(b, "¡Salud! ¿Sabes qué? Me caes bien.", "riendo", r),
            line(a, "Jeje… tú también.", "sonrojado", r),
        ), listOf(Change(a.name, b.name, 6, "")), "🍹 ${a.name} y ${b.name} charlaron hasta tarde en el bar")
        "confesion" -> { val yes = Island.rel(a.id, b.id).score >= 70 || r.nextBoolean()
            Scene("plaza", listOf(a.name, b.name), "💌 confesión", listOf(
                line(a, "${b.name}… hay algo que quiero decirte desde hace tiempo.", "sonrojado", r),
                line(a, "Me gustas. Mucho.", "sonrojado", r),
                if (yes) line(b, "…Yo también. ¿Salimos juntos?", "sonrojado", r) else line(b, "Lo siento… te veo solo como amigo.", "triste", r),
            ), listOf(Change(a.name, b.name, if (yes) 15 else -5, if (yes) "pareja" else "")),
                if (yes) "💞 ¡${a.name} y ${b.name} ahora son pareja!" else "💔 ${b.name} rechazó la confesión de ${a.name}") }
        "cita" -> Scene("muelle", listOf(a.name, b.name), "💞 cita", listOf(
            line(a, "Qué lindo atardecer, ¿no?", "feliz", r),
            line(b, "Es más lindo porque estás tú.", "sonrojado", r),
            line(a, "¡T-tonto! …Gracias.", "sonrojado", r),
        ), listOf(Change(a.name, b.name, 6, "")), "💞 ${a.name} y ${b.name} tuvieron una cita en el muelle")
        "ruptura" -> Scene("plaza", listOf(a.name, b.name), "💔 ruptura", listOf(
            line(a, "${b.name}, tenemos que hablar…", "triste", r),
            line(a, "Creo que lo nuestro no funciona.", "triste", r),
            line(b, "…Entiendo. Igual… gracias por todo.", "triste", r),
        ), listOf(Change(a.name, b.name, -10, "ex")), "💔 ${a.name} y ${b.name} terminaron")
        "fiesta" -> { val guests = residents.shuffled(r).take(4)
            Scene("plaza", guests.map { it.name }, "🎉 fiesta", guests.mapIndexed { i, g ->
                line(g, listOf("¡Que empiece la fiesta! 🎉", "¡Esta canción me encanta!", "¡Brindemos por la isla!", "¡Nadie se va hasta el amanecer!")[i % 4], if (i % 2 == 0) "feliz" else "riendo", r)
            }, guests.zipWithNext { x, y -> Change(x.name, y.name, 5, "") }, "🎉 Hubo una fiesta en la plaza con ${guests.joinToString { it.name }}") }
        else -> Scene("plaza", listOf(a.name, b.name), "💬 charlando", listOf(
            line(a, "¡Hola, ${b.name}! ¿Qué tal tu día?", "saluda", r),
            line(b, listOf("Bastante bien, ¿y el tuyo?", "Algo aburrido… ¿hacemos algo?", "¡Genial! Hoy vi un pez enorme.").pick(r), "feliz", r),
        ), listOf(Change(a.name, b.name, 3, "")), "💬 ${a.name} y ${b.name} charlaron en la plaza")
    }

    /** Convierte una orden del jugador en una escena (detecta qué tipo de evento y a quiénes nombra). */
    private fun orderScene(order: String, residents: List<Character>, r: Random): Scene {
        val o = plain(order)
        val named = residents.filter { plain(it.name) in o }
        val cast = (named + residents.filter { it !in named }.shuffled(r)).distinct()
        val a = cast.first()
        val b = cast.getOrNull(1) ?: a
        val type = when {
            Regex("fiesta|celebr|cumplean").containsMatchIn(o) -> "fiesta"
            Regex("pele|discut|odi|enoj").containsMatchIn(o) -> "pelea"
            Regex("termin|separ|rompe|cortan").containsMatchIn(o) -> "ruptura"
            Regex("confies|enamor|novi|pareja|declar|beso").containsMatchIn(o) -> "confesion"
            Regex("cita").containsMatchIn(o) -> "cita"
            Regex("pesc").containsMatchIn(o) -> "pesca"
            Regex("carrera|corr").containsMatchIn(o) -> "carrera"
            Regex("cocin|comida|cena|almuerzo").containsMatchIn(o) -> "cocina"
            Regex("bar|tomar|trago|beber").containsMatchIn(o) -> "bar"
            else -> null
        }
        if (type != null && b != a) return build(type, a, b, cast, r).let {
            // Una confesión ordenada siempre sale bien.
            if (type == "confesion") Scene(it.place, it.who, it.activity, it.lines.dropLast(1) + line(b, "…Yo también siento lo mismo.", "sonrojado", r),
                listOf(Change(a.name, b.name, 15, "pareja")), "💞 ¡${a.name} y ${b.name} ahora son pareja!") else it
        }
        return Scene("plaza", cast.take(3).map { it.name }, "📣 ¡noticia!", cast.take(3).mapIndexed { i, c ->
            line(c, listOf("¿Escucharon? ¡$order!", "¡No lo puedo creer!", "Esto va a dar que hablar…")[i], listOf("sorprendido", "riendo", "pensativo")[i], r)
        }, emptyList(), "📣 $order")
    }
}
