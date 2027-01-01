package com.croscor.audiospectrumpro.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/** Lines that belong together on one surface, with an explanation underneath. */
@Composable
fun RowGroup(modifier: Modifier = Modifier, note: String? = null, content: @Composable ColumnScope.() -> Unit) {
    val palette = LocalPalette.current
    Column(modifier.fillMaxWidth(), Arrangement.spacedBy(Space.s)) {
        Column(Modifier.fillMaxWidth().background(palette.surface, Space.block).padding(vertical = Space.xs), content = content)
        if (note != null) AppText(note, Modifier.padding(horizontal = 16.dp), Type.footnote, palette.secondary)
    }
}

/** One line that can be pressed: a name, the present value, and a symbol that says where it leads. */
@Composable
fun RowButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, value: String? = null, isChosen: Boolean? = null, @DrawableRes icon: Int? = null) {
    val palette = LocalPalette.current
    Row(
        modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick)
            .semantics { if (isChosen != null) selected = isChosen }
            .defaultMinSize(minHeight = 52.dp).padding(horizontal = 16.dp, vertical = Space.s),
        Arrangement.spacedBy(Space.m), Alignment.CenterVertically,
    ) {
        AppText(text, Modifier.weight(1f))
        if (value != null) AppText(value, Modifier.widthIn(max = 180.dp), color = palette.secondary, align = TextAlign.End)
        if (isChosen == true) AppIcon(R.drawable.ic_check, null, size = 20.dp)
        if (icon != null) AppIcon(icon, null, size = 18.dp, tint = palette.tertiary)
    }
}
