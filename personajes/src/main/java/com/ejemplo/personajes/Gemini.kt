package com.ejemplo.personajes

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Gemini (IA de Google): arma la ficha del personaje, reconoce emociones en las imágenes y rolea. */
object Gemini {
    private var model: String? = null
    /** Se fija al abrir la app, para leer los ajustes (+18, otra IA). */
    lateinit var ctx: android.content.Context

    private fun text(t: String) = JSONObject().put("text", t)
    private fun str() = JSONObject().put("type", "STRING")
    private fun obj(vararg fields: Pair<String, JSONObject>) = JSONObject().put("type", "OBJECT")
        .put("properties", JSONObject().apply { fields.forEach { put(it.first, it.second) } })
        .put("required", JSONArray(fields.map { it.first }))
    private fun emotionEnum() = str().put("enum", JSONArray(EMOTIONS))

    private var rotation = 0

    /**
     * Pide la respuesta a la fila de claves (como FreeLLMAPI): prueba las claves activas en orden y, si una se
     * gastó, es inválida o falla, la pausa y sigue con la siguiente sin cortar lo que se estaba haciendo.
     * Las escenas +18 van a las claves marcadas +18; lo demás, a las normales.
     */
    private suspend fun generate(key: String, system: String?, contents: JSONArray, schema: JSONObject, temperature: Double, adultChat: Boolean = false): String {
        val order = Keys.candidates(Keys.load(ctx), adultChat, System.currentTimeMillis(), rotation++)
        if (order.isEmpty()) throw IOException("No hay claves de IA activas (o todas están en pausa)")
        var last: Exception? = null
        for (k in order) {
            try {
                val out = if (k.provider == "gemini") gemini(k.key, system, contents, schema, temperature) else openAi(k, system, contents, schema, temperature)
                if (k.status != "✅ funciona") Keys.update(ctx, k.id) { it.status = "✅ funciona" }
                return out
            } catch (e: Exception) {
                last = e
                val (pause, why) = Keys.cooldownFor((e as? ApiError)?.code ?: 0, e.message.orEmpty())
                Keys.update(ctx, k.id) { it.cooldownUntil = System.currentTimeMillis() + pause; it.status = "⏸ $why" }
            }
        }
        throw last ?: IOException("Ninguna IA respondió")
    }

