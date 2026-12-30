package com.croscor.audiospectrumpro.ui

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.croscor.audiospectrumpro.dsp.FrequencyScale

/** The look the person chose in the settings. */
enum class Theme {
    SYSTEM, LIGHT, DARK,
    /** Deep red on black for a dark venue: keeps night vision and does not light up the face. */
    STAGE,
}

/**
 * Every colour in the app.
 *
 * One rule carries the design: **colour means frequency**. Low is copper, the middle is bone, high is steel: a sound at
 * 160 Hz is the same copper in the spectrum, in the advice, in the room result and on the generator dial, see [hue].
 * Everything that is not sound is graphite. The accent has no colour at all: what is pressed or switched on is light.
 */
@Immutable
class Palette internal constructor(
    val isDark: Boolean,
    val background: Color,
    /** Grouped content on the background. */
    val surface: Color,
    /** Controls and selected things on a surface. */
    val raised: Color,
    /** The ground of a switch and the choice on it. */
    val strip: Color,
    val chosen: Color,
    val ink: Color,
    val secondary: Color,
    val tertiary: Color,
    val grid: Color,
    val accent: Color,
    /** Text on top of [accent]. */
    val onAccent: Color,
    val good: Color,
    val warning: Color,
    val bad: Color,
    /** Dark enough for text and thin lines on [background]. */
    private val ramp: List<Color>,
    /** For large areas, where a dark ramp would look muddy. From 20 Hz to 20 kHz. */
    val fill: List<Color>,
) {
    /** The colour of a frequency, from copper at 20 Hz to steel at 20 kHz. */
    fun hue(hz: Double): Color {
        val place = FrequencyScale.position(hz).coerceIn(0.0, 1.0) * (ramp.size - 1)
        val index = place.toInt().coerceAtMost(ramp.size - 2)
        val a = ramp[index]
        val b = ramp[index + 1]
        val t = (place - index).toFloat()
        // By hand and not with `lerp`, which goes through another colour space and gives other tones than the iPhone.
        return Color(a.red + (b.red - a.red) * t, a.green + (b.green - a.green) * t, a.blue + (b.blue - a.blue) * t)
    }

    /** For a filled area under a frequency axis that takes the whole width. */
    val spectrum: Brush = Brush.horizontalGradient(fill)

    companion object {
        private val metal = colors(0xCF8D65, 0xD39E79, 0xD6AD8D, 0xD5B9A0, 0xD0C1B2, 0xAFC7DB, 0xA1C4E0, 0x91BCE0, 0x7EB1DD, 0x6AA4D7)
        private val ember = colors(0xC23A2C, 0xCC4031, 0xD64736, 0xE04F3D, 0xEA5845, 0xF4614E, 0xFA6B58, 0xFF7664, 0xFF8472, 0xFF9484)

        val dark = Palette(
            isDark = true,
            background = color(0x111214), surface = color(0x1B1D20), raised = color(0x2A2C31),
            strip = color(0x1B1D20), chosen = color(0x34373D),
            ink = color(0xF3F3F1), secondary = color(0xADAEB3), tertiary = color(0x8B8C92),
            grid = color(0xF3F3F1).copy(alpha = 0.10f),
            accent = color(0xF3F3F1), onAccent = color(0x111214),
            good = color(0x7CC08C), warning = color(0xE3A63B), bad = color(0xE8695F),
            ramp = metal, fill = metal,
        )

        val light = Palette(
            isDark = false,
            background = color(0xF3F4F6), surface = color(0xFFFFFF), raised = color(0xE4E6EA),
            strip = color(0xE4E6EA), chosen = color(0xFFFFFF),
            ink = color(0x16171A), secondary = color(0x55575E), tertiary = color(0x6B6D75),
            grid = color(0x16171A).copy(alpha = 0.10f),
            accent = color(0x16171A), onAccent = color(0xFFFFFF),
            good = color(0x2F7A45), warning = color(0x8F6400), bad = color(0xB83A35),
            ramp = colors(0x8E522A, 0x875633, 0x7F5A3C, 0x775E47, 0x6E6153, 0x4F6679, 0x466782, 0x3D688A, 0x336892, 0x29689A),
            fill = colors(0xBC7549, 0xB37B52, 0xAA7F5D, 0xA08369, 0x958677, 0x738DA2, 0x688EAC, 0x5E8FB6, 0x548FC0, 0x4A8FC9),
        )

        val stage = Palette(
            isDark = true,
            background = color(0x0D0304), surface = color(0x1C0708), raised = color(0x331011),
            strip = color(0x1C0708), chosen = color(0x3D1415),
            ink = color(0xFF6A57), secondary = color(0xE65745), tertiary = color(0xC94D3E),
            grid = color(0xFF6A57).copy(alpha = 0.14f),
            accent = color(0xFF6A57), onAccent = color(0x1C0708),
            good = color(0xFF8A78), warning = color(0xE65745), bad = color(0xFFB0A3),
            ramp = ember, fill = ember,
        )

        fun of(theme: Theme, isSystemDark: Boolean) = when (theme) {
            Theme.STAGE -> stage
            Theme.LIGHT -> light
            Theme.DARK -> dark
            Theme.SYSTEM -> if (isSystemDark) dark else light
        }

        private fun color(rgb: Int) = Color(0xFF000000.toInt() or rgb)
        private fun colors(vararg rgb: Int) = rgb.map(::color)
    }
}

val LocalPalette = staticCompositionLocalOf { Palette.dark }
