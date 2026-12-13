package com.ejemplo.traductorpantalla

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.graphics.Typeface
import android.widget.Toast
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

/** Ajustes que se eligen en la pestaña "Abrir globo". */
object Settings {
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("ajustes", Context.MODE_PRIVATE)
    fun script(ctx: Context) = prefs(ctx).getString("script", "latin")!!
    fun setScript(ctx: Context, v: String) = prefs(ctx).edit().putString("script", v).apply()
    fun key(ctx: Context) = prefs(ctx).getString("google_key", "").orEmpty().trim()
    fun setKey(ctx: Context, v: String) = prefs(ctx).edit().putString("google_key", v.trim()).apply()
}

/** Lee el texto de una página, lo traduce y devuelve la página con la traducción dibujada encima. */
class PageTranslator(context: Context) {
    private val ctx = context.applicationContext
    private val mutex = Mutex()
    private var script: String = ""
    private var recognizer: TextRecognizer? = null
    private val langId = LanguageIdentification.getClient()
    private val translators = mutableMapOf<String, Translator>()
    // Traduce al idioma del celular (español si no está soportado).
    private val target = TranslateLanguage.fromLanguageTag(Locale.getDefault().language) ?: TranslateLanguage.SPANISH
    private val density = ctx.resources.displayMetrics.density

    // Letra de cómic que descarga la compilación en GitHub; si falta, una condensada en negrita.
    private val comicFont by lazy {
        try { Typeface.createFromAsset(ctx.assets, "comic.ttf") } catch (e: RuntimeException) { Typeface.create("sans-serif-condensed", Typeface.BOLD) }
    }

    private fun sourceFor(s: String) = when (s) { "ja" -> TranslateLanguage.JAPANESE; "ko" -> TranslateLanguage.KOREAN; else -> TranslateLanguage.ENGLISH }

    private fun recognizer(): TextRecognizer {
        val s = Settings.script(ctx)
        if (s != script || recognizer == null) {
            recognizer?.close()
            // Los lectores de japonés y coreano también leen alfabeto latino.
            recognizer = TextRecognition.getClient(
                when (s) {
                    "ja" -> JapaneseTextRecognizerOptions.Builder().build()
                    "ko" -> KoreanTextRecognizerOptions.Builder().build()
                    else -> TextRecognizerOptions.DEFAULT_OPTIONS
                }
            )
            script = s
        }
        return recognizer!!
    }

    private fun translator(src: String) = translators.getOrPut(src) {
        Translation.getClient(TranslatorOptions.Builder().setSourceLanguage(src).setTargetLanguage(target).build())
    }

    private fun toast(msg: String) = Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()

    /** Descarga el paquete de idioma y carga el lector de antemano, así la primera página sale rápido. */
    suspend fun prepare() = mutex.withLock {
        try {
            val blank = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
            recognizer().process(InputImage.fromBitmap(blank, 0)).await()
            blank.recycle()
            val src = sourceFor(script)
            if (src != target) translator(src).downloadModelIfNeeded().await()
        } catch (e: Exception) {
            toast("No pude preparar el idioma: ${e.message}")
        }
    }

    private class Bubble(val lines: List<Text.Line>, val vertical: Boolean, val box: Rect, val lineSize: Int) {
        // Japonés vertical: columnas de derecha a izquierda. Horizontal: de arriba a abajo.
        val text = lines.sortedBy { if (vertical) -it.boundingBox!!.right else it.boundingBox!!.top }.joinToString("\n") { it.text }
    }

