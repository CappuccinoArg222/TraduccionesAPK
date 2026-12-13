package com.ejemplo.traductorpantalla

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.Icon
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.DisplayMetrics
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.TextView
import android.widget.Toast
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.hypot
import android.os.SystemClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull

class TranslateService : Service() {

    companion object {
        const val EXTRA_CODE = "code"
        const val EXTRA_DATA = "data"
        const val EXTRA_SCRIPT = "script" // "latin", "ja" o "ko"
        const val PREFS = "ajustes"
        const val KEY_GOOGLE = "google_key"
        private const val ACTION_STOP = "stop"
        private const val SIG_W = 36
        private const val SIG_H = 64
        private const val CHANNEL = "traductor"
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val main = Handler(Looper.getMainLooper())
    private lateinit var wm: WindowManager
    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private var latest: Image? = null
    private var bubble: TextView? = null
    private var resultView: View? = null

    private var recognizer: TextRecognizer? = null
    private val langId = LanguageIdentification.getClient()
    private val translators = mutableMapOf<String, Translator>()
    // Traduce al idioma del celular (español si no está soportado).
    private val target = TranslateLanguage.fromLanguageTag(Locale.getDefault().language) ?: TranslateLanguage.SPANISH

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null || intent.action == ACTION_STOP) { stopSelf(); return START_NOT_STICKY }
        if (projection != null) return START_NOT_STICKY

        startForegroundNotification() // Android 14+: debe ir antes de getMediaProjection
        @Suppress("DEPRECATION")
        val data = intent.getParcelableExtra<Intent>(EXTRA_DATA) ?: run { stopSelf(); return START_NOT_STICKY }
        projection = getSystemService(MediaProjectionManager::class.java)
            .getMediaProjection(intent.getIntExtra(EXTRA_CODE, 0), data)
            .apply { registerCallback(object : MediaProjection.Callback() { override fun onStop() = stopSelf() }, main) }

