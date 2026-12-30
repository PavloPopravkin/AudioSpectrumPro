package com.croscor.audiospectrumpro.room

import com.croscor.audiospectrumpro.testing.PictureTest
import org.junit.Test

class RoomScreenTest : PictureTest() {
    @Test fun screen() {
        val env = environment()
        show { RoomScreen(env) }
        settle()
        shoot("screen")
    }
}
