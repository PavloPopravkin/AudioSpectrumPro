package com.croscor.audiospectrumpro.ui

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import java.util.Locale

/**
 * A text of the app, with values written by [Fmt] in it: `textOf(R.string.spectrum_feedback, fmt.hz(1250.0))`.
 *
 * Use this and not `stringResource` with arguments, which writes `%d` in Arabic digits.
 */
@Composable
fun textOf(@StringRes id: Int, vararg values: Any): String = stringResource(id).filled(values)

/** The same outside of a composable. The context has to be the one of the screen: only that one knows the chosen language. */
fun Context.textOf(@StringRes id: Int, vararg values: Any): String = getString(id).filled(values)

private fun String.filled(values: Array<out Any>) = if (values.isEmpty()) this else String.format(Locale.ENGLISH, this, *values)
