package com.croscor.audiospectrumpro

import android.os.Bundle
import android.provider.Settings
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.croscor.audiospectrumpro.data.choice
import com.croscor.audiospectrumpro.ui.AppEnvironment
import com.croscor.audiospectrumpro.ui.AppTheme
import com.croscor.audiospectrumpro.ui.Palette
import com.croscor.audiospectrumpro.ui.Theme

/** From AppCompat, because before Android 13 only that one can give the app a language of its own. */
class MainActivity : AppCompatActivity() {
    private lateinit var env: AppEnvironment
    private var isOnScreen by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        env = app.environment(intent)
        val microphone = MicrophoneAccess(this, env)
        env.microphoneGate = { screen -> Gate(env, microphone, screen) }
        setContent {
            val theme by env.settings.theme.choice<Theme>()
            val isDark = Palette.of(theme, isSystemInDarkTheme()).isDark
            LaunchedEffect(isDark) {
                val clear = Color.Transparent.toArgb()
                val style = if (isDark) SystemBarStyle.dark(clear) else SystemBarStyle.light(clear, Color.Black.copy(alpha = 0.4f).toArgb())
                enableEdgeToEdge(style, style)
            }
            AppTheme(theme, env.haptics, env.isReducedMotion) { Shell(env, microphone, isOnScreen) }
        }
    }

    override fun onStart() {
        super.onStart()
        // "Remove animations" of the phone sets this to 0. It can change while the app is away.
        env.isReducedMotion = Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        isOnScreen = true
    }

    override fun onStop() {
        super.onStop()
        // A turn of the phone or another language only makes the screen again.
        if (isChangingConfigurations) return
        isOnScreen = false
        env.hub.stop()
        env.hub.stopPlaying()
    }
}
