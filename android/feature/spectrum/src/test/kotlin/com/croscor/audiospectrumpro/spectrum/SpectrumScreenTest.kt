package com.croscor.audiospectrumpro.spectrum

import com.croscor.audiospectrumpro.testing.PictureTest
import org.junit.Test

class SpectrumScreenTest : PictureTest() {
    @Test fun screen() {
        val env = environment()
        show { SpectrumScreen(env) }
        settle()
        shoot("screen")
    }
}
