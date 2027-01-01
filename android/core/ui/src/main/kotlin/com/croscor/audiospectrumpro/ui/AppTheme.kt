package com.croscor.audiospectrumpro.ui

import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.coroutines.launch

/** True = the person asked the phone for less motion: nothing grows, glides or breathes; measured values still move. */
val LocalReducedMotion = staticCompositionLocalOf { false }

/** Gives everything below it the colours, number formats and answers of the app. Around the shell, and in tests around a screen. */
@Composable
fun AppTheme(theme: Theme = Theme.SYSTEM, haptics: Haptics? = null, reducedMotion: Boolean = false, content: @Composable () -> Unit) {
    val palette = Palette.of(theme, isSystemInDarkTheme())
    val configuration = LocalConfiguration.current
    val resources = LocalResources.current
    val fmt = remember(configuration.locales) { Fmt(resources) }
    val answers = haptics ?: remember { Haptics() }
    val view = LocalView.current
    DisposableEffect(answers, view) {
        answers.view = view
        onDispose { if (answers.view === view) answers.view = null }
    }
    // Menus, sheets and the text field come from Material; this dresses them in the colours of the app.
    val base = if (palette.isDark) darkColorScheme() else lightColorScheme()
    MaterialTheme(
        colorScheme = base.copy(
            primary = palette.accent, onPrimary = palette.onAccent, background = palette.background, onBackground = palette.ink,
            surface = palette.background, onSurface = palette.ink, onSurfaceVariant = palette.secondary,
            surfaceContainer = palette.raised, surfaceContainerLow = palette.background, surfaceContainerHigh = palette.surface,
            surfaceContainerHighest = palette.raised, outline = palette.tertiary, error = palette.bad,
        ),
        shapes = Shapes(Space.inner, Space.block, Space.block, Space.block, Space.block),
    ) {
        CompositionLocalProvider(
            LocalPalette provides palette,
            LocalFmt provides fmt,
            LocalLayoutDirection provides if (fmt.locale.isRightToLeft) LayoutDirection.Rtl else LayoutDirection.Ltr,
            LocalHaptics provides answers,
            LocalReducedMotion provides reducedMotion,
            LocalIndication provides PressIndication(palette),
            LocalTextSelectionColors provides TextSelectionColors(palette.accent, palette.accent.copy(alpha = 0.3f)),
            content = content,
        )
    }
}

/** What is pressed steps back a little; what has the focus of a keyboard steps forward. No ripple. */
private data class PressIndication(private val palette: Palette) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = Node(interactionSource, palette)

    private class Node(private val interactions: InteractionSource, private val palette: Palette) : Modifier.Node(), DrawModifierNode {
        private var presses by mutableStateOf(0)
        private var isFocused by mutableStateOf(false)

        override fun onAttach() {
            coroutineScope.launch {
                interactions.interactions.collect {
                    when (it) {
                        is PressInteraction.Press -> presses++
                        is PressInteraction.Release, is PressInteraction.Cancel -> presses--
                        is FocusInteraction.Focus -> isFocused = true
                        is FocusInteraction.Unfocus -> isFocused = false
                    }
                }
            }
        }

        override fun ContentDrawScope.draw() {
            drawContent()
            if (presses > 0) drawRect(palette.background, alpha = 0.3f)
            if (isFocused) drawRect(palette.ink, alpha = 0.18f)
        }
    }
}
