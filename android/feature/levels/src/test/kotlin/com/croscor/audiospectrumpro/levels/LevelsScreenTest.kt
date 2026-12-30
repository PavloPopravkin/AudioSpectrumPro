package com.croscor.audiospectrumpro.levels

import com.croscor.audiospectrumpro.testing.PictureTest
import org.junit.Test

class LevelsScreenTest : PictureTest() {
    @Test fun screen() {
        val env = environment()
        show { LevelsScreen(env) }
        settle()
        shoot("screen")
    }
}
