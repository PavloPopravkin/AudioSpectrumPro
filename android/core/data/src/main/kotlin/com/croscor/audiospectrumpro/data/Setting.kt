package com.croscor.audiospectrumpro.data

import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import kotlin.enums.enumEntries

/**
 * One stored choice. It is a Compose state, so a screen that reads it follows every change:
 *
 *     var isSlow by env.settings.spectrumSlow
 *
 * Reading costs nothing: the file is read once, when the app starts. A number outside of its range becomes the nearest
 * one inside.
 */
class Setting<T> internal constructor(stored: T, private val fitted: (T) -> T = { it }, private val save: (T) -> Unit) : MutableState<T> {
    private val state = mutableStateOf(stored)

    override var value: T
        get() = state.value
        set(wanted) {
            val new = fitted(wanted)
            if (new == state.value) return
            state.value = new
            save(new)
        }

    override fun component1() = value
    override fun component2(): (T) -> Unit = { value = it }
}

/**
 * The same choice as an enum of the screen that owns it: `var mode by env.settings.spectrumMode.choice<SpectrumMode>()`.
 * Stored is the name of the case in small letters. What no case has any more reads as the first one.
 */
inline fun <reified E : Enum<E>> Setting<String>.choice(): MutableState<E> = Choice(this, enumEntries<E>())

@PublishedApi
internal class Choice<E : Enum<E>>(private val setting: Setting<String>, private val cases: List<E>) : MutableState<E> {
    override var value: E
        get() = cases.firstOrNull { it.name.equals(setting.value, ignoreCase = true) } ?: cases.first()
        set(new) { setting.value = new.name.lowercase() }

    override fun component1() = value
    override fun component2(): (E) -> Unit = { value = it }
}
