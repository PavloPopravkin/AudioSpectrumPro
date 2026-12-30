package com.croscor.audiospectrumpro.settings

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.croscor.audiospectrumpro.data.choice
import com.croscor.audiospectrumpro.ui.AppEnvironment
import com.croscor.audiospectrumpro.ui.AppIcon
import com.croscor.audiospectrumpro.ui.AppLanguage
import com.croscor.audiospectrumpro.ui.AppSheet
import com.croscor.audiospectrumpro.ui.AppText
import com.croscor.audiospectrumpro.ui.BarButton
import com.croscor.audiospectrumpro.ui.ChoiceMenu
import com.croscor.audiospectrumpro.ui.LocalFmt
import com.croscor.audiospectrumpro.ui.LocalPalette
import com.croscor.audiospectrumpro.ui.R
import com.croscor.audiospectrumpro.ui.RowButton
import com.croscor.audiospectrumpro.ui.RowGroup
import com.croscor.audiospectrumpro.ui.Space
import com.croscor.audiospectrumpro.ui.SquareToggle
import com.croscor.audiospectrumpro.ui.Theme
import com.croscor.audiospectrumpro.ui.Type
import com.croscor.audiospectrumpro.ui.textOf

private const val SITE = "https://audiospectrum.croscor.com"

/** The settings of the whole app, with the list of languages as a second page. */
@Composable
fun SettingsSheet(env: AppEnvironment, version: String, onClose: () -> Unit) {
    var isLanguageOpen by rememberSaveable { mutableStateOf(false) }
    val title = textOf(if (isLanguageOpen) R.string.app_language else R.string.app_settings)
    val back: (@Composable () -> Unit)? = if (!isLanguageOpen) null else {
        { BarButton(R.drawable.ic_arrow_left, textOf(R.string.app_settings), { isLanguageOpen = false }) }
    }
    AppSheet(title, onClose, isFullHeight = true, start = back) {
        BackHandler(isLanguageOpen) { isLanguageOpen = false }
        if (isLanguageOpen) LanguageList(env) else SettingsList(env, version) { isLanguageOpen = true }
    }
}

@Composable
private fun SettingsList(env: AppEnvironment, version: String, openLanguages: () -> Unit) {
    val context = LocalContext.current
    val language by env.settings.language
    var theme by env.settings.theme.choice<Theme>()
    var isOptedOut by env.settings.isOptedOut

    RowGroup(note = textOf(R.string.app_theme_stage_note)) {
        RowButton(textOf(R.string.app_language), openLanguages, icon = R.drawable.ic_caret_right,
            value = if (language.isEmpty()) textOf(R.string.app_language_system) else AppLanguage.name(language))
        ChoiceMenu(theme, Theme.entries, { nameOf(it) }, { theme = it }) { open ->
            RowButton(textOf(R.string.app_theme), open, value = nameOf(theme), icon = R.drawable.ic_caret_down)
        }
    }
    // A build without a server sends nothing: a switch for it would say the opposite.
    if (env.analytics.isOn) RowGroup(note = textOf(R.string.app_statistics_note)) {
        SquareToggle(textOf(R.string.app_statistics), !isOptedOut, Modifier.padding(horizontal = 16.dp)) { isOptedOut = !it }
    }
    RowGroup {
        RowButton(textOf(R.string.app_rate), { context.open("market://details?id=${context.packageName}") })
        RowButton(textOf(R.string.app_recommend), { env.share.sendText(context, SITE) })
        RowButton(textOf(R.string.app_support), { context.open("$SITE/support") })
        RowButton(textOf(R.string.app_privacy_policy), { context.open("$SITE/privacy") })
    }
    AppText("Audio Spectrum Pro $version", Modifier.fillMaxWidth(), Type.footnote, LocalPalette.current.secondary, TextAlign.Center)
}

/** A phone without a browser or a store has nothing that could open this. */
private fun Context.open(address: String) {
    try {
        startActivity(Intent(Intent.ACTION_VIEW, address.toUri()))
    } catch (_: ActivityNotFoundException) {
    }
}

@Composable
private fun nameOf(theme: Theme) = textOf(when (theme) {
    Theme.SYSTEM -> R.string.app_theme_system
    Theme.LIGHT -> R.string.app_theme_light
    Theme.DARK -> R.string.app_theme_dark
    Theme.STAGE -> R.string.app_theme_stage
})

@Composable
private fun LanguageList(env: AppEnvironment) {
    val context = LocalContext.current
    val locale = LocalFmt.current.locale
    val search = rememberTextFieldState()
    val chosen by env.settings.language
    // Found by its own name and by its name in the current language.
    val languages = remember(locale) { AppLanguage.available(context.resources).map { Triple(it, AppLanguage.name(it), AppLanguage.name(it, locale)) } }
    val choose = { code: String ->
        if (code != chosen) {
            env.analytics.event("language", mapOf("code" to code.ifEmpty { "system" }))
            AppLanguage.choose(env.settings, code)
        }
    }

    SearchField(search)
    val words = search.text.toString().trim()
    val found = languages.filter { (_, own, translated) -> own.contains(words, ignoreCase = true) || translated.contains(words, ignoreCase = true) }
    if (words.isEmpty() || found.isNotEmpty()) RowGroup {
        if (words.isEmpty()) RowButton(textOf(R.string.app_language_system), { choose("") }, isChosen = chosen.isEmpty())
        for ((code, own) in found) RowButton(own, { choose(code) }, isChosen = code == chosen)
    }
}

@Composable
private fun SearchField(text: TextFieldState) {
    val palette = LocalPalette.current
    val title = textOf(R.string.app_language)
    Row(
        Modifier.fillMaxWidth().background(palette.raised, Space.block).padding(horizontal = 14.dp),
        Arrangement.spacedBy(Space.m), Alignment.CenterVertically,
    ) {
        AppIcon(R.drawable.ic_magnifying_glass, null, size = 20.dp, tint = palette.secondary)
        BasicTextField(
            text,
            Modifier.weight(1f).semantics { contentDescription = title },
            textStyle = Type.body.copy(color = palette.ink), lineLimits = TextFieldLineLimits.SingleLine, cursorBrush = SolidColor(palette.accent),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            decorator = { field -> Box(Modifier.defaultMinSize(minHeight = Space.touch), Alignment.CenterStart) { field() } },
        )
    }
}
