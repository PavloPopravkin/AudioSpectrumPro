package com.croscor.audiospectrumpro.room

import android.app.LocaleManager
import android.content.Context
import android.content.res.Resources
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.croscor.audiospectrumpro.data.Settings
import com.croscor.audiospectrumpro.data.choice
import com.croscor.audiospectrumpro.ui.AppSheet
import com.croscor.audiospectrumpro.ui.AppText
import com.croscor.audiospectrumpro.ui.Fmt
import com.croscor.audiospectrumpro.ui.LocalFmt
import com.croscor.audiospectrumpro.ui.LocalPalette
import com.croscor.audiospectrumpro.ui.Notice
import com.croscor.audiospectrumpro.ui.R
import com.croscor.audiospectrumpro.ui.Readout
import com.croscor.audiospectrumpro.ui.Segments
import com.croscor.audiospectrumpro.ui.Space
import com.croscor.audiospectrumpro.ui.Type
import com.croscor.audiospectrumpro.ui.textOf
import java.util.Locale
import kotlin.math.max

private const val FOOT = 0.3048

/** Which reverberation time a room of this size should have, and how far the measured one is from it. */
@Composable
internal fun TargetSheet(settings: Settings, measured: Double?, usesFeet: Boolean = LocalContext.current.let { remember { phoneUsesFeet(it) } }, onClose: () -> Unit) = AppSheet(textOf(R.string.room_target), onClose) {
    val palette = LocalPalette.current
    var use by settings.roomUse.choice<RoomUse>()
    // Metres, whatever unit is shown.
    val volume = settings.roomLength.value * settings.roomWidth.value * settings.roomHeight.value
    val metres = if (usesFeet) FOOT else 1.0
    val unit = textOf(if (usesFeet) R.string.room_unit_foot else R.string.room_unit_metre)

    Segments(textOf(R.string.room_target_use), use, RoomUse.entries, { textOf(it.title) }) { use = it }
    val fields = listOf(R.string.room_length to settings.roomLength, R.string.room_width to settings.roomWidth, R.string.room_height to settings.roomHeight)
    if (LocalDensity.current.fontScale < 1.3f) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(Space.m)) { for ((title, size) in fields) SizeField(textOf(title), size, metres, unit, Modifier.weight(1f)) }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(Space.m)) { for ((title, size) in fields) SizeField(textOf(title), size, metres, unit) }
    }
    if (volume in use.volumes) Answer(use, volume, measured, metres, unit) else Outside(use, metres, unit)
    AppText(textOf(R.string.room_target_source), style = Type.footnote, color = palette.secondary)
}

@Composable
private fun SizeField(title: String, size: MutableState<Double>, metres: Double, unit: String, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    val fmt = LocalFmt.current
    val field = rememberTextFieldState(remember { fmt.number(size.value / metres, 1).let { if (Fmt.parse(it)?.rem(1) == 0.0) fmt.number(size.value / metres) else it } })
    LaunchedEffect(field) {
        var shown = field.text.toString()
        snapshotFlow { field.text.toString() }.collect { text ->
            // Only what the person changed: a rounded number must not replace the exact one.
            if (text == shown) return@collect
            shown = text
            Fmt.parse(text)?.let { size.value = max(0.0, it * metres) }
        }
    }
    Column(modifier, Arrangement.spacedBy(Space.xs)) {
        AppText(title, style = Type.footnote, color = palette.secondary, maxLines = 1, shrinkTo = 0.8f)
        Row(Modifier.fillMaxWidth().background(palette.surface, Space.block).padding(horizontal = Space.m), Arrangement.spacedBy(Space.xs), Alignment.CenterVertically) {
            BasicTextField(
                field, Modifier.weight(1f).semantics { contentDescription = title }.defaultMinSize(minHeight = Space.touch).padding(vertical = Space.m),
                textStyle = Type.body.copy(color = palette.ink, fontFeatureSettings = "tnum"), cursorBrush = SolidColor(palette.accent),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done), lineLimits = TextFieldLineLimits.SingleLine,
                decorator = inTheMiddle,
            )
            AppText(unit, color = palette.secondary)
        }
    }
}

@Composable
private fun Answer(use: RoomUse, volume: Double, measured: Double?, metres: Double, unit: String) {
    val palette = LocalPalette.current
    val fmt = LocalFmt.current
    val range = use.range(volume)
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(Space.s)) {
        Column {
            AppText(textOf(R.string.room_target_time), style = Type.footnote, color = palette.secondary)
            Readout(fmt.number(use.seconds(volume), 2), unit = textOf(R.string.app_unit_seconds), size = 44.dp)
        }
        AppText(textOf(R.string.room_target_range, fmt.seconds(range.start), fmt.seconds(range.endInclusive)), style = Type.subheadline, color = palette.secondary)
        if (measured == null) return@Column
        val area = fmt.number(Sabine.absorption(volume, measured, use.seconds(volume)) / (metres * metres))
        AppText(
            when {
                measured in range -> textOf(R.string.room_target_hit, fmt.seconds(measured))
                measured < range.start -> textOf(R.string.room_target_short, fmt.seconds(measured))
                else -> textOf(R.string.room_target_long, fmt.seconds(measured), fmt.join(area, "$unit²"))
            },
            Modifier.padding(top = Space.xs),
        )
    }
}

@Composable
private fun Outside(use: RoomUse, metres: Double, unit: String) {
    val fmt = LocalFmt.current
    fun text(volume: Double) = fmt.join(fmt.number(volume / (metres * metres * metres)), "$unit³")
    Notice(textOf(R.string.room_target_outside, text(use.volumes.start), text(use.volumes.endInclusive)))
}

private val RoomUse.title get() = when (this) {
    RoomUse.SPEECH -> R.string.room_use_speech
    RoomUse.LESSONS -> R.string.room_use_lessons
    RoomUse.MUSIC -> R.string.room_use_music
    RoomUse.LISTENING -> R.string.room_use_listening
}

/** By the region of the phone and not of the app: someone in Texas who reads the app in Spanish still measures in feet. */
private fun phoneUsesFeet(context: Context) = usesFeet(
    // Since Android 13 the language chosen for the app reaches the system resources of its process too.
    if (Build.VERSION.SDK_INT >= 33) context.getSystemService(LocaleManager::class.java).systemLocales[0]
    else Resources.getSystem().configuration.locales[0],
)

internal fun usesFeet(locale: Locale) = when (locale.getUnicodeLocaleType("ms")) {
    "ussystem" -> true
    "metric", "uksystem" -> false
    else -> locale.country in listOf("US", "LR")
}
