package com.croscor.audiospectrumpro.tuner

import com.croscor.audiospectrumpro.audio.DemoAudioHub
import com.croscor.audiospectrumpro.dsp.DemoSignal
import com.croscor.audiospectrumpro.testing.StorePictures
import org.junit.Test

class TunerStorePictures(language: String) : StorePictures(language) {
    @Test fun guitar() {
        val env = environment(DemoSignal.Sound.GUITAR, "intune").apply { settings.tunerInstrument.value = "guitar" }
        show { TunerScreen(env) }
        repeat(16) {
            (env.hub as DemoAudioHub).advance(2_400)
            settle(50)
        }
        keep("tuner/guitar")
    }
}
