package com.croscor.audiospectrumpro.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

/**
 * Everything the app remembers between two starts, under the keys and with the defaults of the iPhone app.
 * What belongs to one result only (a saved room) is not here: its screen keeps its own file.
 */
class Settings(context: Context) {
    private val store = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    /** A file of its own, because it must not travel to another phone in a backup: the offsets belong to this microphone. */
    private val device = context.getSharedPreferences("device", Context.MODE_PRIVATE)

    /** Empty = the language of the phone. */
    val language = text("app_language", "")
    val theme = text("app_color_scheme", "system")
    val lastSection = text("last_section", "spectrum")
    val isOptedOut = flag("analytics_opt_out", false)

    /** Concert pitch in Hz, shared by the tuner, the note names on the spectrum and the generator. */
    val a4 = number("tuner_reference_a4", 440.0, 400.0..480.0)
    val tunerInstrument = text("tuner_instrument", "chromatic")
    val tunerTuning = whole("tuner_tuning_index", 0)
    val tunerCapo = whole("tuner_capo", 0, 0..9)
    val tunerNoiseGate = number("tuner_noise_gate", -60.0, -70.0..-20.0)

    val spectrumMode = text("spectrum_mode", "spectrum")
    val spectrumSlow = flag("spectrum_slow", false)
    val spectrumHold = flag("spectrum_hold", false)
    val spectrumTilt = flag("spectrum_tilt", false)
    val spectrumGain = number("spectrum_gain", 0.0)
    val spectrumRange = text("spectrum_range", "automatic")

    /** Seconds per screen. 0 = automatic. */
    val scopeTime = number("spectrum_scope_time", 0.0)

    /** Enlargement of the wave. 0 = automatic. */
    val scopeHeight = number("spectrum_scope_height", 0.0)

    /** level, loudness or file. The shell reads it too: a file needs no microphone. */
    val levelsMode = text("levels_mode", "level")
    val levelsSpeed = text("levels_speed", "fast")
    val levelsWeighting = text("levels_weighting", "a")

    /** LUFS of the chosen target. */
    val levelsTarget = whole("levels_target", -14)

    /** JSON of the levels screen. */
    val levelsCalibrations = text("levels_calibrations", "", device)

    val roomUse = text("room_use", "speech")
    val roomLength = number("room_length", 12.0)
    val roomWidth = number("room_width", 8.0)
    val roomHeight = number("room_height", 3.5)

    val generatorKind = text("generator_kind", "tone")
    val generatorShape = text("generator_shape", "sine")
    val generatorOutput = text("generator_output", "both")
    val generatorFrequency = number("generator_frequency", 1_000.0, 20.0..20_000.0)
    val sweepLow = number("generator_sweep_low", 20.0, 20.0..20_000.0)
    val sweepHigh = number("generator_sweep_high", 20_000.0, 20.0..20_000.0)
    val sweepDuration = number("generator_sweep_duration", 10.0, 1.0..60.0)
    val sweepRepeats = flag("generator_sweep_repeats", true)

    val goodMoments = whole("review_good_moments", 0)
    val reviewAskedVersion = text("review_asked_version", "")

    /** Whether the system question about the microphone has been shown. Android itself does not tell. */
    val hasAskedForMicrophone = flag("microphone_asked", false, device)

    private fun text(key: String, default: String, file: SharedPreferences = store) =
        Setting(file.getString(key, null) ?: default) { new -> file.edit { putString(key, new) } }

    private fun flag(key: String, default: Boolean, file: SharedPreferences = store) =
        Setting(file.getBoolean(key, default)) { new -> file.edit { putBoolean(key, new) } }

    private fun whole(key: String, default: Int, range: IntRange = Int.MIN_VALUE..Int.MAX_VALUE) =
        Setting(store.getInt(key, default).coerceIn(range), { it.coerceIn(range) }) { new -> store.edit { putInt(key, new) } }

    /** Preferences have no Double: the text keeps every digit. */
    private fun number(key: String, default: Double, range: ClosedRange<Double> = -Double.MAX_VALUE..Double.MAX_VALUE): Setting<Double> {
        val stored = store.getString(key, null)?.toDoubleOrNull()?.takeIf { it.isFinite() } ?: default
        return Setting(stored.coerceIn(range), { it.coerceIn(range) }) { new -> store.edit { putString(key, new.toString()) } }
    }
}
