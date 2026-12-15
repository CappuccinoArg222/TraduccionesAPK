package com.ejemplo.personajes

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri

/**
 * Puente con la app de Grok del celular: copia la escena, abre Grok con el mensaje listo
 * y al volver lee la respuesta que copiaste. Así se usa tu cuenta gratis de Grok sin clave de API.
 */
object GrokApp {
    const val PACKAGE = "ai.x.grok"

    fun send(ctx: Context, text: String) {
        ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("escena", text))
        val share = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            ctx.startActivity(Intent(share).setPackage(PACKAGE))
        } catch (e: ActivityNotFoundException) {
            // Si Grok no acepta "compartir", se abre igual y el mensaje queda copiado para pegarlo.
            ctx.packageManager.getLaunchIntentForPackage(PACKAGE)?.let { ctx.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                ?: ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$PACKAGE")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    /** Lo que haya en el portapapeles, si no es el mismo mensaje que mandamos. */
    fun copiedReply(ctx: Context, sent: String): String? =
        ctx.getSystemService(ClipboardManager::class.java).primaryClip?.takeIf { it.itemCount > 0 }
            ?.getItemAt(0)?.coerceToText(ctx)?.toString()?.trim()?.takeIf { it.isNotEmpty() && it != sent.trim() }
}
