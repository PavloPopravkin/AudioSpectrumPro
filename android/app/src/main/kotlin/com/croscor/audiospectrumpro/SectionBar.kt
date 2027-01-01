package com.croscor.audiospectrumpro

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.croscor.audiospectrumpro.ui.AppIcon
import com.croscor.audiospectrumpro.ui.AppText
import com.croscor.audiospectrumpro.ui.CappedText
import com.croscor.audiospectrumpro.ui.LocalHaptics
import com.croscor.audiospectrumpro.ui.LocalPalette
import com.croscor.audiospectrumpro.ui.R
import com.croscor.audiospectrumpro.ui.Section
import com.croscor.audiospectrumpro.ui.Space
import com.croscor.audiospectrumpro.ui.Type
import com.croscor.audiospectrumpro.ui.isCompactHeight
import com.croscor.audiospectrumpro.ui.medium
import com.croscor.audiospectrumpro.ui.semibold
import com.croscor.audiospectrumpro.ui.textOf

/** The five sections along the lower edge, from side to side. */
@Composable
fun SectionBar(section: Section, onSelect: (Section) -> Unit) {
    val palette = LocalPalette.current
    val haptics = LocalHaptics.current
    // A phone on its side has no height to give away: there the word stands beside the symbol.
    val isLow = isCompactHeight
    Box(Modifier.fillMaxWidth(), Alignment.Center) {
        Row(Modifier.widthIn(max = 640.dp).padding(Space.xs).selectableGroup(), Arrangement.spacedBy(2.dp)) {
            for (item in Section.entries) {
                val isChosen = item == section
                val color = if (isChosen) palette.ink else palette.secondary
                val tab = Modifier.weight(1f).height(if (isLow) 48.dp else 54.dp).clip(Space.block)
                    .background(if (isChosen) palette.raised else palette.surface)
                    .selectable(isChosen, role = Role.Tab) { if (!isChosen) { haptics.tick(); onSelect(item) } }
                    .padding(horizontal = Space.xs)
                val content: @Composable () -> Unit = {
                    AppIcon(item.icon, null, size = 22.dp, tint = color)
                    AppText(item.title, style = if (isChosen) Type.caption.semibold() else Type.caption.medium(), color = color,
                        align = TextAlign.Center, maxLines = 1, shrinkTo = 0.75f)
                }
                CappedText {
                    if (isLow) Row(tab, Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) { content() }
                    else Column(tab, Arrangement.spacedBy(3.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) { content() }
                }
            }
        }
    }
}

private val Section.icon get() = when (this) {
    Section.SPECTRUM -> R.drawable.ic_pulse
    Section.LEVELS -> R.drawable.ic_gauge
    Section.ROOM -> R.drawable.ic_bank
    Section.TUNER -> R.drawable.ic_guitar
    Section.GENERATOR -> R.drawable.ic_waveform
}

private val Section.title @Composable get() = textOf(when (this) {
    Section.SPECTRUM -> R.string.app_tab_spectrum
    Section.LEVELS -> R.string.app_tab_levels
    Section.ROOM -> R.string.app_tab_room
    Section.TUNER -> R.string.app_tab_tuner
    Section.GENERATOR -> R.string.app_tab_generator
})
