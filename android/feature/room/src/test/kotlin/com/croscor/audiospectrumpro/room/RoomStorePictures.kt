package com.croscor.audiospectrumpro.room

import android.app.Application
import com.croscor.audiospectrumpro.room.RoomModel.Stage
import com.croscor.audiospectrumpro.testing.StorePictures
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RoomStorePictures(language: String) : StorePictures(language) {
    @get:Rule val folder = TemporaryFolder()

    @Test fun result() {
        val env = environment(demoState = "result")
        val model = env.model { RoomModel(env, context as Application, RoomStore(File(folder.root, "rooms.json"))) }
        show { RoomScreen(env) }
        var left = 200
        while (model.stage == Stage.Ready && left-- > 0) settle(100)
        assertTrue("the room is measured", model.stage is Stage.Done)
        settle(400)
        keep("room/result")
    }
}
