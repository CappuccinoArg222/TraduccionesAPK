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

    /** Acciones narradas (en tercera persona) según la emoción, para que el rol tenga gestos y no solo diálogo. */
    private val ACTIONS = mapOf(
        "saluda" to listOf("levanta la mano y saluda con una sonrisa", "se acerca con paso ligero y hace un gesto de saludo", "inclina un poco la cabeza a modo de saludo"),
        "feliz" to listOf("sonríe ampliamente y se le iluminan los ojos", "da un pequeño saltito de alegría", "se ríe bajito, con las mejillas un poco rosadas"),
        "riendo" to listOf("se tapa la boca para no estallar de risa", "se ríe tanto que tiene que apoyarse en algo", "suelta una carcajada y se seca una lagrimita"),
        "sonrojado" to listOf("se pone colorada y desvía la mirada", "juega nerviosa con un mechón de pelo, sin saber dónde mirar", "baja la vista, con el corazón latiéndole fuerte"),
        "sorprendido" to listOf("abre mucho los ojos y se queda inmóvil un segundo", "da un respingo y casi se le cae lo que tenía en la mano", "parpadea varias veces, sin poder creerlo"),
        "pensativo" to listOf("se lleva un dedo al mentón y mira al cielo", "frunce un poco el ceño, pensando", "se queda en silencio, ordenando sus pensamientos"),
        "triste" to listOf("baja la mirada y aprieta los labios", "suspira despacio, con los hombros caídos", "se le humedecen un poco los ojos, aunque intenta disimularlo"),
        "enojado" to listOf("se cruza de brazos y frunce el ceño", "golpea el suelo con el pie, molesta", "aprieta los puños y la mira fijo"),
        "asustado" to listOf("retrocede un paso, con la respiración agitada", "se encoge un poco y mira a su alrededor", "le tiembla la voz y se abraza a sí misma"),
        "neutral" to listOf("la observa con calma", "se acomoda y presta atención", "ladea la cabeza, escuchando"),
    )

    /** Una acción narrada para esa emoción, entre asteriscos. */
    fun action(emotion: String, r: Random = Random) = "*${(ACTIONS[emotion] ?: ACTIONS.getValue("neutral")).pick(r)}*"

    /** Segunda parte de la respuesta: el personaje sigue la charla en vez de cortarla. */
    private val FOLLOW = mapOf(
        "greet" to listOf("¿Qué te trae por aquí hoy?", "Justo estaba pensando en ti, ¿sabes?", "¿Vienes a pasar un rato conmigo?"),
        "howareyou" to listOf("Hoy pasaron cosas raras en la isla… ¿quieres que te cuente?", "¿Y a ti cómo te fue? Cuéntame todo."),
        "sad" to listOf("No tienes que contarme todo ahora… pero aquí estoy.", "¿Quieres que salgamos a caminar un rato? A veces ayuda."),
        "compliment" to listOf("N-no digas esas cosas tan de repente…", "¿Lo dices en serio o solo quieres molestarme?"),
        "affection" to listOf("…No te alejes todavía, ¿sí?", "Esto es… agradable. Muy agradable."),
        "chat" to listOf("¿Y qué piensas hacer después?", "Me gusta hablar contigo, ¿sabes?", "Cuéntame más, quiero saberlo todo."),
        "question" to listOf("Aunque… si lo pienso mejor, creo que tengo una idea.", "¿Por qué te interesa tanto, eh?"),
    )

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
        val kind = intent(last)
        var text = action(emotion, r) + " " + flavor(arch, lines.pick(r), r)
        FOLLOW[kind]?.let { text += "\n\n" + action(if (emotion == "enojado") "enojado" else "neutral", r) + " " + it.pick(r) }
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

    private fun line(c: Character, text: String, emotion: String, r: Random) = Line(c.name, action(emotion, r) + " " + flavor(archetype(c), text, r), emotion)

    /** Escenas de la isla sin Gemini, según relaciones y hora. */
    fun scenes(residents: List<Character>, night: Boolean, r: Random = Random): List<Scene> =
        if (residents.isEmpty()) emptyList() else List(3) { randomScene(residents, night, r) }

    /**
     * Personajes nombrados en una orden, aunque estén escritos a medias o sin tildes
     * ("mona", "Ganyu-sama", "sacaro" → Sacarosa).
     */
    fun mentioned(order: String, residents: List<Character>): List<Character> {
        val o = plain(order)
        val words = o.split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }
        return residents.filter { c ->
            val name = plain(c.name)
            name in o || name.split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length >= 3 }.any { nt ->
                words.any { w -> w == nt || (w.length >= 4 && nt.length >= 4 && (nt.startsWith(w) || w.startsWith(nt))) }
            }
        }.sortedBy { o.indexOf(plain(it.name).take(4)).let { i -> if (i < 0) Int.MAX_VALUE else i } }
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
        if (Island.coins(a.id) > 450 && r.nextInt(8) == 0) return buildScene(a, b, r)
        val type = when {
            rel.label == "desconocidos" -> "presentacion"
            rel.label == "pareja" && rel.score < 15 -> "ruptura"
            rel.label in listOf("rivales", "enemigos") || rel.score < -25 -> listOf("pelea", "carrera").pick(r)
            rel.score >= 55 && rel.label !in listOf("pareja", "ex") && r.nextInt(3) == 0 -> "confesion"
            rel.label == "pareja" -> listOf("cita", "cocina", "bar").pick(r)
            residents.size >= 3 && r.nextInt(6) == 0 -> "fiesta"
            else -> listOf("charla", "pesca", "cocina", "carrera", "bar").pick(r)
        }
        return build(type, a, b, residents, r)
    }

    private val BUILDS = listOf("🏪" to "Tienda", "🎪" to "Escenario", "🌻" to "Jardín", "⛩️" to "Templo", "🎡" to "Noria", "📚" to "Biblioteca", "🔭" to "Observatorio", "🍰" to "Pastelería")

    private fun buildScene(a: Character, b: Character, r: Random): Scene {
        val (emoji, name) = BUILDS.filter { (_, n) -> Island.places.none { it.label == "$n de ${a.name}" } }.ifEmpty { BUILDS }.pick(r)
        val cost = 200 + r.nextInt(5) * 50
        return Scene("plaza", listOf(a.name, b.name), "🔨 construyendo", listOf(
            line(a, "¡Voy a construir mi propia ${name.lowercase()}!", "feliz", r),
            line(b, "¿En serio? ¿Con qué dinero?", "sorprendido", r),
            line(a, "Ahorré mucho. ¡Ya vas a ver!", "riendo", r),
        ), listOf(Change(a.name, b.name, 2, "")), "🔨 ${a.name} construyó: $emoji $name", builds = listOf(Build(a.name, "$name de ${a.name}", emoji, cost)))
    }

    /** Un personaje llega a la isla: los que no lo conocen se presentan, los que sí lo saludan. */
    fun arrival(c: Character, how: String, residents: List<Character>, r: Random = Random): List<Scene> {
        val others = residents.filter { it.id != c.id }.shuffled(r).take(3)
        val lines = mutableListOf(line(c, "¡Hola! ${how.ifBlank { "Acabo de llegar a la isla." }}", "saluda", r))
        val changes = mutableListOf<Change>()
        others.forEach { o ->
            val rel = Island.rel(c.id, o.id)
            if (rel.label == "desconocidos") {
                lines += line(o, "¡Bienvenido/a! Soy ${o.name}. ¿Y tú?", "feliz", r)
                lines += line(c, "Soy ${c.name}. ¡Encantado/a!", "sonrojado", r)
                changes += Change(c.name, o.name, 5, "conocidos")
            } else {
                lines += line(o, if (rel.score >= 0) "¡${c.name}! ¡Qué alegría verte aquí!" else "Ugh… ¿${c.name}? ¿Qué haces aquí?", if (rel.score >= 0) "feliz" else "enojado", r)
                changes += Change(c.name, o.name, if (rel.score >= 0) 5 else -3, "")
            }
        }
        return listOf(Scene(if ("barco" in plain(how)) "muelle" else "plaza", listOf(c.name) + others.map { it.name }, "🧳 llegada", lines, changes,
            "🧳 ${c.name} llegó a la isla" + if (how.isNotBlank()) ": $how" else ""))
    }

    /** Un personaje se va: sus amigos lo extrañan, sus rivales lo festejan; si se va de malas, todo empeora. */
    fun departure(c: Character, how: String, good: Boolean, residents: List<Character>, r: Random = Random): List<Scene> {
        val others = residents.filter { it.id != c.id }
        val lines = mutableListOf(
            if (good) line(c, "Me voy de la isla… ${how.ifBlank { "Gracias por todo." }} ¡Los voy a extrañar!", "triste", r)
            else line(c, "¡Me voy de esta isla! ${how.ifBlank { "¡No aguanto más!" }}", "enojado", r),
        )
        val changes = mutableListOf<Change>()
        others.shuffled(r).take(3).forEach { o ->
            val rel = Island.rel(c.id, o.id)
            when {
                rel.score >= 30 && good -> { lines += line(o, "¡No te vayas, ${c.name}! …Cuídate mucho.", "triste", r); changes += Change(c.name, o.name, 5, "") }
                rel.score >= 30 -> { lines += line(o, "¿Así te vas, ${c.name}? Después de todo…", "triste", r); changes += Change(c.name, o.name, -15, "") }
                rel.score < 0 -> { lines += line(o, "¡Por fin! La isla va a estar más tranquila.", "riendo", r); changes += Change(c.name, o.name, -5, "") }
                else -> lines += line(o, "Bueno… suerte, ${c.name}.", "neutral", r)
            }
        }
        return listOf(Scene("muelle", listOf(c.name) + others.take(3).map { it.name }, if (good) "👋 despedida" else "💢 se va enojado",
            lines, changes, (if (good) "👋 " else "💢 ") + "${c.name} se fue de la isla" + if (how.isNotBlank()) ": $how" else ""))
    }

    private fun build(type: String, a: Character, b: Character, residents: List<Character>, r: Random): Scene = when (type) {
        "presentacion" -> Scene("plaza", listOf(a.name, b.name), "🤝 presentándose", listOf(
            line(a, "Hola… creo que no nos conocemos. Soy ${a.name}.", "saluda", r),
            line(b, "¡Mucho gusto! Yo soy ${b.name}.", "feliz", r),
            line(a, "¿Hace mucho que vives aquí?", "pensativo", r),
        ), listOf(Change(a.name, b.name, 6, "conocidos")), "🤝 ${a.name} y ${b.name} se conocieron")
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
            ), listOf(Change(a.name, b.name, r.nextInt(-4, 7), "")), "🏁 ${win.name} le ganó una carrera a ${lose.name} y se llevó 30 monedas",
                money = listOf(Money(win.name, 30, "premio"), Money(lose.name, -10, "inscripción"))) }
        "pesca" -> { val fish = rollFish(r.nextInt(100))
            Scene("muelle", listOf(a.name, b.name), "🎣 pescando", listOf(
                line(a, "Shh… creo que algo está picando…", "pensativo", r),
                line(b, "¡Tira, tira!", "sorprendido", r),
                line(a, "¡Saqué ${fish.first} ${fish.second}!", "feliz", r),
            ), listOf(Change(a.name, b.name, 5, "")), "🎣 ${a.name} pescó ${fish.first} ${fish.second} y se lo vendió a ${b.name}",
                trades = listOf(Trade(a.name, b.name, "${fish.first} ${fish.second}", 15 + r.nextInt(30)))) }
        "cocina" -> { val good = r.nextInt(4) != 0; val dish = listOf("ramen", "pastel de fresa", "curry", "panqueques", "sopa de hongos").pick(r)
            Scene("cafe", listOf(a.name, b.name), "🍳 cocinando", listOf(
                line(a, "¡Te preparé $dish, ${b.name}!", "feliz", r),
                if (good) line(b, "¡Mmm! ¡Está delicioso!", "feliz", r) else line(b, "…¿Esto es comestible?", "asustado", r),
                if (good) line(a, "¡Sabía que te iba a gustar!", "sonrojado", r) else line(a, "¡Oye! ¡Me esforcé mucho!", "triste", r),
            ), listOf(Change(a.name, b.name, if (good) 8 else -4, "")), if (good) "🍳 El $dish de ${a.name} fue un éxito" else "🍳 El $dish de ${a.name} fue un desastre",
                money = listOf(Money(a.name, -20, "ingredientes"))) }
        "bar" -> Scene("bar", listOf(a.name, b.name), "🍹 en el bar", listOf(
            line(a, "Salud, ${b.name}. Por otro día en la isla.", "feliz", r),
            line(b, "¡Salud! ¿Sabes qué? Me caes bien.", "riendo", r),
            line(a, "Jeje… tú también.", "sonrojado", r),
        ), listOf(Change(a.name, b.name, 6, "")), "🍹 ${a.name} y ${b.name} charlaron hasta tarde en el bar",
            money = listOf(Money(a.name, -15, "tragos"), Money(b.name, -15, "tragos")))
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
            }, guests.zipWithNext { x, y -> Change(x.name, y.name, 5, "") }, "🎉 ${guests.first().name} organizó una fiesta con ${guests.drop(1).joinToString { it.name }}",
                money = listOf(Money(guests.first().name, -60, "fiesta"))) }
        else -> Scene("plaza", listOf(a.name, b.name), "💬 charlando", listOf(
            line(a, "¡Hola, ${b.name}! ¿Qué tal tu día?", "saluda", r),
            line(b, listOf("Bastante bien, ¿y el tuyo?", "Algo aburrido… ¿hacemos algo?", "¡Genial! Hoy vi un pez enorme.").pick(r), "feliz", r),
        ), listOf(Change(a.name, b.name, 3, "")), "💬 ${a.name} y ${b.name} charlaron en la plaza")
    }

    /**
     * Convierte una orden del jugador en una escena: detecta qué tipo de evento es y quiénes lo hacen
     * (los que elegiste en [who], o si no, los que nombra la orden).
     */
    fun orderScene(order: String, who: List<String>, residents: List<Character>, r: Random = Random): Scene {
        val o = plain(order)
        val chosen = who.mapNotNull { n -> residents.firstOrNull { it.name.equals(n, true) } }
        val named = chosen.ifEmpty { mentioned(order, residents) }
        val cast = (named + residents.filter { it !in named }.shuffled(r)).distinct()
        val a = cast.first()
        val b = cast.getOrNull(1) ?: a
        val type = when {
            Regex("fiesta|celebr|cumplean").containsMatchIn(o) -> "fiesta"
            Regex("pele|discut|odi|enoj").containsMatchIn(o) -> "pelea"
            Regex("termin|separ|rompe|cortan").containsMatchIn(o) -> "ruptura"
            Regex("confies|enamor|novi|pareja|declar|beso").containsMatchIn(o) -> "confesion"
            Regex("cita").containsMatchIn(o) -> "cita"
            Regex("constru|edific").containsMatchIn(o) -> "construir"
            Regex("pesc").containsMatchIn(o) -> "pesca"
            Regex("carrera|corr").containsMatchIn(o) -> "carrera"
            Regex("cocin|comida|cena|almuerzo").containsMatchIn(o) -> "cocina"
            Regex("bar|tomar|trago|beber").containsMatchIn(o) -> "bar"
            else -> null
        }
        if (type == "construir") return buildScene(a, b, r)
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
