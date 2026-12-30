package com.croscor.audiospectrumpro.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** A symbol of the Phosphor set from `R.drawable`. [description] null = it only decorates what a text beside it says. */
@Composable
fun AppIcon(@DrawableRes id: Int, description: String?, modifier: Modifier = Modifier, size: Dp = 24.dp, tint: Color = LocalPalette.current.ink) {
    Image(painterResource(id), description, modifier.size(size), colorFilter = ColorFilter.tint(tint))
}

/** The one main action of a screen. */
@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, isEnabled: Boolean = true, @DrawableRes icon: Int? = null) {
    val palette = LocalPalette.current
    val color = if (isEnabled) palette.onAccent else palette.tertiary
    Row(
        modifier.fillMaxWidth().clip(Space.block).background(if (isEnabled) palette.accent else palette.raised)
            .clickable(isEnabled, role = Role.Button, onClick = onClick)
            .defaultMinSize(minHeight = 52.dp).padding(horizontal = Space.l, vertical = Space.s),
        Arrangement.spacedBy(Space.s, Alignment.CenterHorizontally), Alignment.CenterVertically,
    ) {
        if (icon != null) AppIcon(icon, null, size = 20.dp, tint = color)
        AppText(text, style = Type.headline, color = color, align = TextAlign.Center)
    }
}

/**
 * Everything else that can be pressed: a dark key that lights up while it [isOn].
 * [isMarked] adds a check mark, for a choice that nothing else on the button tells.
 */
@Composable
fun QuietButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isOn: Boolean? = null,
    isMarked: Boolean = false,
    isEnabled: Boolean = true,
    @DrawableRes icon: Int? = null,
) = QuietKey(onClick, modifier, isOn, isMarked, isEnabled, PaddingValues(horizontal = 14.dp)) { color ->
    if (icon != null) AppIcon(icon, null, size = 18.dp, tint = color)
    AppText(text, Modifier.weight(1f, fill = false), Type.subheadline.medium(), color, TextAlign.Center, maxLines = 1, shrinkTo = 0.75f)
}

/** The same key with a symbol only. [description] is what TalkBack says. */
@Composable
fun QuietButton(
    @DrawableRes icon: Int,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isOn: Boolean? = null,
    isEnabled: Boolean = true,
) = QuietKey(onClick, modifier.semantics { contentDescription = description }, isOn, false, isEnabled, PaddingValues(horizontal = 12.dp)) { color ->
    AppIcon(icon, null, size = 22.dp, tint = color)
}

/** The key itself, for a content that is neither a word nor a symbol. [content] gets the colour to write with. */
@Composable
fun QuietKey(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isOn: Boolean? = null,
    isMarked: Boolean = false,
    isEnabled: Boolean = true,
    padding: PaddingValues = PaddingValues(horizontal = 14.dp),
    content: @Composable RowScope.(Color) -> Unit,
) {
    val palette = LocalPalette.current
    val isLit = isOn == true
    val color = if (!isEnabled) palette.tertiary else if (isLit) palette.onAccent else palette.ink
    Box(
        modifier.clip(Space.block).background(if (isLit) palette.accent else palette.raised)
            .clickable(isEnabled, role = Role.Button, onClick = onClick)
            .semantics { if (isOn != null) selected = isOn }
            .defaultMinSize(Space.touch, Space.touch),
        Alignment.Center,
    ) {
        // An end to the width: in a row that scrolls there is none, and a text with a weight would get nothing.
        Row(Modifier.widthIn(max = 600.dp).padding(padding), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) { content(color) }
        if (isLit && isMarked) AppIcon(R.drawable.ic_check, null, Modifier.align(Alignment.TopEnd).padding(4.dp), 11.dp, color)
    }
}

/** A symbol in the title bar of a screen, without a ground of its own. */
@Composable
fun BarButton(@DrawableRes icon: Int, description: String, onClick: () -> Unit, modifier: Modifier = Modifier, isEnabled: Boolean = true) {
    val palette = LocalPalette.current
    Box(modifier.size(Space.touch).clip(Space.block).clickable(isEnabled, role = Role.Button, onClick = onClick), Alignment.Center) {
        AppIcon(icon, description, tint = if (isEnabled) palette.ink else palette.tertiary)
    }
}
