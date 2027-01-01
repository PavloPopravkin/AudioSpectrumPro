# Working on the Android version

The app has five tools. Each one lives in its own module, and nobody who works on one tool needs to open the files of another. This page is the contract between the modules. What the app does and all numbers are in `SPEC.md`; where the specification and the Swift code differ, the code is right.

## Who owns what

| Module | What is in it |
|---|---|
| `:core:dsp` | Pure Kotlin, no Android. FFT, windows, `PowerSpectrum`, `Decibel`, `BiquadCascade`, `Pitch`, `FrequencyScale`, `SampleRing` and `RingReader`, `OutputSource`, `Fade`, `DemoSignal`, `LiveBox`. Test signals (`TestSound`, `TestTone`) are in its test fixtures. |
| `:core:audio` | `AudioHub`: the only microphone and the only output. `DeviceAudioHub` is the real one, `DemoAudioHub` the made-up one. `AnalysisLoop` and `WhileListening` run the work of a screen. |
| `:core:data` | `Settings` (everything the app remembers), `Analytics`, `ReviewCounter`. |
| `:core:ui` | Colours, type, spacing, all shared controls, number formats (`Fmt`), sharing, haptics, the language of the app, all texts and icons, `AppEnvironment`. |
| `:core:testing` | `PictureTest`, the base of tests that look at a screen. Tests only. |
| `:feature:spectrum`, `levels`, `room`, `tuner`, `generator` | One tool each: one public composable `XxxScreen(env: AppEnvironment)`. Everything else in the module is `internal` or `private`. |
| `:feature:settings` | The settings sheet. |
| `:app` | The activity, the tab bar, the question for the microphone, the welcome screen, the rules for all tabs. |

A feature depends on `:core:ui`, which brings the other core modules along, and never on another feature. Its tests get `:core:testing` and the test fixtures of `:core:dsp`. The root `build.gradle.kts` arranges this, so the build file of a feature stays two lines long.

If something is missing in a core module, make the smallest change there, in a commit of its own.

## What a screen gets

`AppEnvironment` lives as long as the app:

| Member | Use |
|---|---|
| `hub` | `ring`, `sampleRate`, `channels`, `phase`, `route`, `play(source, by)`, `stopPlaying()`, `playing` |
| `settings` | One `Setting` per stored value, with the keys of the iPhone app. It is a Compose state: `var gain by env.settings.spectrumGain`. For an enum: `var mode by env.settings.spectrumMode.choice<Mode>()` |
| `model { }` | Makes the model of the screen once and keeps it, also when the phone turns |
| `analytics` | `event(name, data)`. The names are in section 6 of `SPEC.md`. Never send a measured value or anything about a person |
| `share`, `ShareButton` | Shares a result as a picture, with a text and files such as CSV |
| `isReducedMotion`, `LocalReducedMotion` | The person wants less motion: change values at once |
| `goodMoment()` | Call when something just worked |
| `demoState` | The state a debug build was asked to open in |

What the shell does, so that a screen does not: it starts and stops the microphone, asks for the permission, keeps the screen on, stops everything in the background, and shows the button that stops the generator from another tab. A screen never calls `hub.start()` or `hub.stop()`.

## Rules

- **Threads.** The main thread owns `AudioHub` and all Compose states. The analysis runs in an `AnalysisLoop`. `hub.ring`, `hub.sampleRate` and `hub.channels` can be read from any thread.
- **Another microphone.** The sample rate and the channels can change while the app runs. `WhileListening` then calls `stop` and `start` again: read them in `start`, not when the model is made.
- **Right to left.** The interface turns around in Arabic, Hebrew and Urdu; charts, dials, meters, keyboards and steppers do not. Wrap them in `Instrument { }`. `LiveCanvas` does it already.
- **Look.** Use the parts of `:core:ui`: `ScreenFrame`, `Panel`, `Segments`, `Fader`, `PrimaryButton`, `QuietButton`, `Readout`, `ValueTile`, `Notice`, `AppSheet` and so on. `shots/base/components.png` shows them together. Corners come from `Space`, no outlines, no shadows; gradients only for the colour of frequencies. A thing to touch is at least 48 dp high and wide.
- **Numbers** go through `LocalFmt.current`: Latin digits, the right decimal sign, a real minus, "–" for a missing value.
- **Icons** are Phosphor, `R.drawable.ic_...` in `:core:ui`. Add a new one there as a vector drawable of the same family.
- `isCompactHeight` tells that a phone lies on its side, `windowWidth` tells how much room there is.

## Adding a text

The `.strings` files of the iPhone app are the only source, for 46 languages. Do not edit `strings_*.xml` and do not type a text into the code.

1. The text is there already: use it. `peakHold` in `Spectrum.strings` is `R.string.spectrum_peak_hold`, read with `textOf(R.string.spectrum_peak_hold)`. Placeholders are filled by the same call: `textOf(R.string.some_text, value)`. Format a number with `Fmt` first.
2. A new text goes into `AudioSpectrumPro/Resources/<language>.lproj/<Table>.strings`, in every language.
3. Run `python3 tools/strings2android.py`, and commit both sides.

`python3 tools/strings2android.py --check` fails when the two sides differ. The build runs it with the tests.

`R` is `com.croscor.audiospectrumpro.ui.R` in every module.

