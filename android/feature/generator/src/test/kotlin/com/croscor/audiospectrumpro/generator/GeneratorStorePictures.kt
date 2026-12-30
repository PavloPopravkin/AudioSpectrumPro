package com.croscor.audiospectrumpro.generator

import com.croscor.audiospectrumpro.testing.StorePictures
import org.junit.Test

class GeneratorStorePictures(language: String) : StorePictures(language) {
    @Test fun tone() {
        val env = environment(demoState = "playing")
        show { GeneratorScreen(env) }
        settle()
        keep("generator/tone")
    }
}
