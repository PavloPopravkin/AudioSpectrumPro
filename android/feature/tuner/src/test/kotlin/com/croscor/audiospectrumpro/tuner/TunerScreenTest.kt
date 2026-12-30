package com.croscor.audiospectrumpro.tuner

import com.croscor.audiospectrumpro.testing.PictureTest
import org.junit.Test

class TunerScreenTest : PictureTest() {
    @Test fun screen() {
        val env = environment()
        show { TunerScreen(env) }
        settle()
        shoot("screen")
    }
}
