package com.ejemplo.subtitulos

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import android.widget.Toast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer

object Settings {
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("ajustes", Context.MODE_PRIVATE)
    fun key(ctx: Context) = prefs(ctx).getString("google_key", "").orEmpty().trim()
    fun setKey(ctx: Context, v: String) = prefs(ctx).edit().putString("google_key", v.trim()).apply()
}

/**
 * Biblioteca de videos guardada en el celular:
 *   videos/<id>/video.mp4    copia del video
 *   videos/<id>/thumb.jpg    miniatura
 *   videos/<id>/name.txt     nombre
 *   videos/<id>/status.txt   en qué paso va ("Listo" cuando terminó)
 *   videos/<id>/subs.srt     subtítulos en español
 */
object Videos {
    const val DONE = "Listo"

    class Video(val dir: File) {
        val id: String get() = dir.name
        val name: String get() = File(dir, "name.txt").takeIf { it.exists() }?.readText()?.trim().orEmpty().ifEmpty { "Video" }
        val file: File? get() = dir.listFiles()?.firstOrNull { it.name.startsWith("video.") }
        val thumb = File(dir, "thumb.jpg")
        val subs = File(dir, "subs.srt")
        val status: String get() = File(dir, "status.txt").takeIf { it.exists() }?.readText().orEmpty()
        val ready: Boolean get() = subs.exists() && status == DONE
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val queue = Mutex() // de a un video por vez, para no pasarse del límite gratis de Google
    private val running = mutableSetOf<String>()

    /** Cambia cada vez que algo de la biblioteca cambia: la pantalla se actualiza sola. */
    val version = MutableStateFlow(0)

    private fun root(ctx: Context) = File(ctx.filesDir, "videos").apply { mkdirs() }

    fun all(ctx: Context): List<Video> =
        root(ctx).listFiles()?.filter { it.isDirectory }?.sortedByDescending { it.name }?.map(::Video).orEmpty()

    fun isWorking(v: Video) = v.id in running

    private fun setStatus(v: Video, s: String) {
        File(v.dir, "status.txt").writeText(s)
        version.value++
    }

    /** Agrega videos (elegidos o compartidos) y empieza a subtitularlos en orden. */
    fun add(ctx: Context, uris: List<Uri>) {
        val app = ctx.applicationContext
        scope.launch {
            for (uri in uris) {
                val v = try {
                    withContext(Dispatchers.IO) { import(app, uri) }
                } catch (e: Exception) {
                    Toast.makeText(app, "No pude copiar el video: ${e.message}", Toast.LENGTH_LONG).show()
                    continue
                }
                version.value++
                subtitle(app, v)
            }
        }
    }

    private fun import(ctx: Context, uri: Uri): Video {
        var name = "Video"
        ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) name = it.getString(0) ?: name
        }
        val ext = name.substringAfterLast('.', "mp4").lowercase().take(5)
        val v = Video(File(root(ctx), System.currentTimeMillis().toString()).apply { mkdirs() })
        val dst = File(v.dir, "video.$ext")
        ctx.contentResolver.openInputStream(uri)!!.use { input -> dst.outputStream().use { input.copyTo(it) } }
        File(v.dir, "name.txt").writeText(name.substringBeforeLast('.'))
        File(v.dir, "status.txt").writeText("En cola…")
        MediaMetadataRetriever().apply {
            try {
                setDataSource(dst.path)
                getScaledFrameAtTime(1_000_000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 480, 270)
                    ?.let { bmp -> v.thumb.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 85, it) } }
            } catch (_: Exception) {
                // sin miniatura: la tarjeta muestra un ícono
            } finally {
                release()
            }
        }
        return v
    }

    /** Saca el audio, lo manda a Gemini y guarda los subtítulos. Se puede volver a llamar si falló. */
    fun subtitle(ctx: Context, v: Video) {
        val app = ctx.applicationContext
        if (!running.add(v.id)) return
        version.value++
        scope.launch {
            try {
                queue.withLock {
                    val key = Settings.key(app)
                    if (key.isEmpty()) { setStatus(v, "Falta la clave de Google"); return@withLock }
                    val video = v.file ?: run { setStatus(v, "Falta el archivo del video"); return@withLock }
                    setStatus(v, "Preparando audio…")
                    // Mandar solo el audio: es mucho más liviano y sube más rápido que el video entero.
                    val audio = withContext(Dispatchers.IO) { extractAudio(video, File(v.dir, "audio.m4a")) }
                    val send = audio ?: video
                    val mime = if (audio != null) "audio/mp4"
                        else MimeTypeMap.getSingleton().getMimeTypeFromExtension(video.extension) ?: "video/mp4"
                    setStatus(v, "Subiendo 0%")
                    val uri = Gemini.upload(key, send, mime) { pct -> setStatus(v, "Subiendo $pct%") }
                    setStatus(v, "Escuchando y traduciendo…")
                    val cues = Gemini.subtitles(key, uri, mime)
                    withContext(Dispatchers.IO) {
                        v.subs.writeText(toSrt(cues))
                        audio?.delete()
                    }
                    setStatus(v, if (cues.isEmpty()) "No se escuchó diálogo" else DONE)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                setStatus(v, "Error: ${e.message}")
            } finally {
                running.remove(v.id)
                version.value++
            }
        }
    }

    /** Copia la pista de audio AAC a un .m4a sin recodificar. Devuelve null si el video no la tiene así. */
    private fun extractAudio(src: File, dst: File): File? {
        val ex = MediaExtractor()
        var mux: MediaMuxer? = null
        return try {
            ex.setDataSource(src.path)
            val track = (0 until ex.trackCount).firstOrNull {
                ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME) == MediaFormat.MIMETYPE_AUDIO_AAC
            } ?: return null
            ex.selectTrack(track)
            mux = MediaMuxer(dst.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val out = mux.addTrack(ex.getTrackFormat(track))
            mux.start()
            val buf = ByteBuffer.allocate(1 shl 20)
            val info = MediaCodec.BufferInfo()
            while (true) {
                val n = ex.readSampleData(buf, 0)
                if (n < 0) break
                val flags = if (ex.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
                info.set(0, n, ex.sampleTime, flags)
                mux.writeSampleData(out, buf, info)
                ex.advance()
            }
            mux.stop()
            dst
        } catch (e: Exception) {
            dst.delete()
            null // se manda el video completo
        } finally {
            runCatching { mux?.release() }
            ex.release()
        }
    }

    fun rename(v: Video, name: String) { File(v.dir, "name.txt").writeText(name); version.value++ }

    fun delete(v: Video) { v.dir.deleteRecursively(); version.value++ }
}
