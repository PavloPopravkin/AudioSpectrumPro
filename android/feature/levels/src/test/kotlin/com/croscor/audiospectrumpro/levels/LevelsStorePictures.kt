package com.croscor.audiospectrumpro.levels

import com.croscor.audiospectrumpro.testing.StorePictures
import org.junit.Test

class LevelsStorePictures(language: String) : StorePictures(language) {
    private fun picture(state: String) {
        val env = environment(demoState = state)
        show { LevelsScreen(env) }
        settle(900)
        keep("levels/$state")
    }

    @Test fun level() = picture("level")
    @Test fun loudness() = picture("loudness")
}
