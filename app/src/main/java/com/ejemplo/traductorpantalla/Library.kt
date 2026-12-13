package com.ejemplo.traductorpantalla

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.widget.Toast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Capturas y carpetas guardadas en el celular:
 *   pending/0001.jpg…             capturas sacadas con el globo, todavía sin carpeta
 *   library/<id>/name.txt         nombre de la carpeta
 *   library/<id>/orig/0001.jpg    capturas originales, en el orden en que se sacaron
 *   library/<id>/tr/0001.jpg      las mismas, traducidas
 */
object Library {
    class Folder(val dir: File) {
        val id: String get() = dir.name
        val name: String get() = File(dir, "name.txt").takeIf { it.exists() }?.readText()?.trim().orEmpty().ifEmpty { "Sin nombre" }
        val originals: List<File> get() = File(dir, "orig").listFiles()?.filter { it.extension == "jpg" }?.sortedBy { it.name }.orEmpty()
        fun translated(original: File) = File(File(dir, "tr"), original.name)
        fun translatedCount() = originals.count { translated(it).exists() }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val running = mutableSetOf<String>()
    private var translator: PageTranslator? = null

    /** Cambia cada vez que hay capturas, carpetas o páginas traducidas nuevas: la pantalla se actualiza sola. */
    val version = MutableStateFlow(0)

    private fun pendingDir(ctx: Context) = File(ctx.filesDir, "pending").apply { mkdirs() }
    private fun libraryDir(ctx: Context) = File(ctx.filesDir, "library").apply { mkdirs() }
    private fun translator(ctx: Context) = translator ?: PageTranslator(ctx).also { translator = it }

    fun pending(ctx: Context): List<File> = pendingDir(ctx).listFiles()?.filter { it.extension == "jpg" }?.sortedBy { it.name }.orEmpty()

    /** Guarda una captura del globo con el número que sigue. Devuelve cuántas capturas hay sin guardar. */
    fun savePending(ctx: Context, bmp: Bitmap): Int {
        val n = (pending(ctx).maxOfOrNull { it.nameWithoutExtension.toIntOrNull() ?: 0 } ?: 0) + 1
        writeJpg(bmp, File(pendingDir(ctx), "%04d.jpg".format(n)))
        version.value++
        return pending(ctx).size
    }

    fun folders(ctx: Context): List<Folder> =
        libraryDir(ctx).listFiles()?.filter { it.isDirectory }?.sortedByDescending { it.name }?.map(::Folder).orEmpty()

    fun createFromPending(ctx: Context, name: String): Folder {
        val dir = File(libraryDir(ctx), System.currentTimeMillis().toString())
        val orig = File(dir, "orig").apply { mkdirs() }
        File(dir, "tr").mkdirs()
        File(dir, "name.txt").writeText(name)
        pending(ctx).forEachIndexed { i, f -> f.renameTo(File(orig, "%04d.jpg".format(i + 1))) }
        version.value++
        return Folder(dir)
    }

    fun rename(f: Folder, name: String) { File(f.dir, "name.txt").writeText(name); version.value++ }

    fun delete(f: Folder) { f.dir.deleteRecursively(); version.value++ }

    fun isTranslating(f: Folder) = f.id in running

    fun prepareInBackground(ctx: Context) { scope.launch { translator(ctx).prepare() } }

    /** Traduce en orden las páginas de la carpeta que todavía no estén traducidas (sigue donde quedó). */
    fun translateMissing(ctx: Context, f: Folder) {
        if (!running.add(f.id)) return
        version.value++
        scope.launch {
            var previous = emptyList<String>()
            try {
                for (orig in f.originals) {
                    val out = f.translated(orig)
                    if (out.exists()) continue
                    val page = withContext(Dispatchers.IO) { BitmapFactory.decodeFile(orig.path) } ?: continue
                    val (done, lines) = translator(ctx).translate(page, previous)
                    previous = lines
                    withContext(Dispatchers.IO) {
                        // Escribir aparte y renombrar: nunca queda una página a medio guardar.
                        val tmp = File(out.parentFile, out.name + ".tmp")
                        writeJpg(done, tmp)
                        tmp.renameTo(out)
                    }
                    page.recycle()
                    done.recycle()
                    version.value++
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Toast.makeText(ctx, "No pude traducir: ${e.message}", Toast.LENGTH_LONG).show()
            } finally {
                running.remove(f.id)
                version.value++
            }
        }
    }

    private fun writeJpg(bmp: Bitmap, file: File) {
        file.parentFile?.mkdirs()
        file.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 95, it) }
    }
}
