package com.croscor.audiospectrumpro

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.croscor.audiospectrumpro.testing.PictureTest
import com.croscor.audiospectrumpro.ui.AppDialog
import com.croscor.audiospectrumpro.ui.AppText
import com.croscor.audiospectrumpro.ui.ChoiceMenu
import com.croscor.audiospectrumpro.ui.Fader
import com.croscor.audiospectrumpro.ui.Heading
import com.croscor.audiospectrumpro.ui.HelpSheet
import com.croscor.audiospectrumpro.ui.HelpTopic
import com.croscor.audiospectrumpro.ui.LiveCanvas
import com.croscor.audiospectrumpro.ui.LocalFmt
import com.croscor.audiospectrumpro.ui.LocalPalette
import com.croscor.audiospectrumpro.ui.Notice
import com.croscor.audiospectrumpro.ui.NumberDialog
import com.croscor.audiospectrumpro.ui.Panel
import com.croscor.audiospectrumpro.ui.PrimaryButton
import com.croscor.audiospectrumpro.ui.QuietButton
import com.croscor.audiospectrumpro.ui.R
import com.croscor.audiospectrumpro.ui.Readout
import com.croscor.audiospectrumpro.ui.RowButton
import com.croscor.audiospectrumpro.ui.RowGroup
import com.croscor.audiospectrumpro.ui.Segments
import com.croscor.audiospectrumpro.ui.SharePicture
import com.croscor.audiospectrumpro.ui.Space
import com.croscor.audiospectrumpro.ui.SquareToggle
import com.croscor.audiospectrumpro.ui.StepButtons
import com.croscor.audiospectrumpro.ui.Theme
import com.croscor.audiospectrumpro.ui.Tone
import com.croscor.audiospectrumpro.ui.Type
import com.croscor.audiospectrumpro.ui.ValueTile
import com.croscor.audiospectrumpro.ui.textOf
import java.util.Date
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config

