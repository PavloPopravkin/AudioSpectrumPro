package com.croscor.audiospectrumpro.spectrum

import com.croscor.audiospectrumpro.audio.DemoAudioHub
import com.croscor.audiospectrumpro.testing.StorePictures
import org.junit.Test

class SpectrumStorePictures(language: String) : StorePictures(language) {
    private fun picture(name: String, seconds: Double, prepare: SpectrumModel.() -> Unit = {}) {
        val env = environment()
        show { SpectrumScreen(env) }
        settle(200)
        val model = env.model { SpectrumModel(env) }
        repeat((seconds * 60).toInt()) { index ->
            val last = model.frame.value
            (env.hub as DemoAudioHub).advance(800)
            val end = System.nanoTime() + 2_000_000_000
            while (model.frame.value === last && System.nanoTime() < end) Thread.sleep(1)
            if (index % 6 == 0) settle(50)
        }
        model.prepare()
        settle(500)
        keep(name)
    }

    @Test fun spectrum() = picture("spectrum/music", 0.5)
    @Test fun advice() = picture("spectrum/advice", 4.0) { openAdvice() }
}