    /** Gemini nativo. Prueba modelos en orden y recuerda el que anduvo. */
    private suspend fun gemini(key: String, system: String?, contents: JSONArray, schema: JSONObject, temperature: Double): String =
        withContext(Dispatchers.IO) {
            val body = JSONObject()
                .put("contents", contents)
                .put("generationConfig", JSONObject()
                    .put("temperature", temperature)
                    .put("responseMimeType", "application/json")
                    .put("responseSchema", schema))
            if (system != null) body.put("systemInstruction", JSONObject().put("parts", JSONArray().put(text(system))))
            // Con +18 activado se apagan los filtros que se pueden apagar; Google igual aplica sus propias reglas en su servidor.
            if (Settings.adult(ctx)) body.put("safetySettings", JSONArray().apply {
                listOf("HARASSMENT", "HATE_SPEECH", "SEXUALLY_EXPLICIT", "DANGEROUS_CONTENT").forEach {
                    put(JSONObject().put("category", "HARM_CATEGORY_$it").put("threshold", "BLOCK_NONE"))
                }
            })
            // shortcut: los nombres de modelos de Google cambian seguido; se prueba en orden.
            val models = listOfNotNull(model) + listOf("gemini-flash-latest", "gemini-3.5-flash", "gemini-2.5-flash")
            var last: Exception? = null
            for (m in models.distinct()) {
                try {
                    val c = URL("https://generativelanguage.googleapis.com/v1beta/models/$m:generateContent").openConnection() as HttpURLConnection
                    try {
                        c.requestMethod = "POST"
                        c.doOutput = true
                        c.connectTimeout = 15_000
                        c.readTimeout = 90_000
                        c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                        c.setRequestProperty("X-Goog-Api-Key", key)
                        c.outputStream.use { it.write(body.toString().toByteArray()) }
                        val ok = c.responseCode in 200..299
                        val reply = (if (ok) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
                        if (!ok) throw ApiError(c.responseCode, runCatching { JSONObject(reply).getJSONObject("error").getString("message") }.getOrDefault("error ${c.responseCode}"))
                        val cand = JSONObject(reply).getJSONArray("candidates").getJSONObject(0)
                        val parts = cand.optJSONObject("content")?.optJSONArray("parts")
                            ?: throw IOException("Google bloqueó la respuesta (${cand.optString("finishReason")})")
                        model = m
                        return@withContext (0 until parts.length()).joinToString("") { parts.getJSONObject(it).optString("text") }
                            .trim().removePrefix("```json").removeSuffix("```").trim()
                    } finally {
                        c.disconnect()
                    }
                } catch (e: Exception) {
                    last = e
                    if (e is ApiError && e.code in listOf(400, 401, 403, 429)) break // clave mala o gastada: no sirve probar otro modelo
                }
            }
            throw last ?: IOException("Gemini no respondió")
        }

    /** IA con el formato de OpenAI (Groq, OpenRouter, Mistral, Grok, FreeLLMAPI…): mismo pedido, otra dirección. */
    private suspend fun openAi(k: KeyEntry, system: String?, contents: JSONArray, schema: JSONObject, temperature: Double): String = withContext(Dispatchers.IO) {
        val messages = JSONArray()
        messages.put(JSONObject().put("role", "system").put("content",
            (system ?: "You are a helpful assistant.") + "\n\nAnswer ONLY with valid JSON (no markdown) matching this JSON schema:\n$schema"))
        for (i in 0 until contents.length()) {
            val turn = contents.getJSONObject(i)
            val parts = turn.getJSONArray("parts")
            val hasImage = (0 until parts.length()).any { parts.getJSONObject(it).has("inline_data") }
            // Solo texto: mandarlo como texto simple (algunos modelos no aceptan la lista de partes).
            val content: Any = if (!hasImage) (0 until parts.length()).joinToString("\n") { parts.getJSONObject(it).optString("text") }
            else JSONArray().apply {
                for (j in 0 until parts.length()) {
                    val p = parts.getJSONObject(j)
                    p.optJSONObject("inline_data")?.let { d ->
                        put(JSONObject().put("type", "image_url").put("image_url", JSONObject().put("url", "data:${d.getString("mime_type")};base64,${d.getString("data")}")))
                    } ?: put(JSONObject().put("type", "text").put("text", p.optString("text")))
                }
            }
            messages.put(JSONObject().put("role", if (turn.optString("role") == "model") "assistant" else "user").put("content", content))
        }
        val body = JSONObject().put("model", k.model.ifBlank { Keys.provider(k.provider).model }).put("messages", messages).put("temperature", temperature)
        val text = JSONObject(http(k, "/chat/completions", body)).getJSONArray("choices").getJSONObject(0).getJSONObject("message").optString("content")
        // Algunos modelos rodean el JSON con texto o ```json: quedarse con el JSON.
        val start = text.indexOfFirst { it == '{' || it == '[' }
        val end = text.indexOfLast { it == '}' || it == ']' }
        if (start < 0 || end < start) throw IOException("La IA no devolvió JSON")
        text.substring(start, end + 1)
    }

    private fun baseOf(k: KeyEntry) = k.baseUrl.ifBlank { Keys.provider(k.provider).baseUrl }.trimEnd('/')

    /** POST (con cuerpo) o GET a una IA compatible con OpenAI. */
    private fun http(k: KeyEntry, path: String, body: JSONObject?): String {
        val c = URL(baseOf(k) + path).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 15_000
            c.readTimeout = 120_000
            if (k.key.isNotEmpty()) c.setRequestProperty("Authorization", "Bearer ${k.key}")
            if (body != null) {
                c.requestMethod = "POST"
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                c.outputStream.use { it.write(body.toString().toByteArray()) }
            }
            val ok = c.responseCode in 200..299
            val reply = (if (ok) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (!ok) throw ApiError(c.responseCode, runCatching {
                JSONObject(reply).let { o -> o.optJSONObject("error")?.optString("message") ?: o.optString("message") ?: o.toString() }
            }.getOrDefault("error ${c.responseCode}").ifBlank { "error ${c.responseCode}" })
            return reply
        } finally {
            c.disconnect()
        }
    }

    /**
     * Prueba una clave con un pedido mínimo. En las compatibles con OpenAI también busca un modelo que exista
     * (si el elegido no está, toma uno gratis, y para +18 prefiere uno sin censura). Devuelve el texto de estado.
     */
    suspend fun testKey(k: KeyEntry): String = withContext(Dispatchers.IO) {
        try {
            if (k.provider == "gemini") {
                gemini(k.key, null, userTurn(text("Reply with {\"ok\": true}")), JSONObject().put("type", "OBJECT")
                    .put("properties", JSONObject().put("ok", JSONObject().put("type", "BOOLEAN"))), 0.0)
            } else {
                val ids = runCatching {
                    JSONObject(http(k, "/models", null)).optJSONArray("data")?.let { a -> List(a.length()) { a.getJSONObject(it).optString("id") } }
                }.getOrNull().orEmpty()
                if (ids.isNotEmpty() && k.model !in ids) k.model = pickModel(k, ids)
                http(k, "/chat/completions", JSONObject().put("model", k.model.ifBlank { Keys.provider(k.provider).model }).put("max_tokens", 5)
                    .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", "Di hola"))))
            }
            k.cooldownUntil = 0
            k.status = "✅ funciona" + if (k.model.isNotBlank()) " (${k.model})" else ""
        } catch (e: Exception) {
            k.status = "❌ " + (e.message ?: "no responde").take(120)
        }
        k.status
    }

    private fun pickModel(k: KeyEntry, ids: List<String>): String {
        val def = Keys.provider(k.provider).model
        if (def in ids && !(k.adult && k.provider == "openrouter")) return def
        val pool = if (k.provider == "openrouter") ids.filter { it.endsWith(":free") }.ifEmpty { ids } else ids
        val uncensored = Regex("dolphin|venice|uncensored|hermes|abliterat|nous|mytho|lumimaid", RegexOption.IGNORE_CASE)
        return (if (k.adult) pool.firstOrNull { uncensored.containsMatchIn(it) } else null)
            ?: pool.firstOrNull { Regex("llama.*(70b|instruct)|mistral|qwen|gemma", RegexOption.IGNORE_CASE).containsMatchIn(it) }
            ?: pool.first()
    }

    private fun userTurn(vararg parts: JSONObject) = JSONArray().put(JSONObject().put("role", "user").put("parts", JSONArray(parts.toList())))

    private fun imagePart(f: File): JSONObject? {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, opts)
        var sample = 1
        while (maxOf(opts.outWidth, opts.outHeight) / (sample * 2) >= 384) sample *= 2
        val bmp = BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        val bytes = ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.JPEG, 80, it) }.toByteArray()
        bmp.recycle()
        return JSONObject().put("inline_data", JSONObject().put("mime_type", "image/jpeg").put("data", Base64.encodeToString(bytes, Base64.NO_WRAP)))
    }

    /** Lee una página (wiki) y devuelve solo su texto. */
    suspend fun fetchPage(url: String): String = withContext(Dispatchers.IO) {
        val c = URL(url.trim()).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 15_000
            c.readTimeout = 30_000
            c.setRequestProperty("User-Agent", "Mozilla/5.0 (Android) GloboRol")
            val html = c.inputStream.bufferedReader().use { it.readText() }
            html.replace(Regex("(?is)<(script|style|noscript)[^>]*>.*?</\\1>"), " ")
                .replace(Regex("<[^>]+>"), " ")
                .replace("&nbsp;", " ").replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'")
                .replace(Regex("\\s+"), " ")
                .take(30_000)
        } finally {
            c.disconnect()
        }
    }

    /** Arma la ficha del personaje con la wiki, lo que contó el usuario y las imágenes. */
    suspend fun buildSheet(key: String, name: String, wiki: String, notes: String, userName: String, images: List<File>): JSONObject {
        val prompt = """
            Create a detailed roleplay character sheet for "$name" so an AI can play this character convincingly.
            Use the wiki text and the user's notes below (the notes take priority). The images show the character.
            Write every field in Spanish. Be specific: real attitudes, emotional reactions, habits, catchphrases and
            speech patterns, story, relationships. If the information is thin, infer what fits the character.
            - tagline: one short line describing who they are.
            - personality: how they think, feel and behave; what makes them happy, angry, embarrassed.
            - speech: how they talk (tone, formality, typical words, expressions, catchphrases, how they address others).
            - background: their story and world, briefly.
            - relationship: how they treat ${userName.ifBlank { "the user" }} at the start (default: a friendly acquaintance, unless the notes say otherwise).
            - likes: likes and dislikes.
            - greeting: the first message they would send to start the chat, fully in character, may include *actions*.

            User's notes:
            ${notes.ifBlank { "(none)" }}

            Wiki text:
            ${wiki.ifBlank { "(none)" }}
        """.trimIndent()
        val parts = listOf(text(prompt)) + images.take(3).mapNotNull(::imagePart)
        val schema = obj("tagline" to str(), "personality" to str(), "speech" to str(), "background" to str(),
            "relationship" to str(), "likes" to str(), "greeting" to str())
        return JSONObject(generate(key, null, userTurn(*parts.toTypedArray()), schema, 0.7))
    }

    /** Mira cada imagen y elige qué emoción muestra el personaje. */
    suspend fun classifyImages(key: String, images: List<File>): List<String> {
        if (images.isEmpty()) return emptyList()
        val parts = listOf(text(
            "These ${images.size} images show the same character. For each image, in order, choose the emotion or action " +
                "the character shows. Options: ${EMOTIONS.joinToString()}. Return a JSON array with exactly ${images.size} items."
        )) + images.mapNotNull(::imagePart)
        val arr = JSONArray(generate(key, null, userTurn(*parts.toTypedArray()), JSONObject().put("type", "ARRAY").put("items", emotionEnum()), 0.1))
        return List(images.size) { normalizeEmotion(arr.optString(it)) }
    }

    /** La respuesta del personaje y la emoción que siente. */
    suspend fun reply(key: String, c: Character, history: List<Message>): Message {
        // Gemini espera que la charla empiece con el usuario y que los turnos se alternen.
        val turns = mutableListOf<Pair<Boolean, String>>()
        history.takeLast(24).forEach { m -> // menos historial = respuestas más rápidas
            if (turns.lastOrNull()?.first == m.fromUser) turns[turns.lastIndex] = m.fromUser to turns.last().second + "\n" + m.text
            else turns += m.fromUser to m.text
        }
        if (turns.firstOrNull()?.first == false) turns.add(0, true to "(empieza la conversación)")
        val contents = JSONArray()
        turns.forEach { (fromUser, t) ->
            contents.put(JSONObject().put("role", if (fromUser) "user" else "model").put("parts", JSONArray().put(text(t))))
        }
        // Las claves +18 se guardan para las escenas calientes.
        val adult = Settings.adult(ctx) && c.adult && Keys.isSpicy(history.takeLast(4).joinToString(" ") { it.text })
        val o = JSONObject(generate(key, systemPrompt(c, Settings.adult(ctx)), contents, obj("emotion" to emotionEnum(), "reply" to str()), 0.9, adultChat = adult))
        return Message(false, o.getString("reply").trim(), normalizeEmotion(o.optString("emotion")))
    }

    /** Recuerdos nuevos importantes de la conversación reciente (para la memoria del personaje). */
    suspend fun newMemories(key: String, c: Character, recent: List<Message>): List<String> {
        val user = c.userName.ifBlank { "el usuario" }
        val chat = recent.joinToString("\n") { (if (it.fromUser) user else c.name) + ": " + it.text }
        val prompt = """
            You are ${c.name}'s memory. From this recent conversation, write up to 4 NEW important things ${c.name} should
            remember long term (facts about $user, promises, events, how the relationship changed). One short sentence each, in Spanish,
            written from ${c.name}'s point of view. Skip anything already in the existing memories. Return [] if nothing new.

            Existing memories:
            ${c.memories.joinToString("\n") { "- $it" }.ifBlank { "(none)" }}

            Conversation:
            $chat
        """.trimIndent()
        val arr = JSONArray(generate(key, null, userTurn(text(prompt)), JSONObject().put("type", "ARRAY").put("items", str()), 0.3))
        return List(arr.length()) { arr.getString(it).trim() }.filter { it.isNotEmpty() }
    }

    /**
     * El "director" de la isla: inventa las próximas escenas según quiénes son, cómo se llevan,
     * la hora y lo que ordenó el jugador.
     */
    suspend fun islandScenes(key: String, residents: List<Character>, night: Boolean, hour: Float, special: String? = null, adultScene: Boolean = false): List<Scene> {
        val names = residents.joinToString("\n") { c ->
            val rels = residents.filter { it.id != c.id }.joinToString("; ") { o -> Island.rel(c.id, o.id).let { "${o.name}: ${it.label} (${it.score})" } }
            "- ${c.name}${if (c.adult) " (adult)" else ""}: ${c.tagline}. Personality: ${c.personality.take(280)}. Money: ${Island.coins(c.id)} coins. Items: ${Island.items[c.id].orEmpty().joinToString().ifBlank { "nothing" }}. Relationships: ${rels.ifBlank { "none" }}"
        }
        val houses = residents.joinToString(", ") { "casa:${it.name}" }
        val prompt = """
            You direct a cozy, funny life-simulation island game like Tomodachi Life. Island name: ${Island.name}.
            Time: ${"%02d:%02d".format(hour.toInt(), ((hour % 1) * 60).toInt())} (${if (night) "night" else "day"}).
            Residents:
            $names
            Places: plaza, bar (drinks, chatting), cafe (cooking, eating), muelle (fishing), pista (races), and homes: $houses.
            Recent island news: ${Island.log.takeLast(8).joinToString(" | ").ifBlank { "(nothing yet)" }}
            Built places: ${Island.places.filter { it.key.startsWith("build:") }.joinToString { it.label }.ifBlank { "none" }}. Island treasury: ${Island.treasury} coins.
            ${special ?: ""}
            Lore: these characters may come from games, anime or books. If they know each other in their original story, they act
            with that shared history from the start (and you may set the matching label: familia, amigos, rivales, pareja…).
            If their relationship is "desconocidos", their first scene together is introducing themselves.
            Economy: residents earn coins (selling fish, cooking, jobs) and spend them (bar, café, gifts); they can sell items to each other
            and build new places if their story needs it and they can afford it (e.g. a shop, a stage, a garden, a lab).
            ${contentRule(Settings.adult(ctx), "the adult residents").replace("- ", "").let { "Content: $it Characters not marked (adult) are never part of sexual content." }}

            Write the next 2 scenes of island life. They are deep, detailed roleplay scenes, not summaries. Everyone acts exactly like themselves. Existing relationships matter:
            rivals and enemies clash, friends bond, couples are sweet, exes are awkward. Relationships can grow or break:
            friendships, crushes, confessions, dating, break-ups, jealousy, drama, reconciliations, parties, cooking
            together, fishing or racing contests, drinking and chatting at the bar, silly minigames between them.
            At night most residents go home to sleep unless something is happening.
            Each scene:
            - place: one of plaza, bar, cafe, muelle, pista or casa:<Name>
            - who: 1 to 4 resident names exactly as written above
            - activity: an emoji + 2-4 words in Spanish (e.g. "🎣 concurso de pesca")
            - lines: 5 to 10 lines in Spanish (up to 260 characters each), speaker = a name from "who", emotion from: ${EMOTIONS.joinToString()}.
              Each line mixes what the character says with their actions between asterisks, in third person and present tense,
              with gestures, expressions and feelings (e.g. "*la mira de reojo y se pone nerviosa* ¿Q-qué haces aquí?").
              The characters really talk to each other: they answer what the other said, tease, argue, flirt or comfort, and the
              scene builds up to a small moment or twist.
            - changes: relationship changes caused by the scene (a, b names; delta -30..30; label = new label from: ${REL_LABELS.joinToString()} or "" to keep it)
            - money: coins each resident earns (+) or spends (-) in the scene, with a short reason ([] if none)
            - trades: items sold between residents {seller, buyer, item, price} ([] if none)
            - builds: new places built {by, name (Spanish, short), emoji, cost} ([] if none; only when it fits the story)
            - news: a one-line island headline in Spanish starting with an emoji.
        """.trimIndent()
        val lineSchema = obj("speaker" to str(), "text" to str(), "emotion" to emotionEnum())
        val changeSchema = obj("a" to str(), "b" to str(), "delta" to JSONObject().put("type", "INTEGER"), "label" to str())
        val sceneSchema = obj(
            "place" to str(), "who" to JSONObject().put("type", "ARRAY").put("items", str()), "activity" to str(),
            "lines" to JSONObject().put("type", "ARRAY").put("items", lineSchema),
            "changes" to JSONObject().put("type", "ARRAY").put("items", changeSchema), "news" to str(),
            "money" to JSONObject().put("type", "ARRAY").put("items", obj("who" to str(), "delta" to JSONObject().put("type", "INTEGER"), "reason" to str())),
            "trades" to JSONObject().put("type", "ARRAY").put("items", obj("seller" to str(), "buyer" to str(), "item" to str(), "price" to JSONObject().put("type", "INTEGER"))),
            "builds" to JSONObject().put("type", "ARRAY").put("items", obj("by" to str(), "name" to str(), "emoji" to str(), "cost" to JSONObject().put("type", "INTEGER"))),
        )
        val arr = JSONArray(generate(key, null, userTurn(text(prompt)), JSONObject().put("type", "ARRAY").put("items", sceneSchema), 1.0, adultScene))
        return List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            fun strings(name: String) = o.optJSONArray(name)?.let { a -> List(a.length()) { a.getString(it) } }.orEmpty()
            val lines = o.optJSONArray("lines")?.let { a -> List(a.length()) { a.getJSONObject(it).let { l -> Line(l.getString("speaker"), l.getString("text"), normalizeEmotion(l.optString("emotion"))) } } }.orEmpty()
            val changes = o.optJSONArray("changes")?.let { a -> List(a.length()) { a.getJSONObject(it).let { ch -> Change(ch.getString("a"), ch.getString("b"), ch.optInt("delta"), ch.optString("label")) } } }.orEmpty()
            fun objs(name: String) = o.optJSONArray(name)?.let { a -> List(a.length()) { a.getJSONObject(it) } }.orEmpty()
            Scene(o.optString("place", "plaza"), strings("who"), o.optString("activity"), lines, changes, o.optString("news"),
                objs("money").map { Money(it.optString("who"), it.optInt("delta"), it.optString("reason")) },
                objs("trades").map { Trade(it.optString("seller"), it.optString("buyer"), it.optString("item"), it.optInt("price")) },
                objs("builds").map { Build(it.optString("by"), it.optString("name"), it.optString("emoji"), it.optInt("cost")) })
        }
    }
}