/** All shared components on one sheet, and the behaviour of those that have some. */
@Config(qualifiers = "w411dp-h1560dp-420dpi")
class ComponentsTest : PictureTest() {
    @Composable
    private fun Everything() {
        val fmt = LocalFmt.current
        val palette = LocalPalette.current
        Column(Modifier.verticalScroll(rememberScrollState()).padding(Space.edge), Arrangement.spacedBy(Space.m)) {
            Row(horizontalArrangement = Arrangement.spacedBy(Space.l), verticalAlignment = Alignment.Bottom) {
                Readout(fmt.number(86.4, 1), unit = textOf(R.string.app_unit_d_b), size = 96.dp)
                Readout(fmt.number(1.25, 2), unit = textOf(R.string.app_unit_k_hz), color = palette.hue(1_250.0))
            }
            Panel {
                Row(horizontalArrangement = Arrangement.spacedBy(Space.m)) {
                    ValueTile(textOf(R.string.levels_minimum), fmt.number(41.2, 1), Modifier.weight(1f))
                    ValueTile(textOf(R.string.levels_average), fmt.number(-12.3, 1), Modifier.weight(1f), unit = textOf(R.string.app_unit_d_b))
                    ValueTile(textOf(R.string.levels_maximum), "–", Modifier.weight(1f), color = palette.bad)
                }
                Notice(textOf(R.string.levels_estimate))
                Notice(textOf(R.string.levels_clipping), tone = Tone.WARNING)
                Notice(textOf(R.string.room_overloaded), tone = Tone.BAD)
            }
            Segments("mode", 0, listOf(0, 1, 2), { textOf(listOf(R.string.spectrum_mode_spectrum, R.string.spectrum_mode_bars, R.string.spectrum_mode_scope)[it]) }) {}
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s), verticalArrangement = Arrangement.spacedBy(Space.s)) {
                QuietButton(textOf(R.string.spectrum_freeze), {}, icon = R.drawable.ic_pause_fill)
                QuietButton(textOf(R.string.spectrum_hold), {}, isOn = true, isMarked = true)
                QuietButton(R.drawable.ic_sliders_horizontal, "options", {})
                QuietButton(R.drawable.ic_trash, "delete", {}, isEnabled = false)
            }
            PrimaryButton(textOf(R.string.room_measure), {})
            PrimaryButton(textOf(R.string.generator_play), {}, isEnabled = false, icon = R.drawable.ic_play_fill)
            Panel(spacing = Space.xs) {
                Heading(textOf(R.string.generator_level))
                Fader("level", "", -20.0, -60.0..0.0) {}
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AppText("A4 = ${fmt.hz(440.0)}", Modifier.weight(1f))
                    StepButtons("A4", "", canDecrease = false) {}
                }
                SquareToggle(textOf(R.string.generator_sweep_repeat), true) {}
                SquareToggle(textOf(R.string.app_statistics), false) {}
            }
            RowGroup(note = textOf(R.string.app_theme_stage_note)) {
                RowButton(textOf(R.string.app_language), {}, value = "Deutsch", icon = R.drawable.ic_caret_right)
                RowButton(textOf(R.string.app_theme_dark), {}, isChosen = true)
            }
            LiveCanvas(Modifier.fillMaxWidth().height(56.dp).background(palette.surface)) { drawRect(palette.spectrum) }
            AppText(textOf(R.string.app_mic_ask_title), style = Type.largeTitle)
            AppText(textOf(R.string.app_mic_ask_text), color = palette.secondary)
        }
    }

    private fun sheet(name: String, theme: Theme) { show(theme) { Everything() }; settle(200); shoot(name) }

    @Test fun dark() = sheet("components", Theme.DARK)
    @Test fun light() = sheet("components-light", Theme.LIGHT)
    @Test fun stage() = sheet("components-stage", Theme.STAGE)
    @Test @Config(qualifiers = "ar-w411dp-h1560dp-420dpi") fun arabic() = sheet("components-arabic", Theme.DARK)
    @Test @Config(fontScale = 1.6f, qualifiers = "de-w411dp-h1900dp-420dpi") fun largeText() = sheet("components-large-text", Theme.LIGHT)

    @Test @Config(qualifiers = "w600dp-h400dp-320dpi") fun sharedPicture() {
        show { SharePicture("Room", Date(0)) { Panel { Readout("0.62", unit = "s", size = 96.dp) } } }
        settle(100)
        shoot("shared-picture")
    }

    @Test fun help() {
        show { HelpSheet(textOf(R.string.generator_title), listOf(
            HelpTopic(R.drawable.ic_speaker_high, textOf(R.string.generator_help_level_title), textOf(R.string.generator_help_level_text)),
            HelpTopic(R.drawable.ic_waveform, textOf(R.string.generator_help_noise_title), textOf(R.string.generator_help_noise_text)),
        )) {} }
        settle()
        shoot("help")
    }

    @Test fun menu() {
        var chosen = "Standard"
        show {
            Column(Modifier.padding(Space.edge)) {
                ChoiceMenu(chosen, listOf("Standard", "Drop D", "Open G"), { it }, { chosen = it }) { open -> QuietButton("Tuning", open) }
            }
        }
        settle(100)
        compose.onNodeWithText("Tuning").performClick()
        settle()
        shoot("menu")
        compose.onNodeWithText("Drop D").performClick()
        assertEquals("Drop D", chosen)
    }

    @Test fun theNumberDialogTakesOnlyWhatIsAllowed() {
        var set = 0.0
        show { NumberDialog("Frequency", "440", 20.0..20_000.0, "Set", {}, note = "From 20 to 20000 Hz", unit = "Hz") { set = it } }
        settle(300)
        shoot("number-dialog")
        compose.onNodeWithContentDescription("Frequency").performTextReplacement("5")
        settle(100)
        compose.onNodeWithText("Set").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Frequency").performTextReplacement("82,4")
        settle(100)
        compose.onNodeWithText("Set").assertIsEnabled().performClick()
        assertEquals(82.4, set, 0.0)
    }

    @Test fun deleteQuestion() {
        show { AppDialog("Main hall", "Delete", {}, {}, isHarmful = true) }
        settle(300)
        shoot("delete-dialog")
    }

    @Test fun theFaderFollowsTheWayOfTheFingerAndNeverJumps() {
        var value by mutableStateOf(-20.0)
        show { Fader("level", "", value, -60.0..0.0) { value = it } }
        settle(100)
        val fader = compose.onNodeWithContentDescription("level")
        fader.performTouchInput { down(centerLeft); up() }
        settle(100)
        assertEquals("a touch changes nothing", -20.0, value, 0.0)
        fader.performTouchInput {
            down(centerLeft)
            repeat(10) { moveBy(androidx.compose.ui.geometry.Offset(width / 40f, 0f)) }
            up()
        }
        settle(100)
        assertTrue("a quarter of the way: $value", value in -8.0..-4.5)
        fader.performSemanticsAction(SemanticsActions.SetProgress) { it(-30f) }
        assertEquals(-30.0, value, 0.001)
    }

    @Test fun stepButtonsStepOnceAndRepeatWhileHeld() {
        var value by mutableStateOf(0)
        show { StepButtons("A4", "") { value += it } }
        settle(100)
        val plus = compose.onNodeWithContentDescription("A4 +")
        plus.performTouchInput { down(center); up() }
        settle(100)
        assertEquals(1, value)
        plus.performTouchInput { down(center) }
        settle(1_000)
        plus.performTouchInput { up() }
        settle(200)
        assertTrue("$value", value in 5..9)
        plus.performSemanticsAction(SemanticsActions.OnClick) { it() }
        assertTrue(value in 6..10)
    }

    @Test fun aHeldStepButtonStopsAtTheEndOfTheRange() {
        var value by mutableStateOf(0)
        show { StepButtons("A4", "", canIncrease = value < 3) { value += it } }
        settle(100)
        compose.onNodeWithContentDescription("A4 +").performTouchInput { down(center) }
        settle(2_000)
        assertEquals(3, value)
    }
}
