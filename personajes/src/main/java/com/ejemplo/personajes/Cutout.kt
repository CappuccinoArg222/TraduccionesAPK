package com.ejemplo.personajes

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File

/** Recorta al personaje de su fondo (en el celular) para que el avatar no sea un rectángulo. */
object Cutout {
    private val segmenter by lazy {
        SubjectSegmentation.getClient(SubjectSegmenterOptions.Builder().enableForegroundBitmap().build())
    }

    /** Crea "<imagen>.cut.png". Devuelve null si no encontró un personaje (queda la imagen original). */
    suspend fun cut(src: File): File? = try {
        val bmp = withContext(Dispatchers.IO) { decodeSampled(src, 1600) }
        val fg = bmp?.let { segmenter.process(InputImage.fromBitmap(it, 0)).await().foregroundBitmap }
        if (fg == null) null else withContext(Dispatchers.Default) {
            val trimmed = trim(fg)
            File(src.parentFile, src.nameWithoutExtension + CUT).also { out ->
                out.outputStream().use { trimmed.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
        }
    } catch (e: Exception) {
        null
    }

    /** Recorta los bordes transparentes. */
    private fun trim(b: Bitmap): Bitmap {
        val w = b.width; val h = b.height
        val px = IntArray(w * h).also { b.getPixels(it, 0, w, 0, 0, w, h) }
        val box = alphaBounds(px, w, h) ?: return b
        val pad = 4
        val l = (box[0] - pad).coerceAtLeast(0); val t = (box[1] - pad).coerceAtLeast(0)
        val r = (box[2] + pad).coerceAtMost(w - 1); val bt = (box[3] + pad).coerceAtMost(h - 1)
        return Bitmap.createBitmap(b, l, t, r - l + 1, bt - t + 1)
    }

    /** Recorta las imágenes del personaje que todavía no estén recortadas. */
    suspend fun ensure(c: Character) {
        var changed = false
        for (f in c.images()) if (c.cutOf(f) == null && cut(f) != null) changed = true
        if (changed) Characters.version.value++
    }
}

/** [left, top, right, bottom] de los píxeles visibles, o null si todo es transparente. */
fun alphaBounds(px: IntArray, w: Int, h: Int): IntArray? {
    var l = w; var t = h; var r = -1; var b = -1
    for (y in 0 until h) for (x in 0 until w) if ((px[y * w + x] ushr 24) > 16) {
        if (x < l) l = x; if (x > r) r = x; if (y < t) t = y; if (y > b) b = y
    }
    return if (r < 0) null else intArrayOf(l, t, r, b)
}

/**
 * Después de agregar imágenes: les quita el fondo y le pide a Gemini qué emoción muestra cada una,
 * para usarlas en las emociones que todavía no tenían imagen.
 */
suspend fun learnImages(ctx: android.content.Context, c: Character, files: List<File>) {
    files.forEach { Cutout.cut(it) }
    val key = Settings.key(ctx)
    if (Settings.hasAi(ctx) && files.isNotEmpty()) {
        val emotions = runCatching { Gemini.classifyImages(key, files) }.getOrElse { emptyList() }
        files.zip(emotions).forEach { (f, e) -> c.emotionImages.putIfAbsent(e, f.name) }
    }
    c.images().firstOrNull()?.let { c.emotionImages.putIfAbsent("neutral", it.name) }
    c.save()
}
