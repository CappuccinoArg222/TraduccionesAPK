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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.hypot

/**
 * El globo flotante. 1 toque = captura (se numeran en orden). 3 toques = se pone amarillo y abre
 * la biblioteca para guardar las capturas en una carpeta. Arrastrarlo a la ✕ lo cierra.
 */
class TranslateService : Service() {

    companion object {
        const val EXTRA_CODE = "code"
        const val EXTRA_DATA = "data"
        private const val ACTION_STOP = "stop"
        private const val CHANNEL = "traductor"
        private const val COLOR_NORMAL = 0xEE9D8DF1.toInt() // lavanda
        private const val COLOR_YELLOW = 0xEEF2C14E.toInt()
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val main = Handler(Looper.getMainLooper())
    private lateinit var wm: WindowManager
    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private var latest: Image? = null
    private var bubble: TextView? = null
    private var bubbleLp: WindowManager.LayoutParams? = null
    private var closeTarget: TextView? = null
    private var taps = 0
    private var capturing = false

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
        wm = getSystemService(WindowManager::class.java)
        startCapture()
        showBubble()
        return START_NOT_STICKY
    }

    private fun startForegroundNotification() {
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CHANNEL, "Globo traductor", NotificationManager.IMPORTANCE_LOW))
        val stop = PendingIntent.getService(
            this, 0, Intent(this, TranslateService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE
        )
        val n = Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setContentTitle("Globo activo")
            .setContentText("1 toque: captura · 3 toques: biblioteca")
            .addAction(Notification.Action.Builder(null as Icon?, "Cerrar globo", stop).build())
            .build()
        if (Build.VERSION.SDK_INT >= 29) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        else startForeground(1, n)
    }

    private fun screenMetrics() = DisplayMetrics().also {
        @Suppress("DEPRECATION")
        getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY).getRealMetrics(it)
    }

    // shortcut: el tamaño se fija al iniciar; si girás el celular, cerrá y volvé a abrir el globo.
    private fun startCapture() {
        val m = screenMetrics()
        val r = ImageReader.newInstance(m.widthPixels, m.heightPixels, PixelFormat.RGBA_8888, 3)
        // Guardamos siempre el último cuadro para tenerlo listo al tocar el globo.
        r.setOnImageAvailableListener({ it.acquireLatestImage()?.let { img -> latest?.close(); latest = img } }, main)
        reader = r
        virtualDisplay = projection!!.createVirtualDisplay(
            "globo", m.widthPixels, m.heightPixels, m.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, r.surface, null, null
        )
    }

    private fun overlayParams(w: Int, h: Int, extraFlags: Int = 0) = WindowManager.LayoutParams(
        w, h, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or extraFlags, PixelFormat.TRANSLUCENT
    )

    private fun showBubble() {
        val m = screenMetrics()
        val size = (58 * m.density).toInt()
        val lp = overlayParams(size, size).apply {
            gravity = Gravity.TOP or Gravity.START
            x = m.widthPixels - size
            y = m.heightPixels / 3
        }
        val b = TextView(this).apply {
            textSize = 18f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(COLOR_NORMAL); setStroke((2 * m.density).toInt(), Color.WHITE) }
            elevation = 8 * m.density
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
                    if (!moved) { v.performClick(); onTap() }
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
        refreshBubble()
    }

    private fun refreshBubble() {
        val n = Library.pending(this).size
        bubble?.text = if (n == 0) "文A" else "$n"
        bubble?.contentDescription = "Globo: $n capturas. Un toque captura, tres toques abren la biblioteca, arrastrar a la X cierra"
    }

    private fun setBubbleColor(c: Int) { (bubble?.background as? GradientDrawable)?.setColor(c) }

    // Esperar un momento para distinguir 1 toque (captura) de 3 toques (biblioteca).
    private val tapAction = Runnable {
        val n = taps
        taps = 0
        if (n >= 3) openLibrary() else capture()
    }

    private fun onTap() {
        taps++
        main.removeCallbacks(tapAction)
        if (taps >= 3) main.post(tapAction) else main.postDelayed(tapAction, 280)
    }

    private fun capture() {
        val b = bubble ?: return
        if (capturing) return
        capturing = true
        scope.launch {
            try {
                b.visibility = View.INVISIBLE // que el globo no salga en la captura
                delay(150)
                val bmp = latest?.toBitmap()
                b.visibility = View.VISIBLE
                if (bmp == null) { toast("No pude capturar la pantalla"); return@launch }
                val n = withContext(Dispatchers.IO) { Library.savePending(this@TranslateService, bmp) }
                bmp.recycle()
                b.text = "$n"
                b.animate().scaleX(1.25f).scaleY(1.25f).setDuration(90).withEndAction {
                    b.animate().scaleX(1f).scaleY(1f).setDuration(90)
                }
            } finally {
                capturing = false
            }
        }
    }

    private fun openLibrary() {
        setBubbleColor(COLOR_YELLOW)
        // Con el permiso de "mostrar sobre otras apps", Android deja abrir la app desde el globo.
        startActivity(
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(MainActivity.EXTRA_OPEN_LIBRARY, true)
        )
        main.postDelayed({ setBubbleColor(COLOR_NORMAL); refreshBubble() }, 2500)
    }

    /** Círculo con ✕ abajo de la pantalla: soltar el globo ahí lo cierra. */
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
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0xDDE07A5F.toInt()) }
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
        return hypot(rawX - m.widthPixels / 2f, rawY - (m.heightPixels - 128 * m.density)) < 80 * m.density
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
        main.removeCallbacks(tapAction)
        closeTarget?.let { wm.removeView(it) }
        bubble?.let { wm.removeView(it) }
        virtualDisplay?.release()
        latest?.close()
        reader?.close()
        projection?.stop()
        super.onDestroy()
    }
}
