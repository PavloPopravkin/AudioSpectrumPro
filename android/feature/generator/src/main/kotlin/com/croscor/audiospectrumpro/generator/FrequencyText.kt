package com.croscor.audiospectrumpro.generator

import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import com.croscor.audiospectrumpro.dsp.FrequencyScale
import com.croscor.audiospectrumpro.dsp.Pitch
import com.croscor.audiospectrumpro.ui.Fmt
import kotlin.math.log2
import kotlin.math.pow

/** The generator shows every hertz it can be set to: "82.4", "1250", "12500". */
internal fun Fmt.exactHz(hz: Double) = number(hz, if (hz < 100) 1 else 0)

/** With the note, by the concert pitch of the person. */
internal fun Fmt.spokenHz(hz: Double, unit: String, a4: Double) =
    join(exactHz(hz), unit) + (Pitch.of(hz, a4)?.let { ", ${it.label}" } ?: "")

/** A frequency for TalkBack, which moves it by a third of an octave: the range is counted in those. */
internal fun Modifier.adjustsFrequency(name: String, spoken: (Double) -> String, hz: () -> Double, onChange: (Double) -> Unit) = semantics {
    contentDescription = name
    stateDescription = spoken(hz())
    progressBarRangeInfo = ProgressBarRangeInfo((3 * log2(hz() / FrequencyScale.LOW)).toFloat(), 0f..THIRDS.toFloat(), THIRDS - 1)
    setProgress { thirds -> onChange(FrequencyScale.LOW * 2.0.pow(thirds / 3.0)); true }
}

private const val THIRDS = 30
