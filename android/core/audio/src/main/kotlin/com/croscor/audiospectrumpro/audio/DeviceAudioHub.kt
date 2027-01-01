package com.croscor.audiospectrumpro.audio

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.croscor.audiospectrumpro.dsp.OutputSlot
import com.croscor.audiospectrumpro.dsp.OutputSource
import com.croscor.audiospectrumpro.dsp.SampleRing

/** The microphone and the output of the phone. One for the life of the app, on the main thread. */
class DeviceAudioHub(private val context: Context) : AudioHub, Microphone.Events {
    override var phase by mutableStateOf(AudioHub.Phase.IDLE)
        private set
    override var playing by mutableStateOf<Player?>(null)
        private set
    override var capture by mutableIntStateOf(0)
        private set
    override val ring = SampleRing(RING_FRAMES)
    @Volatile override var sampleRate = 48_000.0
        private set
    @Volatile override var channels = 1
        private set

    private val manager = context.getSystemService(AudioManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val slot = OutputSlot()
    private var wantsMicrophone = false
    /** Another app has the microphone; the record goes on and brings silence. */
    private var isSilenced = false
    private var isUnprocessed = true
    /** The microphone that is wished for, and the one the sound comes from. */
    private var device = manager.bestMicrophone()
    private var heard = device
    private var microphone: Microphone? = null
    /** Closed or not: the next one waits until it has let go. */
    private var lastMicrophone: Microphone? = null
    private var loudspeaker: Loudspeaker? = null

    override var route by mutableStateOf(manager.readRoute(heard, isUnprocessed))
        private set

    init {
        manager.registerAudioDeviceCallback(object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) = devicesChanged()
            override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) = devicesChanged()
        }, main)
        ContextCompat.registerReceiver(context, object : BroadcastReceiver() {
            // Headphones were pulled out: what played in them must not go on through the loudspeaker.
            override fun onReceive(context: Context, intent: Intent) = slot.clear()
        }, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY), ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    // Listening

    override fun start() {
        if (phase == AudioHub.Phase.LISTENING || phase == AudioHub.Phase.STARTING) return
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            wantsMicrophone = false
            phase = AudioHub.Phase.DENIED
            return
        }
        wantsMicrophone = true
        rebuild()
        watchCalls()
    }

    override fun stop() {
        if (!wantsMicrophone) return
        wantsMicrophone = false
        rebuild()
    }

    /** Opens the microphone again for what is wanted now. The only place that starts or stops it. */
    private fun rebuild() {
        main.removeCallbacks(restart)
        microphone?.close()
        microphone = null
        isSilenced = false
        phase = when {
            !wantsMicrophone -> AudioHub.Phase.IDLE
            isInCall -> AudioHub.Phase.INTERRUPTED
            else -> {
                device = manager.bestMicrophone()
                heard = device
                microphone = Microphone(context, main, ring, device, this, lastMicrophone).also { it.open() }
                lastMicrophone = microphone
                AudioHub.Phase.STARTING
            }
        }
    }

    private val restart = Runnable { if (wantsMicrophone) rebuild() }

    /** Several events come at once when something is plugged in: one restart answers them all. */
    private fun scheduleRestart() {
        main.removeCallbacks(restart)
        main.postDelayed(restart, 250)
    }

    override fun willDeliver(sampleRate: Double, channels: Int) {
        if (this.sampleRate != sampleRate) ring.hush()
        this.sampleRate = sampleRate
        this.channels = channels
    }

    override fun opened(isUnprocessed: Boolean, device: AudioDeviceInfo?) {
        if (device != null) heard = device
        this.isUnprocessed = isUnprocessed
        readRoute()
        if (!isSilenced) resume()
    }

    override fun silenced(isSilent: Boolean) {
        isSilenced = isSilent
        if (isSilent) interrupt() else if (phase == AudioHub.Phase.INTERRUPTED) resume()
    }

    override fun lost() {
        phase = AudioHub.Phase.STARTING
        scheduleRestart()
    }

    override fun failed() {
        microphone = null
        phase = AudioHub.Phase.FAILED
    }

    private fun resume() {
        capture++
        phase = AudioHub.Phase.LISTENING
    }

    private fun interrupt() {
        slot.clear()
        if (wantsMicrophone) phase = AudioHub.Phase.INTERRUPTED
    }

    // Playing

    override fun play(source: OutputSource, by: Player) {
        slot.put(source)
        playing = by
        if (loudspeaker == null) openLoudspeaker()
        watchCalls()
    }

    override fun stopPlaying() = if (loudspeaker != null) slot.put(null) else slot.clear()

    private fun openLoudspeaker() {
        loudspeaker = Loudspeaker(slot, main) {
            loudspeaker = null
            // Something new came while the last sound was running out.
            if (slot.isActive) openLoudspeaker() else playing = null
        }.also { it.open() }
    }

    // What happens around the app

    private val isInCall get() = manager.mode != AudioManager.MODE_NORMAL

    /** Android sends no event about a call that works in every version, so this looks while there is something to lose. */
    private val callCheck = object : Runnable {
        override fun run() {
            if (isInCall) {
                if (phase != AudioHub.Phase.INTERRUPTED) {
                    interrupt()
                    microphone?.close()
                    microphone = null
                }
            } else if (phase == AudioHub.Phase.INTERRUPTED && !isSilenced) {
                rebuild()
            }
            // Nor about the sound moving between two outputs that are both connected.
            readRoute()
            if (wantsMicrophone || playing != null) main.postDelayed(this, 500)
        }
    }

    private fun watchCalls() {
        main.removeCallbacks(callCheck)
        main.postDelayed(callCheck, 500)
    }

    private fun devicesChanged() {
        if (wantsMicrophone && manager.bestMicrophone()?.id != device?.id) scheduleRestart()
        if (!wantsMicrophone) {
            device = manager.bestMicrophone()
            heard = device
        }
        readRoute()
    }

    private fun readRoute() { route = manager.readRoute(heard, isUnprocessed) }
}
