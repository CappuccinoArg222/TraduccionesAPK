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
import java.util.Locale
import kotlin.math.abs

class TranslateService : Service() {

    companion object {
        const val EXTRA_CODE = "code"
        const val EXTRA_DATA = "data"
        const val EXTRA_SCRIPT = "script" // "latin", "ja" o "ko"
        private const val ACTION_STOP = "stop"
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
    private var busy = false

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
            .setContentText("Tocá la burbuja 文A para traducir la pantalla")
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
            contentDescription = "Traducir pantalla"
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0xDD1565C0.toInt()) }
        }
        val slop = ViewConfiguration.get(this).scaledTouchSlop
        var downX = 0f; var downY = 0f; var startX = 0; var startY = 0; var moved = false
        b.setOnTouchListener { v, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { downX = e.rawX; downY = e.rawY; startX = lp.x; startY = lp.y; moved = false }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX; val dy = e.rawY - downY
                    if (abs(dx) > slop || abs(dy) > slop) moved = true
                    if (moved) { lp.x = startX + dx.toInt(); lp.y = startY + dy.toInt(); wm.updateViewLayout(v, lp) }
                }
                MotionEvent.ACTION_UP -> if (!moved) { v.performClick(); translateScreen() }
            }
            true
        }
        wm.addView(b, lp)
        bubble = b
    }

    private fun translateScreen() {
        val b = bubble ?: return
        if (busy) return
        busy = true
        scope.launch {
            try {
                b.visibility = View.INVISIBLE
                delay(150) // esperar un cuadro sin la burbuja
                val bmp = latest?.toBitmap()
                b.visibility = View.VISIBLE
                if (bmp == null) { toast("No pude capturar la pantalla"); return@launch }
                b.text = "…"
                val blocks = recognizer!!.process(InputImage.fromBitmap(bmp, 0)).await().textBlocks
                    .filter { it.boundingBox != null && it.text.any(Char::isLetter) }
                val results = translateBlocks(bmp, blocks)
                bmp.recycle()
                if (results.isEmpty()) toast("No encontré texto para traducir") else showResults(results)
            } catch (e: Exception) {
                toast("Error: ${e.message}")
            } finally {
                b.text = "文A"
                busy = false
            }
        }
    }

    /** Junta los pedazos de cada globo, detecta el idioma una sola vez y traduce todos los globos a la vez. */
    private suspend fun translateBlocks(bmp: Bitmap, blocks: List<Text.TextBlock>): List<ResultView.Item> = coroutineScope {
        if (blocks.isEmpty()) return@coroutineScope emptyList()
        val groups = groupBubbles(
            blocks.map { val r = it.boundingBox!!; intArrayOf(r.left, r.top, r.right, r.bottom) },
            IntArray(blocks.size) { blocks[it].boundingBox!!.height() / blocks[it].lines.size.coerceAtLeast(1) }
        )
        // Con todo el texto de la pantalla junto el idioma se detecta bien, incluso en globos de 1 o 2 palabras.
        val pageText = blocks.joinToString(" ") { it.text }.take(2000)
        // shortcut: si no reconoce el idioma asume inglés; elegir el idioma a mano si eso falla seguido.
        val src = TranslateLanguage.fromLanguageTag(langId.identifyLanguage(pageText).await()) ?: TranslateLanguage.ENGLISH
        if (src == target) return@coroutineScope emptyList()
        val t = translators.getOrPut(src) {
            Translation.getClient(TranslatorOptions.Builder().setSourceLanguage(src).setTargetLanguage(target).build())
        }
        if (announced.add(src)) toast("Preparando idioma \"$src\" (la primera vez descarga ~30 MB)…")
        t.downloadModelIfNeeded().await()

        groups.map { g ->
            async {
                val parts = g.map { blocks[it] }
                val original = parts.joinToString("\n") { it.text }
                val translated = t.translate(prepareForTranslation(original)).await()
                val box = Rect(parts[0].boundingBox).apply { parts.forEach { union(it.boundingBox!!) } }
                withContext(Dispatchers.Default) {
                    letter(bmp, box, translated.matchCase(original), parts.sumOf { it.lines.size })
                }
            }
        }.awaitAll().filterNotNull()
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
    private fun letter(bmp: Bitmap, box: Rect, text: String, lines: Int): ResultView.Item? {
        val r = Rect(box).apply { inset(-2, -2) } // margen para el borde suavizado de las letras
        if (!r.intersect(0, 0, bmp.width, bmp.height) || r.width() < 3 || r.height() < 3) return null
        val px = IntArray(r.width() * r.height())
        bmp.getPixels(px, 0, r.width(), r.left, r.top, r.width(), r.height())
        val color = eraseText(px, r.width(), r.height())
        return ResultView.Item(r, Bitmap.createBitmap(px, r.width(), r.height(), Bitmap.Config.ARGB_8888), text, color, lines)
    }

    private fun showResults(items: List<ResultView.Item>) {
        bubble?.visibility = View.GONE
        val v = ResultView(this, items, comicFont)
        v.setOnClickListener { closeResults() }
        val lp = overlayParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        )
        if (Build.VERSION.SDK_INT >= 28) {
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        wm.addView(v, lp)
        resultView = v
    }

    private fun closeResults() {
        resultView?.let { wm.removeView(it); (it as ResultView).recycle() }
        resultView = null
        bubble?.visibility = View.VISIBLE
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
        resultView?.let { wm.removeView(it); (it as ResultView).recycle() }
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