    /**
     * Traduce una página. previous = traducciones de la página anterior, para que Gemini siga la historia.
     * Devuelve la página traducida (nueva imagen) y sus traducciones.
     */
    suspend fun translate(page: Bitmap, previous: List<String>): Pair<Bitmap, List<String>> = mutex.withLock {
        coroutineScope {
            val blocks = recognizer().process(InputImage.fromBitmap(page, 0)).await().textBlocks
            val lines = blocks.flatMap { it.lines }.filter { it.boundingBox != null && it.text.any(Char::isLetter) }
            val out = page.copy(Bitmap.Config.ARGB_8888, true)
            if (lines.isEmpty()) return@coroutineScope out to emptyList()
            fun Rect.isVertical() = height() > width() * 1.5f
            val boxes = lines.map { it.boundingBox!! }
            val bubbles = groupBubbles(
                boxes.map { intArrayOf(it.left, it.top, it.right, it.bottom) },
                IntArray(lines.size) { minOf(boxes[it].width(), boxes[it].height()) }
            ).map { g ->
                val ls = g.map { lines[it] }
                val vertical = ls.count { it.boundingBox!!.isVertical() } * 2 > ls.size
                val box = Rect(ls[0].boundingBox).apply { ls.forEach { union(it.boundingBox!!) } }
                Bubble(ls, vertical, box, ls.map { minOf(it.boundingBox!!.width(), it.boundingBox!!.height()) }.sorted()[ls.size / 2])
            }.let { all ->
                // Orden de lectura: por franjas de arriba a abajo; en manga japonés, de derecha a izquierda.
                val manga = all.count { it.vertical } * 2 > all.size
                val band = page.height / 12
                all.sortedWith(compareBy({ it.box.top / band }, { if (manga) -it.box.right else it.box.left }))
            }
            val originals = bubbles.map { it.text }
            val prepared = originals.map(::prepareForTranslation)

            val key = Settings.key(ctx)
            var translated: List<String>? = null
            if (key.isNotEmpty()) {
                translated = try { geminiTranslate(key, prepared, previous) } catch (e: Exception) {
                    try { googleTranslate(key, prepared) } catch (e2: Exception) {
                        toast("Google falló (${e.message}); uso el traductor del celular"); null
                    }
                }
            }
            translated = translated ?: offlineTranslate(blocks, prepared) ?: return@coroutineScope out to emptyList()

            val screen = withContext(Dispatchers.Default) {
                IntArray(page.width * page.height).also { page.getPixels(it, 0, page.width, 0, 0, page.width, page.height) }
            }
            val items = bubbles.indices
                .filter { translated[it].isNotBlank() && !translated[it].equals(prepared[it], ignoreCase = true) }
                .map { i -> async(Dispatchers.Default) { letter(page, screen, bubbles[i].box, translated[i].matchCase(originals[i]), bubbles[i].lineSize) } }
                .awaitAll().filterNotNull()
            withContext(Dispatchers.Default) { drawItems(Canvas(out), items, comicFont, density) }
            items.forEach { it.patch.recycle() }
            out to translated
        }
    }

    private var geminiModel: String? = null

