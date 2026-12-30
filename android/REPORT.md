# The shared base: report

What stands on the branch `android/base` under the five tools. How to build on it is in `CONTRIBUTING.md`, what the app has to do is in `SPEC.md`.

## Done

- **Modules.** `:app` (shell), `:core:dsp`, `:core:audio`, `:core:data`, `:core:ui`, `:core:testing`, and one `:feature:*` for each tool and for the settings. A tool depends on the core and never on another tool.
- **Signal processing** (`:core:dsp`, plain Kotlin): FFT, window, power scale and its floor, biquads, fades, pitch names, frequency axis, sample ring, output slot, demo signals. The numbers come from the Swift code. `AudioCoreTests` are ported; the FFT is also compared with a direct DFT, the ring runs under a writing and a reading thread.
- **Sound** (`:core:audio`): microphone with a choice of source (`UNPROCESSED`, `VOICE_RECOGNITION`, `MIC`), USB microphone, calls, other apps that take the microphone, loudspeaker, headphones pulled out, and a made-up hub for tests and pictures.
- **Data** (`:core:data`): every stored setting under the key of the iPhone app, with its default and range; anonymous statistics; the counter for the request to rate.
- **Design kit** (`:core:ui`): palettes dark, light and stage, type, 48 dp controls, rows, sheets, dialogs, menus, live canvas, number formats, sharing of a picture with files.
- **Shell**: five tabs, welcome, microphone refused, microphone failed, settings, list of 46 languages, spectrum over the whole screen on a phone on its side.
- **Texts**: `tools/strings2android.py` writes them from the `.strings` files; every build checks with `--check` that they are up to date (276 files).
- **Five placeholders**, one per tool, each with a picture test. They show how a screen is wired and are there to be replaced.

An independent reading of the code against the Swift sources found no difference in the signal processing and 14 defects elsewhere. All 14 are fixed. Six new tests cover the button that did not stop at its limit, the ranges of the settings, the unknown language, the split screen and the second permission question. No test of their own have the fixes in `:core:audio`, in the statistics, in sharing with a full disk, for the second start of the app and for a language changed in the settings of the phone.

## Numbers

| | |
|---|---|
| Release package, minified, unsigned | 2,217,006 bytes |
| Debug package | 16,065,035 bytes |
| Tests | 90, all pass |
| Lint | 0 errors, 14 warnings |

The pictures are in `shots/base/` (shell and components) and `shots/<tool>/` (placeholders).

## Not done

- **The window that asks for a rating.** It is not part of AndroidX, and the app may use nothing else. Good moments are only counted. "Rate the app" in the settings opens the page of the store.
- **A signed package.** No keys belong here.
- **A try on a phone or an emulator.** All that is said here comes from tests on the JVM, lint and pictures.
- **Statistics to a real server.** The address and the site are given from outside (`-Panalytics.endpoint=... -Panalytics.website=...`). Without them, and in debug builds, nothing is sent. The host name in the events is `audiospectrum.android`.

## Differences from the specification

- The sample ring uses a short lock, not a design without locks. The lock is held only while a block is copied.
- Phosphor has no tuning fork. The tab of the tuner shows a guitar.
- Robolectric is loaded from Google's copy of Maven Central, because Maven Central refused the build with error 429.

## Texts that name the iPhone

The English texts name none, some translations do. They need new words for Android; nothing was changed by hand.

| Language | File | Key | English text |
|---|---|---|---|
| de | App | `micAskText` | The app measures what the microphone hears. The sound stays on this phone: it is not recorded and not sent anywhere. |
| de | Levels | `calibrateStepPlace` | Hold the phone beside a sound level meter, microphones together. |
| de | Levels | `phoneShows` | This phone shows |
| de | Levels | `calibrateNote` | The calibration is kept for this phone and the microphone in use. The phone does not become a certified meter. |
| de | Levels | `fileText` | Choose audio or video. It is measured on this phone and compared with streaming, podcasts and broadcast. Nothing is uploaded. |
| de | Levels | `helpAccuracyText` | Without calibration the number can be off by 10 dB. Compare the phone once with a real meter and it usually stays within 2 dB. It is still not a certified meter. |
| el, pt-BR, pt-PT | App | `micDeniedText` | Allow the microphone for Audio Spectrum Pro in the phone settings. The generator works without it. |
| el | App | `languageSystem`, `themeSystem` | Same as phone |

## Only a real phone can show

- Which microphone sources a model offers, whether `UNPROCESSED` is honest, and how far the level is off before calibration.
- The delay between loudspeaker and microphone.
- A call, an alarm or another recorder in the middle of a measurement.
- A USB microphone: whether the system gives it to the app, and its two channels.
- Where the sound goes with Bluetooth and wired headphones, and clicks at the start and the end of a sound.
- Vibration, 60 pictures a second, use of the battery.
- The permission "only this time" and a turn of the phone under the open question.
- System bars, cutouts, the splash screen and the mask of the icon.
- The list of apps when something is shared.
- The language page in the settings of the phone (Android 13 and later) and the choice of a language before Android 13.

## Open questions

1. May the app use the review library of the store, although it is not AndroidX?
2. Which site of the statistics gets the Android app?
3. Who words the texts of the table above?
4. The version is 2.0 (code 1), as on the iPhone. Is that the number for the first release in the store?