## Live data without rebuilding the screen

A composable that reads a state runs again whenever the state changes. For a value that changes 60 times a second that is the whole screen, 60 times a second. So live data takes two ways:

- **For a drawing: `LiveBox` and `LiveCanvas`.** The analysis thread puts a new array into the box; the block of `LiveCanvas` reads it once per frame. Only the drawing is repeated, no composable runs. Read the box inside the block, never outside.
- **For a text: an ordinary state, a few times a second.** Nobody can read a number that changes more often than about 8 times a second.

Make no objects inside the drawing block: `remember` a `Path` and `rewind()` it. The array in a box must not change after it was put in; make a new one or take turns between three.

## A worked example

`feature/spectrum/.../SpectrumScreen.kt` in its first form: the strongest frequency as a number, the spectrum as a drawing.

```kotlin
@Composable
fun SpectrumScreen(env: AppEnvironment) {
    val model = env.model { SpectrumModel(env) }                      // survives a turn of the phone
    ScreenFrame(env, textOf(R.string.spectrum_title)) {               // title, settings, "stop the generator"
        MicrophoneGate(env) {                                         // or the message why there is no sound
            WhileListening(env.hub, model::start, model::stop)        // works only while the screen is there
            Column(Modifier.padding(horizontal = Space.edge)) {
                val (value, unit) = LocalFmt.current.hzParts(model.strongest)
                Readout(value, unit = unit, size = 96.dp)             // a state, changes 7 times a second
                val palette = LocalPalette.current
                LiveCanvas(Modifier.weight(1f).fillMaxWidth()) {      // runs every frame
                    val levels = model.levels.value                   // read here, not above
                    for (bin in 1 until levels.size) {
                        val hz = bin * env.hub.sampleRate / 2 / levels.size
                        if (hz !in FrequencyScale.LOW..FrequencyScale.HIGH) continue
                        val x = FrequencyScale.position(hz).toFloat() * size.width
                        val height = ((levels[bin] + 100) / 100).coerceIn(0f, 1f) * size.height
                        drawLine(palette.hue(hz), Offset(x, size.height), Offset(x, size.height - height))
                    }
                }
            }
        }
    }
}

private class SpectrumModel(private val env: AppEnvironment) {
    val levels = LiveBox(FloatArray(SIZE / 2))
    var strongest by mutableStateOf(Double.NaN)
        private set

    private val loop = AnalysisLoop("spectrum")
    private val spectrum = PowerSpectrum(SIZE)
    private val sound = FloatArray(SIZE)
    private var beat = 0

    fun start() = loop.start(1.0 / 60) {                              // on the thread of the loop
        env.hub.ring.latest(sound)
        spectrum.process(sound)
        levels.value = FloatArray(SIZE / 2).also { Decibel.convert(spectrum.power, it) }
        if (beat++ % 8 == 0) {
            strongest = spectrum.power.indices.maxBy { spectrum.power[it] } * env.hub.sampleRate / SIZE
        }
    }

    fun stop() = loop.stop()

    private companion object { const val SIZE = 4_096 }
}
```

`ring.latest` gives the newest samples, for a picture of this moment. A meter that must not miss a sample uses a `RingReader`. To play something, write an `OutputSource` and call `env.hub.play(source, Player.TUNER)`; the hub fades it in and out.

And its test:

```kotlin
class SpectrumScreenTest : PictureTest() {
    @Test fun screen() {
        val env = environment(DemoSignal.Sound.MUSIC)                 // change env.settings here if needed
        show { SpectrumScreen(env) }
        settle()                                                      // 0.6 s for the analysis and the frames
        shoot("screen")                                               // android/shots/spectrum/screen.png
    }
}
```

`@Config(qualifiers = "ar-$PHONE")` shows it in Arabic, `PHONE_ON_ITS_SIDE` and `TABLET` on other screens, `show(Theme.STAGE)` in another theme. `@Config(fontScale = 1.5f)` makes the letters bigger.

## Checks

```
./gradlew test            # all tests, the check of the texts, the pictures in shots/
./gradlew lint
./gradlew assembleDebug assembleRelease
```

GitHub does all three for every push to a branch `android/...` and keeps the packages, the reports and the pictures of the run. The pictures of a test are written anew each time and are not compared: look at them, then commit them. The first word of the way to a picture is the module: `shots/tuner/`, `shots/room/`; `:app` writes to `shots/base/`.

A debug build opens with a made-up sound and in a given state, for emulators and pictures:

```
adb shell am start -S -n com.croscor.audiospectrumpro/.MainActivity \
    -e demo guitar -e section tuner -e language uk -e theme stage -e demo_state some-word
```

`demo` is `music`, `howl`, `tone`, `guitar` or `quiet`; `section` a tab; `theme` is `system`, `light`, `dark` or `stage`. The shell knows the states `welcome` and `settings`; every other word is for the screen (`env.demoState`). A release build ignores all of it.

## A public repository

No names of people, addresses of servers, keys, passwords or paths of a private machine in code, commits or documents. Where the statistics go is given to the release build from outside (`-Panalytics.endpoint=... -Panalytics.website=...`). The app uses AndroidX, Compose and the Kotlin library, nothing else; JUnit, Robolectric and Roborazzi are for tests only.
