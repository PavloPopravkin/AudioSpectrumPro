@file:OptIn(ExperimentalMaterial3Api::class)

package com.croscor.audiospectrumpro.ui

import android.os.Build
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusTarget
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import kotlinx.coroutines.launch

/**
 * Something that comes up from below over a screen: a title, a way to close it, and [content] in a scrolling column.
 * Show it while a state of yours is true and set that to false in [onClose]. [start] stands before the title, for a way back.
 * With [canCancel] the way out says "Cancel": the content has a button of its own that keeps the work. It calls [LocalCloseSheet].
 */
@Composable
fun AppSheet(
    title: String,
    onClose: () -> Unit,
    isFullHeight: Boolean = false,
    canCancel: Boolean = false,
    start: (@Composable () -> Unit)? = null,
    end: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    // The state with named stops: the older one drops the stop at half the height as soon as the content gets lower, and crashes
    // when that happens while the sheet still moves there.
    val state = rememberBottomSheetState(SheetValue.Hidden, if (isFullHeight) setOf(SheetValue.Hidden, SheetValue.Expanded) else SheetValue.entries.toSet())
    val scope = rememberCoroutineScope()
    val palette = LocalPalette.current
    // Slides down first, then the caller forgets it.
    val close: () -> Unit = { scope.launch { state.hide() }.invokeOnCompletion { onClose() } }
    ModalBottomSheet(
        onDismissRequest = onClose, sheetState = state, sheetMaxWidth = 640.dp, shape = Space.block,
        containerColor = palette.background, contentColor = palette.ink, tonalElevation = 0.dp, dragHandle = null,
        // By itself the sheet takes the red words of the stage for dark ones, as on a light ground, and draws the signs of the system black on black.
        properties = ModalBottomSheetProperties(isAppearanceLightStatusBars = !palette.isDark, isAppearanceLightNavigationBars = !palette.isDark),
    ) {
        GroundUnderSystemButtons()
        // At half the height the keyboard would cover the field that is written in.
        val keyboard = WindowInsets.ime
        val density = LocalDensity.current
        LaunchedEffect(state, density) {
            snapshotFlow { keyboard.getBottom(density) > 0 }.collect { isTyping -> if (isTyping) launch { state.expand() } }
        }
        // Before Android 9 a new window gives the focus to the first place that takes it: a text field, and the keyboard opens.
        Box(if (Build.VERSION.SDK_INT < 28) Modifier.focusTarget() else Modifier) {
            TitleBar(start = start, end = { end?.invoke(); TextAction(textOf(if (canCancel) R.string.app_cancel else R.string.app_done), isMain = !canCancel, onClick = close) }) { ScreenTitle(title) }
        }
        CompositionLocalProvider(LocalCloseSheet provides close) {
            Column(
                (if (isFullHeight) Modifier.weight(1f) else Modifier.weight(1f, fill = false)).fillMaxWidth()
                    .verticalScroll(rememberScrollState()).padding(horizontal = Space.edge).padding(top = Space.s, bottom = Space.xl),
                Arrangement.spacedBy(Space.l), content = content,
            )
        }
    }
}

/** A sheet at half its height runs on below the edge of the screen, so its text would show through the system buttons. */
@Suppress("DEPRECATION") // Android 15 ignores the colour, and the contrast below does the same work from Android 10 on.
@Composable
private fun GroundUnderSystemButtons() {
    val ground = LocalPalette.current.background.toArgb()
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window ?: return
    SideEffect {
        if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = true else window.navigationBarColor = ground
    }
}

/** Closes the [AppSheet] around, the way its own button does. */
val LocalCloseSheet = staticCompositionLocalOf<() -> Unit> { {} }

/** A word that acts, without a ground: "Done", "Cancel". */
@Composable
fun TextAction(text: String, modifier: Modifier = Modifier, isMain: Boolean = true, onClick: () -> Unit) {
    val palette = LocalPalette.current
    CappedText {
        Box(modifier.clickable(role = Role.Button, onClick = onClick).defaultMinSize(Space.touch, Space.touch).padding(horizontal = Space.m), Alignment.Center) {
            AppText(text, style = Type.body.copy(fontWeight = if (isMain) FontWeight.SemiBold else FontWeight.Normal),
                color = if (isMain) palette.accent else palette.secondary, maxLines = 1)
        }
    }
}

class HelpTopic(@DrawableRes val icon: Int, val title: String, val text: String)

/** The "?" of a screen: what the numbers mean and how to get good ones. */
@Composable
fun HelpButton(title: String, topics: List<HelpTopic>) {
    var isOpen by rememberSaveable { mutableStateOf(false) }
    BarButton(R.drawable.ic_question, textOf(R.string.app_help), { isOpen = true })
    if (isOpen) HelpSheet(title, topics) { isOpen = false }
}

@Composable
fun HelpSheet(title: String, topics: List<HelpTopic>, onClose: () -> Unit) = AppSheet(title, onClose) {
    val palette = LocalPalette.current
    for (topic in topics) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            AppIcon(topic.icon, null, tint = palette.accent)
            Column(Modifier.weight(1f), Arrangement.spacedBy(Space.xs)) {
                Heading(topic.title)
                AppText(topic.text, color = palette.secondary)
            }
        }
    }
}

