package com.ejemplo.traductorpantalla

import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts

class MainActivity : ComponentActivity() {

    private var script = "latin"

    private val capture = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val data = r.data
        if (r.resultCode == RESULT_OK && data != null) {
            startForegroundService(
                Intent(this, TranslateService::class.java)
                    .putExtra(TranslateService.EXTRA_CODE, r.resultCode)
                    .putExtra(TranslateService.EXTRA_DATA, data)
                    .putExtra(TranslateService.EXTRA_SCRIPT, script)
            )
            moveTaskToBack(true)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = (24 * resources.displayMetrics.density).toInt()
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(pad, pad, pad, pad)
            addView(TextView(this@MainActivity).apply {
                text = "Aparece una burbuja 文A sobre cualquier app. Tocala para traducir lo que hay en pantalla; tocá la traducción para cerrarla. La burbuja se puede arrastrar."
                textSize = 16f
            })
            addView(TextView(this@MainActivity).apply { text = "\nIdioma del texto en pantalla:"; textSize = 16f })
            addView(RadioGroup(this@MainActivity).apply {
                listOf("latin" to "Inglés, portugués, francés…", "ja" to "Japonés", "ko" to "Coreano").forEachIndexed { i, (key, label) ->
                    addView(RadioButton(this@MainActivity).apply {
                        id = i + 1
                        text = label
                        isChecked = i == 0
                        setOnClickListener { script = key }
                    })
                }
            })
            addView(Button(this@MainActivity).apply {
                text = "Iniciar traductor"
                setOnClickListener { start() }
            })
        })
    }

    private fun start() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Activá \"Mostrar sobre otras apps\" y volvé", Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            return
        }
        capture.launch(getSystemService(MediaProjectionManager::class.java).createScreenCaptureIntent())
    }
}
