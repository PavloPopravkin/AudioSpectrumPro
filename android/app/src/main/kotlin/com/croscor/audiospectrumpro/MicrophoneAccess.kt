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
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.croscor.audiospectrumpro.audio.DemoAudioHub
import com.croscor.audiospectrumpro.ui.AppEnvironment

/** The permission for the microphone: when to explain, when to ask, and what comes of it. Lives as long as the activity. */
class MicrophoneAccess(private val activity: ComponentActivity, private val env: AppEnvironment) {
    private val isDemo = env.hub is DemoAudioHub
    private var hasAsked by env.settings.hasAskedForMicrophone
    private var isWelcomeWanted by mutableStateOf(env.demoState == "welcome")
    private val asked = ViewModelProvider(activity)[Asked::class.java]

    private val question = activity.registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        asked.isOpen = false
        env.hub.start()
    }

    /** Outlives a turn of the phone, which makes the activity again under an open question. */
    class Asked : ViewModel() {
        var isOpen = false
        /** Android 11 has "only this time". Such a yes is gone at the next start and is asked for again, once. */
        var isRenewed = false
    }

    private val isGranted
        get() = ContextCompat.checkSelfPermission(activity, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    /** The person has not been asked yet: the welcome screen explains first. */
    val asksFirst get() = isWelcomeWanted || !isDemo && !hasAsked && !isGranted

    /** Continue on the welcome screen. */
    fun ask() {
        isWelcomeWanted = false
        hasAsked = true
        if (isDemo || isGranted) env.hub.start() else openQuestion()
    }

    /** A tab that listens came up. Never the first to ask. */
    fun listen() {
        if (asksFirst || asked.isOpen) return
        val wasGrantedOnce = !isDemo && !isGranted && !asked.isRenewed &&
            !ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.RECORD_AUDIO)
        if (wasGrantedOnce) {
            // After a final no the system answers at once and shows nothing.
            asked.isRenewed = true
            openQuestion()
        } else {
            env.hub.start()
        }
    }

    private fun openQuestion() {
        asked.isOpen = true
        question.launch(Manifest.permission.RECORD_AUDIO)
    }

    fun openPhoneSettings() =
        activity.startActivity(Intent(ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", activity.packageName, null)))
}