/**
 * A choice among many that opens over the screen. [anchor] is the button; call its argument to open the menu.
 *
 *     ChoiceMenu(tuning, tunings, { it.title }, onSelect = { tuning = it }) { open -> QuietButton(tuning.title, open) }
 */
@Composable
fun <T> ChoiceMenu(selection: T?, choices: List<T>, name: @Composable (T) -> String, onSelect: (T) -> Unit, anchor: @Composable (open: () -> Unit) -> Unit) {
    val palette = LocalPalette.current
    val haptics = LocalHaptics.current
    var isOpen by remember { mutableStateOf(false) }
    Box {
        anchor { isOpen = true }
        DropdownMenu(isOpen, { isOpen = false }, containerColor = palette.raised, shape = Space.block, tonalElevation = 0.dp, shadowElevation = 0.dp) {
            for (choice in choices) {
                DropdownMenuItem(
                    // A long name takes two lines: they keep off the next choice.
                    text = { AppText(name(choice), Modifier.padding(vertical = Space.s)) },
                    trailingIcon = { if (choice == selection) AppIcon(R.drawable.ic_check, null, size = 18.dp) },
                    onClick = { isOpen = false; if (choice != selection) { haptics.tick(); onSelect(choice) } },
                    modifier = Modifier.semantics { this.selected = choice == selection },
                )
            }
        }
    }
}

/**
 * A question in the middle of the screen. [confirm] is the main answer; [isHarmful] writes it in the colour of trouble.
 * Without [hasChoice] it only tells something, and [confirm] is the one button.
 */
@Composable
fun AppDialog(
    title: String,
    confirm: String,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
    text: String? = null,
    isHarmful: Boolean = false,
    isEnabled: Boolean = true,
    hasChoice: Boolean = true,
    content: (@Composable ColumnScope.() -> Unit)? = null,
) = Dialog(onCancel, DialogProperties(usePlatformDefaultWidth = false)) {
    val palette = LocalPalette.current
    Column(
        Modifier.padding(Space.edge).widthIn(max = 420.dp).fillMaxWidth().background(palette.surface, Space.block).padding(Space.l).verticalScroll(rememberScrollState()),
        Arrangement.spacedBy(Space.m),
    ) {
        AppText(title, Modifier.semantics { heading() }, Type.headline)
        if (text != null) AppText(text, style = Type.subheadline, color = palette.secondary)
        content?.invoke(this)
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(Space.s)) {
            if (hasChoice) QuietButton(textOf(R.string.app_cancel), onCancel, Modifier.weight(1f))
            if (isHarmful) {
                Box(
                    Modifier.weight(1f).background(palette.bad, Space.block).clickable(role = Role.Button, onClick = onConfirm)
                        .defaultMinSize(minHeight = Space.touch).padding(horizontal = 14.dp), Alignment.Center,
                ) { AppText(confirm, style = Type.subheadline.semibold(), color = palette.background, maxLines = 1, shrinkTo = 0.75f) }
            } else {
                QuietButton(confirm, onConfirm, Modifier.weight(1f), isOn = if (isEnabled) true else null, isEnabled = isEnabled)
            }
        }
    }
}

/**
 * Asks for a number. [note] says what is allowed; the button works only while the number lies in [range].
 * [initial] is selected, so typing replaces it. [parse] reads what was typed, for a screen that knows more ways to write a number.
 */
@Composable
fun NumberDialog(
    title: String,
    initial: String,
    range: ClosedFloatingPointRange<Double>,
    confirm: String,
    onCancel: () -> Unit,
    note: String? = null,
    unit: String? = null,
    parse: (String) -> Double? = { Fmt.parse(it) },
    onSet: (Double) -> Unit,
) {
    val palette = LocalPalette.current
    val field = rememberTextFieldState(initial, TextRange(0, initial.length))
    val value = parse(field.text.toString())?.takeIf { it in range }
    val focus = remember { FocusRequester() }
    AppDialog(title, confirm, { value?.let(onSet) }, onCancel, note, isEnabled = value != null) {
        Instrument {
            Row(
                Modifier.fillMaxWidth().background(palette.raised, Space.block).padding(horizontal = 14.dp),
                Arrangement.spacedBy(Space.s), Alignment.CenterVertically,
            ) {
                BasicTextField(
                    field,
                    Modifier.weight(1f).defaultMinSize(minHeight = Space.touch).focusRequester(focus).padding(vertical = Space.m)
                        .semantics { contentDescription = title },
                    textStyle = Type.title3.copy(color = palette.ink, textAlign = TextAlign.Start),
                    keyboardOptions = KeyboardOptions(keyboardType = if (range.start < 0) KeyboardType.Text else KeyboardType.Decimal, imeAction = ImeAction.Done),
                    onKeyboardAction = { value?.let(onSet) }, lineLimits = TextFieldLineLimits.SingleLine, cursorBrush = SolidColor(palette.accent),
                )
                if (unit != null) AppText(unit, color = palette.secondary)
            }
        }
    }
    LaunchedEffect(focus) { focus.requestFocus() }
}