        // Los lectores de japonés y coreano también leen alfabeto latino.
        recognizer = TextRecognition.getClient(
            when (intent.getStringExtra(EXTRA_SCRIPT)) {
                "ja" -> JapaneseTextRecognizerOptions.Builder().build()
                "ko" -> KoreanTextRecognizerOptions.Builder().build()
                else -> TextRecognizerOptions.DEFAULT_OPTIONS
            }
        )
        wm = getSystemService(WindowManager::class.java)
        startCapture()
        showBubble()
        scope.launch { warmUp(intent.getStringExtra(EXTRA_SCRIPT)) }
        return START_NOT_STICKY
    }

    private fun startForegroundNotification() {
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CHANNEL, "Traductor de pantalla", NotificationManager.IMPORTANCE_LOW))
        val stop = PendingIntent.getService(
            this, 0, Intent(this, TranslateService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE
        )
        val n = Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setContentTitle("Traductor activo")
            .setContentText("Tocá la burbuja 文A para pausar; arrastrala a la ✕ para cerrar")
            .addAction(Notification.Action.Builder(null as Icon?, "Detener", stop).build())
            .build()
        if (Build.VERSION.SDK_INT >= 29) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        else startForeground(1, n)
    }

    private fun screenMetrics() = DisplayMetrics().also {
        @Suppress("DEPRECATION")
        getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY).getRealMetrics(it)
    }

    // shortcut: el tamaño se fija al iniciar; si girás el celular, detené y volvé a iniciar.
    private fun startCapture() {
        val m = screenMetrics()
        val r = ImageReader.newInstance(m.widthPixels, m.heightPixels, PixelFormat.RGBA_8888, 3)
        // Guardamos siempre el último cuadro para tenerlo listo al tocar la burbuja.
        r.setOnImageAvailableListener({ it.acquireLatestImage()?.let { img -> latest?.close(); latest = img } }, main)
        reader = r
        virtualDisplay = projection!!.createVirtualDisplay(
            "traductor", m.widthPixels, m.heightPixels, m.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, r.surface, null, null
        )
    }

    private fun overlayParams(w: Int, h: Int, extraFlags: Int = 0) = WindowManager.LayoutParams(
        w, h, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or extraFlags, PixelFormat.TRANSLUCENT
    )

    private var bubbleLp: WindowManager.LayoutParams? = null
    private var closeTarget: TextView? = null
    private var live = false
    private var loop: Job? = null

    private fun showBubble() {
        val m = screenMetrics()
        val size = (56 * m.density).toInt()
        val lp = overlayParams(size, size).apply {
            gravity = Gravity.TOP or Gravity.START
            x = m.widthPixels - size
            y = m.heightPixels / 3
        }
        val b = TextView(this).apply {
            text = "文A"
            textSize = 18f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL }
        }
        val slop = ViewConfiguration.get(this).scaledTouchSlop
        var downX = 0f; var downY = 0f; var startX = 0; var startY = 0; var moved = false
        b.setOnTouchListener { v, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { downX = e.rawX; downY = e.rawY; startX = lp.x; startY = lp.y; moved = false }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX; val dy = e.rawY - downY
                    if (!moved && (abs(dx) > slop || abs(dy) > slop)) { moved = true; showCloseTarget(true) }
                    if (moved) {
                        lp.x = startX + dx.toInt(); lp.y = startY + dy.toInt(); wm.updateViewLayout(v, lp)
                        closeTarget?.alpha = if (overCloseTarget(e.rawX, e.rawY)) 1f else 0.6f
                    }
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) { v.performClick(); setLive(!live) }
                    else {
                        showCloseTarget(false)
                        if (overCloseTarget(e.rawX, e.rawY)) stopSelf()
                    }
                }
            }
            true
        }
        wm.addView(b, lp)
        bubble = b
        bubbleLp = lp
        setLive(true)
    }

    /** Círculo con ✕ abajo de la pantalla: soltar la burbuja ahí cierra el traductor. */
    private fun showCloseTarget(show: Boolean) {
        closeTarget?.let { wm.removeView(it) }
        closeTarget = null
        if (!show) return
        val m = screenMetrics()
        val size = (64 * m.density).toInt()
        val t = TextView(this).apply {
            text = "✕"
            textSize = 26f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            alpha = 0.6f
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0xDDC62828.toInt()) }
        }
        wm.addView(t, overlayParams(size, size, WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (m.widthPixels - size) / 2
            y = m.heightPixels - size - (96 * m.density).toInt()
        })
        closeTarget = t
    }

    private fun overCloseTarget(rawX: Float, rawY: Float): Boolean {
        val m = screenMetrics()
        val cx = m.widthPixels / 2f
        val cy = m.heightPixels - (128 * m.density)
        return hypot(rawX - cx, rawY - cy) < 80 * m.density
    }

    /** Tocar la burbuja: prende o apaga la traducción en vivo (apagada, la traducción desaparece al instante). */
    private fun setLive(on: Boolean) {
        live = on
        (bubble?.background as? GradientDrawable)?.setColor(if (on) 0xDD2E7D32.toInt() else 0xDD546E7A.toInt())
        bubble?.contentDescription = if (on) "Traducción en vivo activada. Tocar para pausar, arrastrar a la X para cerrar"
            else "Traducción pausada. Tocar para activar, arrastrar a la X para cerrar"
        loop?.cancel()
        clearOverlay()
        if (on) loop = scope.launch { liveLoop() }
    }

    /**
     * Traducción en vivo: mira la pantalla 4 veces por segundo. Cuando cambia (scroll, otra página)
     * saca la traducción vieja; cuando se queda quieta, traduce lo que hay y lo dibuja encima.
     */
    private suspend fun liveLoop() = coroutineScope {
        var lastSig: IntArray? = null
        var stableSince = 0L
        var ref: IntArray? = null      // cómo debería verse la pantalla ahora (con nuestra traducción encima)
        var refPendingSince = 0L       // > 0: se acaba de dibujar; tomar la referencia en 200 ms
        var job: Job? = null
        while (true) {
            delay(120)
            val img = latest ?: continue
            val sig = img.signature()
            val now = SystemClock.uptimeMillis()
            if (translatedFor != null) {
                if (refPendingSince > 0) { if (now - refPendingSince > 150) { ref = sig; refPendingSince = 0 }; continue }
                if (ref != null && !screenChanged(sig, ref)) continue
                // El contenido cambió (scroll, otra página): cortar lo que se estaba traduciendo y sacar lo viejo.
                job?.cancel()
                clearOverlay()
                ref = null
                lastSig = sig; stableSince = now
                continue
            }
            if (lastSig == null || screenChanged(sig, lastSig)) { lastSig = sig; stableSince = now; continue }
            if (now - stableSince < 200) continue
            // Quieta 200 ms y sin traducción encima: traducir. El bucle sigue vigilando mientras tanto.
            val bmp = img.toBitmap()
            translatedFor = sig
            ref = sig
            job = launch {
                try {
                    translateLive(bmp) { items -> showOverlay(items); refPendingSince = SystemClock.uptimeMillis() }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    toastOnce("Error: ${e.message}")
                } finally {
                    bmp.recycle()
                }
            }
        }
    }

    private var translatedFor: IntArray? = null

    /**
     * Al iniciar: descarga el paquete de idioma (una sola vez, ~30 MB) y hace una pasada de prueba
     * del lector y del traductor, así la primera traducción real ya sale instantánea.
     */
    private suspend fun warmUp(script: String?) {
        try {
            val src = when (script) { "ja" -> TranslateLanguage.JAPANESE; "ko" -> TranslateLanguage.KOREAN; else -> TranslateLanguage.ENGLISH }
            val blank = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
            recognizer!!.process(InputImage.fromBitmap(blank, 0)).await()
            blank.recycle()
            if (src == target) return
            val t = translator(src)
            if (announced.add(src)) toast("Descargando paquete de idioma (solo la primera vez)…")
            t.downloadModelIfNeeded().await()
            t.translate("Hello").await()
            toast("Traductor listo ✓")
        } catch (e: Exception) {
            toastOnce("No pude preparar el idioma: ${e.message}")
        }
    }

    private fun translator(src: String) = translators.getOrPut(src) {
        Translation.getClient(TranslatorOptions.Builder().setSourceLanguage(src).setTargetLanguage(target).build())
    }

    /** Muestra de la pantalla en una grilla chica de grises, para notar cambios sin procesar la imagen entera. */
    private fun Image.signature(): IntArray {
        val plane = planes[0]
        val buf = plane.buffer
        val skip = bubbleLp?.let { Rect(it.x, it.y, it.x + it.width, it.y + it.height) }
        return IntArray(SIG_W * SIG_H) { i ->
            val x = (i % SIG_W) * width / SIG_W + width / (2 * SIG_W)
            val y = (i / SIG_W) * height / SIG_H + height / (2 * SIG_H)
            if (skip?.contains(x, y) == true) 0 // la burbuja no cuenta como cambio de pantalla
            else {
                val o = y * plane.rowStride + x * plane.pixelStride
                ((buf.get(o).toInt() and 0xFF) + (buf.get(o + 1).toInt() and 0xFF) + (buf.get(o + 2).toInt() and 0xFF)) / 3
            }
        }
    }

    // Traducciones ya hechas: si el mismo globo vuelve a aparecer (scroll chico), sale al instante.
    private val cache = object : LinkedHashMap<String, String>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>) = size > 2000
    }
    private val shownToasts = mutableSetOf<String>()
    private fun toastOnce(msg: String) { if (shownToasts.add(msg.take(60))) toast(msg) }

    private class Bubble(val lines: List<Text.Line>, val vertical: Boolean, val box: Rect, val lineSize: Int) {
        // Japonés vertical: columnas de derecha a izquierda. Horizontal: de arriba a abajo.
        val text = lines.sortedBy { if (vertical) -it.boundingBox!!.right else it.boundingBox!!.top }.joinToString("\n") { it.text }
    }

    /**
     * Lee la pantalla, junta los pedazos de cada globo y los traduce. Primero muestra la traducción
     * rápida del celular (o la guardada) y, si hay clave, la reemplaza por la de Gemini cuando llega.
     */
    private suspend fun translateLive(bmp: Bitmap, showOverlay: (List<ResultView.Item>) -> Unit) = coroutineScope {
        fun show(items: List<ResultView.Item>) { ensureActive(); showOverlay(items) }
        val bubbleRect = bubbleLp?.let { Rect(it.x, it.y, it.x + it.width, it.y + it.height) }
        val blocks = recognizer!!.process(InputImage.fromBitmap(bmp, 0)).await().textBlocks
        val lines = blocks.flatMap { it.lines }.filter { l ->
            val b = l.boundingBox
            b != null && l.text.any(Char::isLetter) && (bubbleRect == null || !Rect.intersects(b, bubbleRect))
        }
        if (lines.isEmpty()) { show(emptyList()); return@coroutineScope }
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
            // Orden de lectura para que Gemini entienda la escena: por franjas de arriba a abajo;
            // dentro de cada franja, de derecha a izquierda en manga japonés.
            val manga = all.count { it.vertical } * 2 > all.size
            val band = bmp.height / 12
            all.sortedWith(compareBy({ it.box.top / band }, { if (manga) -it.box.right else it.box.left }))
        }
        val originals = bubbles.map { it.text }
        val prepared = originals.map(::prepareForTranslation)
        val screen = withContext(Dispatchers.Default) {
            IntArray(bmp.width * bmp.height).also { bmp.getPixels(it, 0, bmp.width, 0, 0, bmp.width, bmp.height) }
        }

        suspend fun render(translated: List<String>) = bubbles.indices
            .filter { translated[it].isNotBlank() && !translated[it].equals(prepared[it], ignoreCase = true) }
            .map { i -> async(Dispatchers.Default) { letter(bmp, screen, bubbles[i].box, translated[i].matchCase(originals[i]), bubbles[i].lineSize) } }
            .awaitAll().filterNotNull()

        val cached = prepared.map { cache[it] }
        if (cached.all { it != null }) { show(render(cached.map { it!! })); return@coroutineScope }

        val key = getSharedPreferences(PREFS, MODE_PRIVATE).getString(KEY_GOOGLE, "").orEmpty().trim()
        val missing = prepared.indices.filter { cached[it] == null }
        val best = if (key.isEmpty()) null else async {
            try { geminiTranslate(key, prepared) } catch (e: Exception) {
                try { googleTranslate(key, prepared) } catch (e2: Exception) {
                    toastOnce("Google falló (${e.message}); uso el traductor del celular"); null
                }
            }
        }
        // Fase rápida: traductor del celular (en menos de un segundo) mientras Google piensa.
        val quick = withTimeoutOrNull(1500) { offlineTranslate(blocks, missing.map { prepared[it] }) }
        if (quick != null) {
            val merged = cached.toMutableList()
            missing.forEachIndexed { k, i -> merged[i] = quick[k] }
            val items = render(merged.map { it.orEmpty() })
            show(items)
        }
        val good = best?.await()
        if (good != null) {
            prepared.indices.forEach { cache[prepared[it]] = good[it] }
            val items = render(good)
            show(items)
        } else if (quick == null && best == null) {
            show(emptyList()) // texto ya en el idioma del celular
        }
    }

    private var geminiModel: String? = null

    /**
     * Gemini (IA de Google): recibe todos los globos de la página en orden de lectura y los traduce
     * juntos, así quedan coherentes entre sí y puede adivinar lo que el lector de texto leyó mal.
     */
    private suspend fun geminiTranslate(key: String, texts: List<String>): List<String> = withContext(Dispatchers.IO) {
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
        val src = TranslateLanguage.fromLanguageTag(langId.identifyLanguage(pageText).await()) ?: TranslateLanguage.ENGLISH
        if (src == target) return@coroutineScope null
        val t = translator(src)
        if (announced.add(src)) toast("Descargando paquete de idioma (solo la primera vez)…")
        t.downloadModelIfNeeded().await()
        texts.map { async { t.translate(it).await() } }.awaitAll()
    }

    private val announced = mutableSetOf<String>()

    // Letra de cómic que descarga la compilación en GitHub; si falta, una condensada en negrita.
    private val comicFont by lazy {
        try { Typeface.createFromAsset(assets, "comic.ttf") } catch (e: RuntimeException) { Typeface.create("sans-serif-condensed", Typeface.BOLD) }
    }

    private fun String.matchCase(original: String): String {
        val letters = original.filter { it.isLetter() }
        return if (letters.isNotEmpty() && letters.count { it.isUpperCase() } * 2 > letters.length) uppercase(Locale.getDefault()) else this
    }

    /** Recorta la zona del texto, le borra las letras originales y arma lo que se va a dibujar encima. */
    private fun letter(bmp: Bitmap, screen: IntArray, box: Rect, text: String, lineSize: Int): ResultView.Item? {
        val r = Rect(box).apply { inset(-2, -2) } // margen para el borde suavizado de las letras
        if (!r.intersect(0, 0, bmp.width, bmp.height) || r.width() < 3 || r.height() < 3) return null
        val px = IntArray(r.width() * r.height())
        bmp.getPixels(px, 0, r.width(), r.left, r.top, r.width(), r.height())
        val bg = borderColor(px, r.width(), r.height())
        val color = eraseText(px, r.width(), r.height())
        val a = bubbleArea(screen, bmp.width, bmp.height, intArrayOf(r.left, r.top, r.right, r.bottom), bg)
        return ResultView.Item(
            r, Rect(a[0], a[1], a[2], a[3]),
            Bitmap.createBitmap(px, r.width(), r.height(), Bitmap.Config.ARGB_8888), text, color, lineSize
        )
    }

    /** Dibuja la traducción encima de la pantalla. No toma toques: se puede seguir scrolleando debajo. */
    private fun showOverlay(items: List<ResultView.Item>) {
        removeOverlayView()
        if (items.isEmpty()) return
        val v = ResultView(this, items, comicFont)
        val lp = overlayParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        )
        if (Build.VERSION.SDK_INT >= 28) {
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        wm.addView(v, lp)
        resultView = v
        bubble?.let { wm.removeView(it); wm.addView(it, bubbleLp) } // la burbuja siempre arriba de la traducción
    }

    private fun removeOverlayView() {
        resultView?.let { wm.removeView(it); (it as ResultView).recycle() }
        resultView = null
    }

    private fun clearOverlay() {
        removeOverlayView()
        translatedFor = null
    }

    private fun Image.toBitmap(): Bitmap {
        val plane = planes[0]
        // Las filas pueden traer relleno extra: se crea más ancho y después se recorta.
        val rowPadding = plane.rowStride - plane.pixelStride * width
        val padded = Bitmap.createBitmap(width + rowPadding / plane.pixelStride, height, Bitmap.Config.ARGB_8888)
        padded.copyPixelsFromBuffer(plane.buffer.rewind())
        if (rowPadding == 0) return padded
        return Bitmap.createBitmap(padded, 0, 0, width, height).also { padded.recycle() }
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    override fun onDestroy() {
        scope.cancel()
        removeOverlayView()
        closeTarget?.let { wm.removeView(it) }
        bubble?.let { wm.removeView(it) }
        virtualDisplay?.release()
        latest?.close()
        reader?.close()
        projection?.stop()
        recognizer?.close()
        langId.close()
        translators.values.forEach { it.close() }
        super.onDestroy()
    }
}
