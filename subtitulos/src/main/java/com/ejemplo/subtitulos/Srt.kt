package com.ejemplo.subtitulos

import kotlin.math.roundToLong

/** Una línea de subtítulo: desde/hasta en segundos. */
data class Cue(val start: Double, val end: Double, val text: String)

private fun stamp(seconds: Double): String {
    val ms = (seconds.coerceAtLeast(0.0) * 1000).roundToLong()
    return "%02d:%02d:%02d,%03d".format(ms / 3_600_000, ms / 60_000 % 60, ms / 1000 % 60, ms % 1000)
}

/** Arma un archivo .srt; ordena las líneas y corrige finales imposibles que a veces devuelve la IA. */
fun toSrt(cues: List<Cue>): String = cues
    .filter { it.text.isNotBlank() }
    .sortedBy { it.start }
    .mapIndexed { i, c ->
        val end = if (c.end > c.start) c.end else c.start + 2.0
        "${i + 1}\n${stamp(c.start)} --> ${stamp(end)}\n${c.text.trim()}\n"
    }
    .joinToString("\n")
