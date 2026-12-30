package com.croscor.audiospectrumpro.generator

import com.croscor.audiospectrumpro.testing.PictureTest
import org.junit.Test

class GeneratorScreenTest : PictureTest() {
    @Test fun screen() {
        val env = environment()
        show { GeneratorScreen(env) }
        settle()
        shoot("screen")
    }
}
