package com.croscor.audiospectrumpro

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.croscor.audiospectrumpro.audio.DemoAudioHub
import com.croscor.audiospectrumpro.ui.AppEnvironment

/** The permission for the microphone: when to explain, when to ask, and what comes of it. Lives as long as the activity. */
class MicrophoneAccess(private val activity: ComponentActivity, private val env: AppEnvironment) {
    private val isDemo = env.hub is DemoAudioHub
    private var hasAsked by env.settings.hasAskedForMicrophone
    private var isWelcomeWanted by mutableStateOf(env.demoState == "welcome")
    /** Android 11 has "only this time". Such a yes is gone at the next start and is asked for again, once. */
    private var isRenewed = false

    private val question = activity.registerForActivityResult(ActivityResultContracts.RequestPermission()) { env.hub.start() }

    private val isGranted
        get() = ContextCompat.checkSelfPermission(activity, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    /** The person has not been asked yet: the welcome screen explains first. */
    val asksFirst get() = isWelcomeWanted || !isDemo && !hasAsked && !isGranted

    /** Continue on the welcome screen. */
    fun ask() {
        isWelcomeWanted = false
        hasAsked = true
        if (isDemo || isGranted) env.hub.start() else question.launch(Manifest.permission.RECORD_AUDIO)
    }

    /** A tab that listens came up. Never the first to ask. */
    fun listen() {
        if (asksFirst) return
        val wasGrantedOnce = !isDemo && !isGranted && !isRenewed &&
            !ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.RECORD_AUDIO)
        if (wasGrantedOnce) {
            // After a final no the system answers at once and shows nothing.
            isRenewed = true
            question.launch(Manifest.permission.RECORD_AUDIO)
        } else {
            env.hub.start()
        }
    }

    fun openPhoneSettings() =
        activity.startActivity(Intent(ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", activity.packageName, null)))
}
