package com.ejemplo.personajes

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Sound.load(this)
        Islands.init(this)
        Gemini.ctx = applicationContext
        setContent { CozyTheme { App() } }
    }

    override fun onPause() { super.onPause(); Sound.pauseMusic() }
    override fun onResume() { super.onResume(); Sound.resumeMusic() }
}
