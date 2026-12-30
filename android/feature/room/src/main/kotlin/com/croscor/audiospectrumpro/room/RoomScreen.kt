package com.croscor.audiospectrumpro.room

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.croscor.audiospectrumpro.audio.WhileListening
import com.croscor.audiospectrumpro.ui.AppEnvironment
import com.croscor.audiospectrumpro.ui.AppSheet
import com.croscor.audiospectrumpro.ui.BarButton
import com.croscor.audiospectrumpro.ui.Heading
import com.croscor.audiospectrumpro.ui.HelpButton
import com.croscor.audiospectrumpro.ui.HelpTopic
import com.croscor.audiospectrumpro.ui.Message
import com.croscor.audiospectrumpro.ui.MicrophoneGate
import com.croscor.audiospectrumpro.ui.R
import com.croscor.audiospectrumpro.ui.ScreenFrame
import com.croscor.audiospectrumpro.ui.ShareButton
import com.croscor.audiospectrumpro.ui.ShareExtras
import com.croscor.audiospectrumpro.ui.Space
import com.croscor.audiospectrumpro.ui.isCompactHeight
import com.croscor.audiospectrumpro.ui.textOf
import com.croscor.audiospectrumpro.ui.windowWidth

@Composable
fun RoomScreen(env: AppEnvironment) {
    val context = LocalContext.current
    RoomScreen(env, env.model { RoomModel(env, context.applicationContext) })
}

@Composable
internal fun RoomScreen(env: AppEnvironment, model: RoomModel) {
    val context = LocalContext.current
    // A tablet shows the saved rooms beside the measurement.
    val hasColumn = windowWidth >= 720.dp && !isCompactHeight
    var isListOpen by rememberSaveable { mutableStateOf(env.demoState == "history") }
    WhileListening(env.hub, model::appear) { model.disappear(isTurning = context.isTurning) }
    LaunchedEffect(env.hub.route) { model.checkRoute() }

    ScreenFrame(env, textOf(R.string.room_title), actions = { Tools(env, model, if (hasColumn) null else ({ isListOpen = true })) }) {
        Row(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxHeight()) { Stage(env, model) }
            if (hasColumn) {
                Column(Modifier.width(320.dp).fillMaxHeight().verticalScroll(rememberScrollState())) {
                    Heading(textOf(R.string.room_saved_rooms), Modifier.padding(Space.edge))
                    SavedRooms(model, Space.edge, !model.isMeasuring, onOpen = model::open)
                }
            }
        }
    }
    if (isListOpen && !hasColumn) {
        AppSheet(textOf(R.string.room_saved_rooms), { isListOpen = false }) {
            SavedRooms(model, Space.s, onOpen = { model.open(it); isListOpen = false })
        }
    }
}

@Composable
private fun Stage(env: AppEnvironment, model: RoomModel) {
    val stage = model.stage
    val shown = model.shown
    var pulled by remember { mutableFloatStateOf(0f) }
    // An unsaved result is not thrown away by a gesture: there the way back belongs to the system.
    PredictiveBackHandler(model.opened != null || model.isMeasuring || stage is RoomModel.Stage.Failed && shown == null) { events ->
        try {
            // A gesture that is taken back ends this with an exception.
            events.collect { pulled = it.progress }
            if (model.opened != null) model.open(null) else if (model.isMeasuring) model.cancel() else model.reset()
        } finally {
            pulled = 0f
        }
    }
    Box(Modifier.fillMaxSize().graphicsLayer {
        scaleX = 1 - 0.08f * pulled
        scaleY = scaleX
        alpha = 1 - 0.4f * pulled
    }) {
        when {
            // Saving gives the result a name, it stays the same page.
            shown != null -> key(shown.date) { RoomResult(env, model, shown) }
            stage is RoomModel.Stage.Failed ->
                Message(R.drawable.ic_waveform_slash, textOf(R.string.room_failed_title), textOf(stage), action = textOf(R.string.app_try_again) to model::reset)
            else -> MicrophoneGate(env) { RoomMeasure(model) }
        }
    }
}

@Composable
private fun textOf(failure: RoomModel.Stage.Failed): String = when (val reason = failure.reason) {
    RoomFailure.NotHeard -> textOf(R.string.room_failed_not_heard)
    RoomFailure.NotStraight -> textOf(R.string.room_failed_not_straight)
    is RoomFailure.TooQuiet -> reasonOf(reason.band) + "\n\n" + adviceFor(failure.method)
}

@Composable
private fun Tools(env: AppEnvironment, model: RoomModel, openList: (() -> Unit)?) {
    model.shown?.let { shown ->
        val name = model.opened?.name ?: textOf(R.string.room_title)
        val table = { ShareExtras(files = listOf(ShareExtras.TextFile(RoomTable.fileName(name), "text/csv", RoomTable.csv(shown)))) }
        ShareButton(env, "RT60", "room", shown.date, table) { RoomPicture(shown, model.opened, model.compared) }
    }
    if (openList != null && !model.isMeasuring) BarButton(R.drawable.ic_list_bullets, textOf(R.string.room_saved_rooms), openList)
    HelpButton(textOf(R.string.room_title), listOf(
        HelpTopic(R.drawable.ic_timer, textOf(R.string.room_help_rt60_title), textOf(R.string.room_help_rt60)),
        HelpTopic(R.drawable.ic_hand_palm, textOf(R.string.room_help_good_title), textOf(R.string.room_help_good)),
        HelpTopic(R.drawable.ic_waveform, textOf(R.string.room_help_how_title), textOf(R.string.room_help_how)),
        HelpTopic(R.drawable.ic_chart_bar, textOf(R.string.room_help_bands_title), textOf(R.string.room_help_bands)),
        HelpTopic(R.drawable.ic_quotes, textOf(R.string.room_help_sentence_title), textOf(R.string.room_help_sentence)),
        HelpTopic(R.drawable.ic_info, textOf(R.string.room_help_limits_title), textOf(R.string.room_help_limits)),
    ))
}

/** A phone on its side. Half of an upright phone is low too, but too narrow for two columns. */
internal val hasTwoColumns: Boolean @Composable get() = isCompactHeight && windowWidth >= 530.dp

/** The screen goes away only to be made again. */
private val Context.isTurning: Boolean
    get() = generateSequence(this) { (it as? ContextWrapper)?.baseContext }.filterIsInstance<Activity>().firstOrNull()?.isChangingConfigurations == true
