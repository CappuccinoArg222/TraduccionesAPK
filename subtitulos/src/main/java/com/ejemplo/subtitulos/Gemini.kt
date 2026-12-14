package com.ejemplo.subtitulos

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Gemini (IA de Google): escucha el audio y devuelve subtítulos en español con sus tiempos. */
object Gemini {
    private const val API = "https://generativelanguage.googleapis.com"
    private var model: String? = null

    private fun open(url: String, key: String, method: String = "POST") =
        (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 20_000
            readTimeout = 600_000 // escuchar un video largo puede tardar varios minutos
            setRequestProperty("X-Goog-Api-Key", key)
        }

    private fun HttpURLConnection.reply(): String {
        val ok = responseCode in 200..299
        val text = (if (ok) inputStream else errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
        if (!ok) {
            val msg = runCatching { JSONObject(text).getJSONObject("error").getString("message") }.getOrDefault("error $responseCode")
            throw IOException(msg)
        }
        return text
    }

    /** Sube el archivo a Google (se borra solo a las 48 h). Devuelve su dirección para pedir los subtítulos. */
    suspend fun upload(key: String, file: File, mime: String, progress: (Int) -> Unit): String = withContext(Dispatchers.IO) {
        val start = open("$API/upload/v1beta/files", key).apply {
            doOutput = true
            setRequestProperty("X-Goog-Upload-Protocol", "resumable")
            setRequestProperty("X-Goog-Upload-Command", "start")
            setRequestProperty("X-Goog-Upload-Header-Content-Length", file.length().toString())
            setRequestProperty("X-Goog-Upload-Header-Content-Type", mime)
            setRequestProperty("Content-Type", "application/json")
        }
        start.outputStream.use { it.write(JSONObject().put("file", JSONObject().put("display_name", file.name)).toString().toByteArray()) }
        start.reply()
        val uploadUrl = start.getHeaderField("X-Goog-Upload-URL") ?: throw IOException("Google no aceptó la subida")
        start.disconnect()

        val up = open(uploadUrl, key).apply {
            doOutput = true
            setFixedLengthStreamingMode(file.length())
            setRequestProperty("X-Goog-Upload-Offset", "0")
            setRequestProperty("X-Goog-Upload-Command", "upload, finalize")
        }
        up.outputStream.use { out ->
            file.inputStream().use { input ->
                val buf = ByteArray(256 * 1024)
                var sent = 0L
                var last = -1
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    sent += n
                    val pct = (sent * 100 / file.length()).toInt()
                    if (pct != last) { last = pct; progress(pct) }
                }
            }
        }
        var info = JSONObject(up.reply()).getJSONObject("file")
        up.disconnect()

        // Los videos los procesa Google antes de poder usarlos.
        while (info.optString("state") == "PROCESSING") {
            delay(3000)
            info = JSONObject(open("$API/v1beta/${info.getString("name")}", key, "GET").reply())
        }
        if (info.optString("state") == "FAILED") throw IOException("Google no pudo leer el archivo")
        info.getString("uri")
    }

    /** Pide los subtítulos en español para el archivo subido. */
    suspend fun subtitles(key: String, fileUri: String, mime: String): List<Cue> = withContext(Dispatchers.IO) {
        val prompt = """
            You are a professional subtitler. Listen to the whole audio of this file.
            Transcribe everything that is said (in Japanese, English or any language) and translate it into natural,
            fluent, colloquial Latin American Spanish subtitles, the way a good fansub would read.
            Rules:
            - Cover the whole file from start to end, in order; do not skip or summarize anything.
            - Each subtitle: at most 2 short lines (about 42 characters per line), shown for 1 to 7 seconds.
            - "start" and "end" are seconds from the beginning of the file (decimals allowed), matching when it is spoken.
            - Keep names. Translate interjections naturally. If something is unclear, write the most plausible meaning in context.
            - If there is no speech at all, return an empty array.
            Return ONLY a JSON array of objects with "start", "end" and "text".
        """.trimIndent()
        val cueSchema = JSONObject().put("type", "OBJECT")
            .put("properties", JSONObject()
                .put("start", JSONObject().put("type", "NUMBER"))
                .put("end", JSONObject().put("type", "NUMBER"))
                .put("text", JSONObject().put("type", "STRING")))
            .put("required", JSONArray(listOf("start", "end", "text")))
        val body = JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("parts", JSONArray()
                .put(JSONObject().put("file_data", JSONObject().put("mime_type", mime).put("file_uri", fileUri)))
                .put(JSONObject().put("text", prompt)))))
            .put("generationConfig", JSONObject()
                .put("temperature", 0.2)
                .put("maxOutputTokens", 65536)
                .put("responseMimeType", "application/json")
                .put("responseSchema", JSONObject().put("type", "ARRAY").put("items", cueSchema)))
            .put("safetySettings", JSONArray().apply {
                // Herramienta de subtitulado: no bloquear diálogos de ficción.
                listOf("HARASSMENT", "HATE_SPEECH", "SEXUALLY_EXPLICIT", "DANGEROUS_CONTENT").forEach {
                    put(JSONObject().put("category", "HARM_CATEGORY_$it").put("threshold", "BLOCK_NONE"))
                }
            })
        // shortcut: los nombres de modelos de Google cambian seguido; se prueba en orden y se recuerda el que anduvo.
        val models = listOfNotNull(model) + listOf("gemini-flash-latest", "gemini-3.5-flash", "gemini-2.5-flash")
        var last: Exception? = null
        for (m in models.distinct()) {
            try {
                val c = open("$API/v1beta/models/$m:generateContent", key).apply {
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                }
                c.outputStream.use { it.write(body.toString().toByteArray()) }
                val parts = JSONObject(c.reply()).getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts")
                c.disconnect()
                val text = (0 until parts.length()).joinToString("") { parts.getJSONObject(it).optString("text") }
                val arr = JSONArray(text.trim().removePrefix("```json").removeSuffix("```").trim())
                model = m
                return@withContext List(arr.length()) {
                    val o = arr.getJSONObject(it)
                    Cue(o.getDouble("start"), o.getDouble("end"), o.getString("text"))
                }
            } catch (e: Exception) {
                last = e
            }
        }
        throw last ?: IOException("Gemini no respondió")
    }
}