    /**
     * Gemini (IA de Google): recibe todos los globos de la página en orden de lectura y los traduce
     * juntos, así quedan coherentes entre sí y puede adivinar lo que el lector de texto leyó mal.
     */
    private suspend fun geminiTranslate(key: String, texts: List<String>, previous: List<String>): List<String> = withContext(Dispatchers.IO) {
        val language = Locale.forLanguageTag(target).getDisplayLanguage(Locale.ENGLISH)
        val prompt = """
            You are a professional manga/comic translator (scanlation quality).
            Below is a JSON array with the text of every speech bubble and caption of ONE page, in reading order.
            The text comes from OCR, so it may contain recognition errors, broken or missing characters, or bubbles split oddly.
            Translate each element into natural, fluent, colloquial $language, the way a good fan translation would read.
            Keep the whole page coherent: use the surrounding bubbles to understand the scene, who is speaking and the tone.
            If an element is garbled or makes no sense, infer the most plausible meaning from the original and the context,
            and write a translation that stays close to the original and fits with the rest. Never leave anything untranslated
            and never answer with an explanation instead of a translation.
            Keep character names. Translate interjections and sound effects into natural $language equivalents (e.g. "Mm…", "Ah…").
            Keep each translation short enough to fit in the same bubble.
            Return ONLY a JSON array of exactly ${texts.size} strings, one per input element, in the same order.
            ${if (previous.isEmpty()) "" else "For context only (do not include it in the answer), the previous page was translated as: " + JSONArray(previous)}

            ${JSONArray(texts)}
        """.trimIndent()
        val body = JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt)))))
            .put("generationConfig", JSONObject()
                .put("temperature", 0.3)
                .put("responseMimeType", "application/json")
                .put("responseSchema", JSONObject().put("type", "ARRAY").put("items", JSONObject().put("type", "STRING"))))
            .put("safetySettings", JSONArray().apply {
                // Es una herramienta de traducción: no bloquear diálogos de ficción.
                listOf("HARASSMENT", "HATE_SPEECH", "SEXUALLY_EXPLICIT", "DANGEROUS_CONTENT").forEach {
                    put(JSONObject().put("category", "HARM_CATEGORY_$it").put("threshold", "BLOCK_NONE"))
                }
            })
        // shortcut: los nombres de modelos de Google cambian seguido; se prueba en orden y se recuerda el que anduvo.
        val models = listOfNotNull(geminiModel) + listOf(
            // Primero los "lite" (los más rápidos de Google); si no existen, los normales.
            "gemini-flash-lite-latest", "gemini-3.5-flash-lite", "gemini-2.5-flash-lite",
            "gemini-flash-latest", "gemini-3.5-flash", "gemini-2.5-flash"
        )
        var last: Exception? = null
        for (model in models.distinct()) {
            try {
                val reply = postJson("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent", key, body)
                val parts = JSONObject(reply).getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts")
                val text = (0 until parts.length()).joinToString("") { parts.getJSONObject(it).optString("text") }
                val arr = JSONArray(text.trim().removePrefix("```json").removeSuffix("```").trim())
                if (arr.length() != texts.size) throw IOException("Gemini devolvió ${arr.length()} de ${texts.size} globos")
                geminiModel = model
                return@withContext List(arr.length()) { arr.getString(it) }
            } catch (e: Exception) {
                last = e
            }
        }
        throw last ?: IOException("Gemini no respondió")
    }

    private fun postJson(url: String, key: String, body: JSONObject): String {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"
            c.doOutput = true
            c.connectTimeout = 10_000
            c.readTimeout = 30_000
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            c.setRequestProperty("X-Goog-Api-Key", key)
            c.outputStream.use { it.write(body.toString().toByteArray()) }
            val ok = c.responseCode in 200..299
            val reply = (if (ok) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (!ok) {
                val msg = runCatching { JSONObject(reply).getJSONObject("error").getString("message") }.getOrDefault("error ${c.responseCode}")
                throw IOException(msg)
            }
            return reply
        } finally {
            c.disconnect()
        }
    }

    /** Google Cloud Translation (respaldo si la clave no tiene Gemini): todos los globos en un solo pedido. */
    private suspend fun googleTranslate(key: String, texts: List<String>): List<String> = withContext(Dispatchers.IO) {
        val body = JSONObject().put("q", JSONArray(texts)).put("target", target).put("format", "text")
        val arr = JSONObject(postJson("https://translation.googleapis.com/language/translate/v2", key, body))
            .getJSONObject("data").getJSONArray("translations")
        List(arr.length()) { arr.getJSONObject(it).getString("translatedText") }
    }

    /** Traductor del celular (ML Kit). Devuelve null si el texto ya está en el idioma del celular. */
    private suspend fun offlineTranslate(blocks: List<Text.TextBlock>, texts: List<String>): List<String>? = coroutineScope {
        // Con todo el texto de la pantalla junto el idioma se detecta bien, incluso en globos de 1 o 2 palabras.
        val pageText = blocks.joinToString(" ") { it.text }.take(2000)
        // shortcut: si no reconoce el idioma asume inglés; elegir el idioma a mano si eso falla seguido.
        val src = TranslateLanguage.fromLanguageTag(langId.identifyLanguage(pageText).await()) ?: sourceFor(script)
        if (src == target) return@coroutineScope null
        val t = translator(src)
        t.downloadModelIfNeeded().await()
        texts.map { async { t.translate(it).await() } }.awaitAll()
    }

    private fun String.matchCase(original: String): String {
        val letters = original.filter { it.isLetter() }
        return if (letters.isNotEmpty() && letters.count { it.isUpperCase() } * 2 > letters.length) uppercase(Locale.getDefault()) else this
    }

    /** Recorta la zona del texto, le borra las letras originales y arma lo que se va a dibujar encima. */
    private fun letter(bmp: Bitmap, screen: IntArray, box: Rect, text: String, lineSize: Int): Item? {
        val r = Rect(box).apply { inset(-2, -2) } // margen para el borde suavizado de las letras
        if (!r.intersect(0, 0, bmp.width, bmp.height) || r.width() < 3 || r.height() < 3) return null
        val px = IntArray(r.width() * r.height())
        bmp.getPixels(px, 0, r.width(), r.left, r.top, r.width(), r.height())
        val bg = borderColor(px, r.width(), r.height())
        val color = eraseText(px, r.width(), r.height())
        val a = bubbleArea(screen, bmp.width, bmp.height, intArrayOf(r.left, r.top, r.right, r.bottom), bg)
        return Item(
            r, Rect(a[0], a[1], a[2], a[3]),
            Bitmap.createBitmap(px, r.width(), r.height(), Bitmap.Config.ARGB_8888), text, color, lineSize
        )
    }

}
