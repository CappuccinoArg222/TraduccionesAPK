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

    private fun text(t: String) = JSONObject().put("text", t)
    private fun str() = JSONObject().put("type", "STRING")
    private fun obj(vararg fields: Pair<String, JSONObject>) = JSONObject().put("type", "OBJECT")
        .put("properties", JSONObject().apply { fields.forEach { put(it.first, it.second) } })
        .put("required", JSONArray(fields.map { it.first }))
    private fun emotionEnum() = str().put("enum", JSONArray(EMOTIONS))

    /** Un pedido a Gemini que devuelve JSON según el esquema. Prueba modelos en orden y recuerda el que anduvo. */
    private suspend fun generate(key: String, system: String?, contents: JSONArray, schema: JSONObject, temperature: Double): String =
        withContext(Dispatchers.IO) {
            val body = JSONObject()
                .put("contents", contents)
                .put("generationConfig", JSONObject()
                    .put("temperature", temperature)
                    .put("responseMimeType", "application/json")
                    .put("responseSchema", schema))
            if (system != null) body.put("systemInstruction", JSONObject().put("parts", JSONArray().put(text(system))))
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
                        if (!ok) throw IOException(runCatching { JSONObject(reply).getJSONObject("error").getString("message") }.getOrDefault("error ${c.responseCode}"))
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
                }
            }
            throw last ?: IOException("Gemini no respondió")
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
        history.takeLast(40).forEach { m ->
            if (turns.lastOrNull()?.first == m.fromUser) turns[turns.lastIndex] = m.fromUser to turns.last().second + "\n" + m.text
            else turns += m.fromUser to m.text
        }
        if (turns.firstOrNull()?.first == false) turns.add(0, true to "(empieza la conversación)")
        val contents = JSONArray()
        turns.forEach { (fromUser, t) ->
            contents.put(JSONObject().put("role", if (fromUser) "user" else "model").put("parts", JSONArray().put(text(t))))
        }
        val o = JSONObject(generate(key, systemPrompt(c), contents, obj("emotion" to emotionEnum(), "reply" to str()), 0.9))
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
    suspend fun islandScenes(key: String, residents: List<Character>, night: Boolean, hour: Float): List<Scene> {
        val names = residents.joinToString("\n") { c ->
            val rels = residents.filter { it.id != c.id }.joinToString("; ") { o -> Island.rel(c.id, o.id).let { "${o.name}: ${it.label} (${it.score})" } }
            "- ${c.name}: ${c.tagline}. Personality: ${c.personality.take(280)}. Relationships: ${rels.ifBlank { "none" }}"
        }
        val houses = residents.joinToString(", ") { "casa:${it.name}" }
        val prompt = """
            You direct a cozy, funny life-simulation island game like Tomodachi Life. Island name: ${Island.name}.
            Time: ${"%02d:%02d".format(hour.toInt(), ((hour % 1) * 60).toInt())} (${if (night) "night" else "day"}).
            Residents:
            $names
            Places: plaza, bar (drinks, chatting), cafe (cooking, eating), muelle (fishing), pista (races), and homes: $houses.
            Recent island news: ${Island.log.takeLast(8).joinToString(" | ").ifBlank { "(nothing yet)" }}
            ${if (Island.orders.isEmpty()) "" else "THE PLAYER ORDERS THIS TO HAPPEN NOW (top priority, show it clearly in the first scene): " + Island.orders.joinToString(" / ")}

            Write the next 3 short scenes of island life. Everyone acts exactly like themselves. Existing relationships matter:
            rivals and enemies clash, friends bond, couples are sweet, exes are awkward. Relationships can grow or break:
            friendships, crushes, confessions, dating, break-ups, jealousy, drama, reconciliations, parties, cooking
            together, fishing or racing contests, drinking and chatting at the bar, silly minigames between them.
            At night most residents go home to sleep unless something is happening. Keep it wholesome and fun, never sexual.
            Each scene:
            - place: one of plaza, bar, cafe, muelle, pista or casa:<Name>
            - who: 1 to 4 resident names exactly as written above
            - activity: an emoji + 2-4 words in Spanish (e.g. "🎣 concurso de pesca")
            - lines: 2 to 6 dialogue lines in Spanish (max 90 characters each), speaker = a name from "who", emotion from: ${EMOTIONS.joinToString()}
            - changes: relationship changes caused by the scene (a, b names; delta -30..30; label = new label from: ${REL_LABELS.joinToString()} or "" to keep it)
            - news: a one-line island headline in Spanish starting with an emoji.
        """.trimIndent()
        val lineSchema = obj("speaker" to str(), "text" to str(), "emotion" to emotionEnum())
        val changeSchema = obj("a" to str(), "b" to str(), "delta" to JSONObject().put("type", "INTEGER"), "label" to str())
        val sceneSchema = obj(
            "place" to str(), "who" to JSONObject().put("type", "ARRAY").put("items", str()), "activity" to str(),
            "lines" to JSONObject().put("type", "ARRAY").put("items", lineSchema),
            "changes" to JSONObject().put("type", "ARRAY").put("items", changeSchema), "news" to str(),
        )
        val arr = JSONArray(generate(key, null, userTurn(text(prompt)), JSONObject().put("type", "ARRAY").put("items", sceneSchema), 1.0))
        return List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            fun strings(name: String) = o.optJSONArray(name)?.let { a -> List(a.length()) { a.getString(it) } }.orEmpty()
            val lines = o.optJSONArray("lines")?.let { a -> List(a.length()) { a.getJSONObject(it).let { l -> Line(l.getString("speaker"), l.getString("text"), normalizeEmotion(l.optString("emotion"))) } } }.orEmpty()
            val changes = o.optJSONArray("changes")?.let { a -> List(a.length()) { a.getJSONObject(it).let { ch -> Change(ch.getString("a"), ch.getString("b"), ch.optInt("delta"), ch.optString("label")) } } }.orEmpty()
            Scene(o.optString("place", "plaza"), strings("who"), o.optString("activity"), lines, changes, o.optString("news"))
        }
    }
}
