# Audio Spectrum Pro for Android: specification taken from the iPhone app 2.0

The line numbers are those of 2.0. The fixes of 2.0.1 are in the Android code, this text was not rewritten for them.

Source: the iPhone code of this repository at commit `75f3e2d`. The numbers come from the code, not from a measurement. When this file and the code disagree, the code wins.

**Paths.** `X.swift:12` is relative to `AudioSpectrumPro/` in the iOS repo. `Tests/` means `AudioSpectrumProTests/`.

## Decisions for Android

| Topic | Decision | Rejected |
|---|---|---|
| Language and UI | Kotlin and Jetpack Compose, plots on Compose `Canvas` | Transpiling the iPhone code: the layer that matters (Accelerate, AVAudioEngine, Canvas, TimelineView) has no equivalent there |
| Dependencies of the app | AndroidX, Compose and the Kotlin library only | Oboe, PFFFT and any SDK for statistics or ads: the project has no third-party code. `AudioRecord` and `AudioTrack` in float are enough, because the room analysis finds the start of the sweep by itself |
| Dependencies of the tests | JUnit, Robolectric and Roborazzi are allowed, they never reach the app | |
| Native code | None. If a slow phone misses the time budget of the tuner, FFT and correlation move to C++ | NDK from the first day |
| Identity | `com.croscor.audiospectrumpro`, `minSdk 26`, `targetSdk 37`, `compileSdk 37.2` (Compose 1.13 asks for 37.1 or later) | |
| Place | Folder `android/` of this repository. `.strings` files of the iPhone app stay the only source of texts | A second repository: 46 languages would drift apart |
| Icons | Phosphor (MIT), as vector drawables | SF Symbols: the licence forbids them outside Apple systems |
| Numbers font | Roboto Flex (OFL) with the width axis | SF Pro: may not be shipped |

## 0. Findings that change the plan

1. **The DSP is fully portable.** It is plain arithmetic plus Accelerate. There are no third-party packages and no Metal. All plots are SwiftUI `Canvas`.
2. **There is no EDT, C50 or C80.** The app computes T30, T20 and T10 only (`Features/Room/DSP/DecayAnalysis.swift:43,65`). The room help text says clarity and early decay are left out on purpose (key in `L10n/RoomStrings.swift:184`). The Android app should not add them.
3. **The level calibration default cannot be copied.** iOS uses 105 dB (`Features/Levels/Calibration.swift`). The Android compatibility document asks for a 94 dB SPL tone to read RMS 520 (16 bit) on the `UNPROCESSED` source, which is -36 dBFS, so the offset there is about 130 dB. See section 3.
4. **Bit for bit is realistic only for part of the chain.** Filters and statistics in `Double` can match almost exactly. FFT, correlation and vector sums run inside Accelerate in `Float32`, so match them to a tolerance with golden vectors.
5. **iPhone screenshots cannot go to Google Play.** 1320 x 2868 is taller than the 2:1 limit, and they show iOS controls.

## 1. Screens and tools

Five tabs: spectrum, levels, room, tuner, generator (`App/AppSection.swift:6-40`). Lines are `wc -l` of Swift files.

| Screen or tool | Main files | Lines (UI + logic) | Measures or plays |
|---|---|---|---|
| Spectrum: line | `Features/Spectrum/`: `SpectrumScreen`, `SpectrumChart`, `SpectrumPlot`, `SpectrumReadout`, `SpectrumControls`, `SpectrumModel`, `SpectrumEngine`, `SpectrumAnalyzer`, `PowerSpectrum`, `SpectrumLine`, `SpectrumPeaks`, `SteadyTop` | whole tab 2658 | Level over 20 Hz to 20 kHz, up to 5 named peaks, note and cents, freeze, peak hold, compare, tilt |
| Spectrum: bars | `FrequencyBands.swift` | in the total | 31 third-octave bands |
| Spectrum: scope | `Oscilloscope.swift` (219) | in the total | Waveform 5 to 100 ms, period, clipping |
| Advice and feedback | `Advice.swift` (172), `AdviceViews.swift` (202), `FeedbackDetector.swift` (129) | in the total | Resonances with a suggested cut and Q; howling frequency |
| Sound level meter | `Features/Levels/`: `Measuring/SoundLevelMeter`, `Weighting`, `Biquad`, `Views/SoundLevelView`, `Views/CalibrationSheet`, `Calibration`, `Exposure` | 728 | dB A, C, Z; Fast, Slow; min, Leq, max; 3 min history; safe listening time |
| Loudness | `Measuring/LoudnessMeter`, `LoudnessHistogram`, `TruePeakMeter`, `LoudnessTarget`, `Views/LoudnessView` | 566 | Momentary, short-term, integrated LUFS, LRA, dBTP against a target |
| File loudness | `File/FileLoudness` (121), `Views/FileView` (164) | 285 | The same for an audio or video file |
| Levels shared | `LevelsScreen`, `MeterLayout`, `LevelChart`, `LevelsModel`, `MeterFeed`, `LevelsFormat` | 608 | Mode switch, layout, chart, meter loop |
| Room (RT60) | `Features/Room/`: UI and model 1441, `DSP/` 789 | 2230 | Sweep or clap, RT60 per octave 125 Hz to 8 kHz, target by room use and volume, saved rooms, CSV |
| Tuner | `Features/Tuner/` | 1449 | Pitch in cents, 11 instruments, tunings, capo, A4, reference tone |
| Generator | `Features/Generator/` | 1157 | Sine, square, triangle, saw, log sweep, pink and white noise |
| Settings | `Features/Settings/SettingsView.swift` | 108 | Language, theme, statistics switch, rate, recommend, support, privacy |
| Welcome, microphone gate | `App/WelcomeView.swift` (75), `App/MicrophoneGate.swift` (42) | 117 | Explains, then asks for the microphone; denied and failed states |
| Audio layer | `Audio/` | 681 | Engine, ring buffer, output slot, demo signals |
| Design kit | `Design/` | 671 | Palette, components, controls, share picture |
| L10n code | `L10n/` | 1003 | Generated accessors and number formats |

Other behaviour in the shell:

- A tab starts measuring by itself once the permission exists (`App/RootView.swift:65-69`).
- Generator and file mode never ask for the microphone (`RootView.swift:72-74`). The microphone is released 5 s after entering them, but not while something plays (`:78-85`).
- Background stops listening (`:46`). The screen stays on while listening or playing (`:63`).
- The generator keeps playing across tabs and every other tab shows a stop button (`:109-113`).
- A landscape phone shows the spectrum full screen without the tab bar (`:19,30`).

## 2. DSP, exact parameters

`fs` is the input sample rate. dB floors matter: copy them.

### 2.1 Power spectrum and analyzer

- Window: periodic Hann, `w[n] = 0.5(1 - cos(2πn/N))` (`Features/Spectrum/PowerSpectrum.swift:30`, `vDSP_HANN_DENORM`).
- Real FFT by `vDSP_fft_zrip`, whose output is **2 times** the mathematical DFT. DC and Nyquist bins are zeroed (`:57-58`).
- Power = `|2X[k]|² / (Σw)²` (`:36-37`). A full-scale sine on a bin reads power 1, that is 0 dB.
- Noise bandwidth of the window: 1.5 bins (`:9`). Decibel: silence -130, input floor 1e-13, `10 log10` (`:69-84`).
- Two resolutions (`SpectrumAnalyzer.swift:44-49`): long FFT 16384 below 250 Hz, short FFT 4096 above, blend 125 to 500 Hz.
- Kept bins: long `Int(500/longStep) + 4`, short 2048 (`:64-71`).
- Averaging: tau 0.125 s (fast) and 1 s (slow). Per update `share = max(1 - exp(-elapsed/tau), min(elapsed/heard, 1))`, `avg += share (new - avg)`. If `elapsed > 1`, then `elapsed = 0.02` and `heard` restarts (`:22-29`).

### 2.2 Engine timing and display logic (`SpectrumEngine.swift`)

- Tick 1/60 s. Summary every 0.125 s, period estimate every 0.1 s (`:59-62`).
- Each tick takes the latest 16384 samples and waits until they exist. `elapsed = min(fresh/fs, 0.1)`, first frame `fresh = 800` (`:117-142`). Freeze skips the tick.
- Line smoothing: rise tau 0.03 s, fall 0.12 s (`:225-231`). Bars: rise 0.03, fall 0.3; peak marks hold 1.5 s, then fall 20 dB/s, no fall with hold on (`:168-183`).
- Feedback runs every 2048 samples on the unaveraged short spectrum (`:235-241`).
- Clipping: `|x| >= 0.98`, shown for 1 s (`:243-249`). Loudest band has 2 dB hysteresis (`:252-256`).
- Tilt: `+10 log10(f/1000)` dB, that is 3 dB per octave (`:97,306`).
- Summary: strongest from the shown line, peaks from the slow line, a calm peak (7.5 dB excess) stays while its level is above the old one minus 10; feedback frequency snaps to a peak within 1/12 octave (`:258-272`).
- Ranges: top steps -60 to 40 by 10 (`:291`). Automatic span 60 dB, bars 50 (`:293`). Fixed: -60..0, -90..0, -100..-30, -120..-50 (`:295-303`).
- Scope time choices 5, 10, 20, 50, 100 ms. Automatic picks the first with `time x f >= 2.5` and keeps the current one for 1.8 to 7 periods (`:276-284`).
- `SteadyTop.swift:28-51`: the range goes up at once; it comes down only after 4 s below, then glides with tau 0.12 s.

### 2.3 Spectrum line and peaks

- 640 columns, logarithmic 20 Hz to 20 kHz (`Audio/Pitch.swift:32-43`, `SpectrumLine.swift`).
- Points: long bins `1..Int(500/longStep)`, then short bins up to `min(20000 x 1.02 / shortStep, 2047)` (`:44-47`).
- Blend between long and short by smoothstep of the log2 position in 125..500 Hz, in dB (`:50-55`). Short values use Catmull-Rom (`:125-129`).
- Summits: parabola with unequal spacing (`:93-103`). A column is the cubic at its centre, raised to the highest summit inside it (`:84-89`).
- Peaks (`SpectrumPeaks.swift:14-53`): at least 11 dB over the mean of ±half an octave (calm 7.5), limit 5, 1/6 octave apart, range 19.9 to 20010 Hz, above -100 dB.
- The named strongest tone changes only when another is 2 dB stronger; "same" means within 1/24 octave (`:56-69`).

### 2.4 Third octaves (`FrequencyBands.swift`)

- 31 bands, nominal 20 Hz to 20 kHz (`:60-61`). Edges `1000 x 10^((i - 17)/10 ∓ 0.05)` (`:66-69`). Index `round(10 log10(f/1000)) + 17` (`:71-73`). Axis position `(10 log10(f/1000) + 17.5)/31` (`:76`).
- Long FFT when `sqrt(lo x hi) < 237.5`. A bin counts by the fraction of its width inside the band (`:18-31`). Band power `Σ w p / 1.5` (`:34-40`).

### 2.5 Feedback detector (`FeedbackDetector.swift`)

- 4096 FFT, hop 2048, history 16 frames (17 stored), lowest 80 Hz, quietest -55 dB, 3 confirmations, patience 1 s (`:13-28`).
- Three strongest local peaks, from bin `max(Int(80/step) + 1, 5)` to `bins - 5` (`:76-85`).
- PNPR: 8 dB over the neighbours at ±2..4 bins (`:91-94`).
- PHPR: a partial at ratio 2 or 3 (±1 bin) less than 23 dB down means "has harmonics". Subharmonics at 1/3, 0.5, 2/3, 0.75, 4/3, 1.5 count if that partial stands alone and is more than 5 bins away (`:98-112`).
- Slope: `slope(span) = mean over k < span of (L[k ago] - L[span ago]) / (span - k)`; deviation `= mean over s = 1..15 of (slope(16) - slope(s))`, must be `<= 0.5` (`:115-122`).
- Parabolic refine (`:124-128`); same candidate if within 1 bin (`:58-67`).
- Suppressed while the app itself plays (`SpectrumModel.swift:98`).

### 2.6 Advice rules (`Advice.swift`)

- Resonance finder: 24 points per octave, 40 Hz to 16 kHz, smoothing window 1/6 octave, excess 5.5 dB over the median of ±16 points (window shifts inward at the ends), quietest -72 dB, local maximum within ±4 points (`:61-98`). Width at half excess, at least 1/6 octave (`:111-121`).
- Cut `= min(excess/2, 6)` rounded to 0.5 dB (`:35,44`). `Q = sqrt(2^oct) / (2^oct - 1)` (`:46-49`).
- Regions by frequency (`:7-22`): rumble <60, boom <200, mud <400, box <800, nose <2000, harsh <5000, sibilance <9000, hiss above.
- List: at most 5, needs 1 s of evidence to appear, doubt drains 0.25/s when shown (1/s before), match within 1/6 octave, smoothing `1 - exp(-elapsed)`, sorted by frequency (`:126-171`).

### 2.7 Scope (`Oscilloscope.swift`)

- 1282 points, search 4096 samples, 48 candidates, 96 probes (`:9-29`). Rising zero crossing armed below `0.3 x min`, sub-sample interpolation; choose the candidate with the smallest L1 distance to the previous picture, a new one must beat 0.98 of it (`:49-76`). Long spans: min and max into 641 columns in time order (`:89-114`).
- Period (`:119-218`): lags 2560, window 2560 (5120 samples), autocorrelation by `vDSP_conv`, NSDF `2r/m` (McLeod and Wyvill), silence gate `r0 > 1e-7 x window`, first key maximum at least 0.92 of the best (a higher one within 1.15 times the lag wins), clarity 0.75, sinc-Hann upsampling (reach 32, 8 steps), parabola over ±lag/16 if it explains over 95 %.

### 2.8 Weighting and time constants (`Features/Levels/Measuring/`)

- Biquad: `Double`, transposed direct form II, `y = b0 x + z1; z1 = b1 x - a1 y + z2; z2 = b2 x - a2 y` (`Biquad.swift:28-33`).
- Poles f1 20.598997, f2 107.65265, f3 737.86223, f4 12194.217 Hz (`Weighting.swift:18`).
- High-pass section: `p(f) = (1 - πf/fs)/(1 + πf/fs)`, `b = 1, -2, 1`, `a1 = -(pa + pb)`, `a2 = pa pb` (`:27-30`).
- Top section: `b = 1, 0.22, 0.0121`, `h = exp(-2π f4/fs)`, `a1 = -2h`, `a2 = h²` (`:31-32`).
- C = HP(f1,f1) + top. A = HP(f1,f1) + HP(f2,f3) + top. Z = no filter. Gain set to 0 dB at 1 kHz through the top `b` (`:36-37`).
- Fast tau 0.125 s, Slow 1 s (`:48`).

### 2.9 Sound level meter (`SoundLevelMeter.swift`)

- dBFS is `10 log10(mean square)`, so a full-scale sine reads -3.01. Floor 1e-12 (`:220`).
- Settling 0.5 s is dropped, seeded with the mean square of its second half (`:166-174`).
- A, C and Z run at once. Per sample `v += α (x² - v)`, `α = 1 - exp(-1/(fs tau))` (`:99-101`).
- History slots 0.5 s, 360 of them (3 min). Clipping at peak `10^(-1/20)`, flag stays 2 s (`:49-53,84`).
- Leq = total energy / count, including the unfinished slot (`:211-216`). A break re-settles and adds a gap (`:189-202`).
- Screen value = dBFS + calibration offset. Notes: below 35 dB "under the microphone floor"; from 80 dBA safe time, warning at 85, red at 100 (`Views/SoundLevelView.swift`, `Exposure.swift`).
- NIOSH: `safe time = 8 h / 2^((L - 85)/3)`; spoken rounding (`Exposure.swift:14-26`); surroundings ceilings 35, 45, 55, 65, 75, 85, 95, 108 dBA (`:33-46`); words keep their value while the level is in `[v - 1.5, v + 0.5]` (`:67-76`).
- Calibration (`Calibration.swift`): default 105, allowed 80..130, stored per hardware model and input. `offset = typed value - energy mean of the last 5 s, A-weighted` (the current Slow value before the first history slot; `Views/CalibrationSheet.swift:103-106`, `LevelsModel.swift:58-63`). Input accepts `,` `.` `٫` and non-Latin digits, 0..200 (`:80-87`).

### 2.10 Loudness, BS.1770 and EBU R128

- K-weighting is computed for any `fs` (`LoudnessMeter.swift:138-155`), with `k = tan(π f0/fs)`, `a0 = 1 + k/Q + k²`:
  - Shelf: `f0 = 1681.9744509555319`, `Q = 0.7071752369554196`, `Vh = 10^(3.999843853973347/20)`, `Vb = Vh^0.4996667741545416`, `b0 = (Vh + Vb k/Q + k²)/a0`, `b1 = 2(k² - Vh)/a0`, `b2 = (Vh - Vb k/Q + k²)/a0`, `a1 = 2(k² - 1)/a0`, `a2 = (1 - k/Q + k²)/a0`.
  - High pass: `f0 = 38.13547087602444`, `Q = 0.5003270373238773`, same `a1`, `a2`, `b` forced to exactly `1, -2, 1`.
- Step 100 ms (`round(0.1 fs)` samples), momentary 4 steps, short-term 30 (`:29-31`). Energy = sum of squares of all channels / step length, channel weight 1 (`:67-79`).
- `LUFS = -0.691 + 10 log10(max(E, 1e-12))` (`:134`).
- Integrated: 400 ms blocks every 100 ms, absolute gate -70 (strictly above), relative -10. LRA: short-term blocks, relative -20, percentiles 95 % minus 10 %, rank `round((n - 1) share)`.
- Histogram (`LoudnessHistogram.swift:11-62`): 0.01 LU steps, 8000 bins from -70, each with count and energy sum.
- Timeline: 600 points; when full, pairs merge keeping the louder (`:67-96`).
- True peak (`TruePeakMeter.swift:18-60`): 4x, phases 0.25, 0.5, 0.75, 16 taps, sinc times Kaiser β = 4 (Bessel series, 20 terms), `t = i - 7 - fraction`, window `I0(4 sqrt(1 - (t/8)²))/I0(4)`, taps normalised to sum 1. Raw samples count too. 15-sample tail between blocks; `finish()` feeds 8 zeros. `vDSP_conv` is correlation, so keep the tap order.
- Loop (`MeterFeed.swift`): every 0.05 s, publish every third time; lost samples or a mic change count as a break.
- Targets (`LoudnessTarget.swift:7-50`): -14 streaming, -16 podcast, -23 EBU, -24 ATSC; peak limit -1 dBTP; advice none, down, up, up to the peak, no room.
- Files (`File/FileLoudness.swift`): decoded to Float32 at the native rate; more than 2 channels are downmixed to stereo by the system (`:52-59`); errors unreadable, no sound, protected, silent.

### 2.11 Room: sweep and clap (`Features/Room/`)

- Sweep (`DSP/ExponentialSweep.swift:22-48`): `phase = 2π low L (e^(t/L) - 1)`, `L = T/ln(high/low)`; 7 s, amplitude 0.501, fade in 0.1 s and out 0.01 s raised cosine. Stop fade 0.02 s linear.
- Band limits (`RoomModel.swift:85-89`): low 100 Hz with the built-in speaker, else 50; high `min(16000, 0.45 fs)`. Silence before 1 s (4 s with VoiceOver).
- Loud room warning: median of the last 0.5 s above -45 dBFS, hysteresis 3 dB (`RoomModel.swift:35-36,174-190`). Haptics are muted while measuring.
- Meter for the takes (`DSP/LevelMeter.swift`): 10 ms blocks, one-pole high pass 200 Hz (`low += k (x - low)`, `k = 1 - exp(-2π200/fs)`), `10 log10(ms + 1e-12)`.
- Sweep take (`DSP/Takes.swift:31-79`): tail 3 s, delay 0.3 s, background = median of the last 50 silent blocks.
- Clap take (`Takes.swift:82-161`): trigger 25 dB over background, needs 50 blocks first, background = median of 100, tail 4 s, settling 0.5 s, longest noise 15 s, decay starts at the last block within 6 dB of the loudest.
- Deconvolution (`DSP/ImpulseResponse.swift:20-74`): FFT size = next power of two over recording and reference; `H = Y conj(X) / (|X|² + ε(f))`, `ε = max|X|² x reg`; `reg = 10^(-8 + 6 (0.5 - 0.5 cos(π s)))`, `s = clamp(1 + 6 x octaves outside, 0, 1)`; DC zeroed; keep `recording.count` samples.
- Onset: searched in `0 ..< count - reference.count`; needs `20 log10(peak/noise) > 20` with `noise = median(|x|, every 16th) / 0.6745`; onset = first sample in the 100 ms before the peak with `|x| >= peak/10`.
- FFT scaling (`DSP/LargeFFT.swift`): forward result is halved (plain DFT), packed `re[0]` = DC, `im[0]` = Nyquist; inverse multiplied by 1/size.
- Bands (`DSP/OctaveBand.swift:14-36`): octaves 125 Hz to 8 kHz, edges `f/√2` and `f√2`; 8th-order Butterworth high pass and low pass, section Q 0.5098, 0.6013, 0.9000, 2.5629, order per Q: HP then LP; RBJ biquads, `alpha = sin w/(2Q)`; the signal is filtered **time reversed** and reversed back.
- Selection (`DSP/RoomAnalysis.swift:50-85`): skip 10 ms of direct sound; sweep uses bands fully inside the sweep, ending at `count - sweep.time(of: 2f) x fs`; clap needs `high <= 0.45 fs`; over 0.5 s must remain; overload if `max|x| > 0.89`.
- Result: RT60 = mean of 500 Hz and 1 kHz (`:17-21`); deviation `sqrt(Σσ²)/n`; reliable = no overload, both bands, not rough; bass ratio `T250/T` (`:29-35`).

Decay analysis (`DSP/DecayAnalysis.swift`, `Double`):

- Noise = mean of the last 10 % of squared samples. Range = `10 log10(loudest 30 ms block / noise)` (`:51-58`).
- T30 needs 45 dB, T20 35, T10 25. Fit from -5 dB to -35, -25, -15 (`:43,65-67`).
- Lundeby (`:79-109`): first line from 30 ms blocks, then up to 6 rounds. Block `= clamp(Int(2/-slope x fs), 1 ms, n/20)`. Noise is taken from sample `clamp(Int((time - 10/slope) fs), 0, n - n/10)` (slope is negative). The late line uses levels from the first below 30 dB over noise to the first below 10 dB, at least 3 points, positions at block centres. Stop when the crossing moves less than 0.01 s.
- Schroeder (`:113-125`): backwards over 1 ms blocks to the crossing; start value `noise x fs x 10 / (ln10 x -slope)`; add each block sum minus `noise x block`; dB relative to the first, floor 1e-12.
- Least-squares line; `RT = -60/slope`; `bend = 1000 (1 - r²)`: straight up to 10, no number above 50 (`:45-46,134-150`).
- `σ = k sqrt(T/(0.71 f))`, k 0.59 (T30), 0.96 (T20), 1.92 (T10). "Rough" if T10 or bend > 10 (`:30-37`). Stored curve: every `count/120`, rounded to 0.1 dB.

Targets and storage:

- Character: studio <0.3 s, speech <0.6, stage <1.0, music <1.6, concert <2.5, boomy (`RoomTarget.swift:10-19`).
- DIN 18041: speech `0.37 log10 V - 0.14` (50..5000 m³), lessons `0.32 log V - 0.17` (30..5000), music `0.45 log V + 0.07` (30..1000), listening `0.25 cbrt(V/100)` (30..300, BS.1116-3). Margin ±20 %, listening ±0.05 s. Sabine `A = 0.163 V (1/goal - 1/now)` (`:22-59`).
- Rooms: JSON `{id, name, measurement{method, date, bands[], isOverloaded}}`, atomic write, unreadable file renamed (`RoomStore.swift:16-47`). CSV header `Frequency (Hz),RT60 (s),From,Above noise (dB),Non-linearity (permille)`, CRLF, POSIX numbers (`RoomTable.swift:8-26`).

### 2.12 Tuner

- YIN variant (`Features/Tuner/PitchDetector.swift`): up to 4400 Hz; `yinWindow = 1.5 x longest lag`; longest lag `Int(fs/max(lowest,20)) + 2`; mean removed; needs level over -100 dB (`:26-67`).
- `difference = e0 + e_lag - 2r(lag)`, cumulative mean normalised; local minima < 0.4 with parabolic fit; deepest must be < 0.2; take the first within 0.01 of the deepest (`:72-99`).
- Octave check: factors 2, 3, 2; if the power of non-multiple partials is < 0.004 of the total, multiply `f` (`:116-130`).
- Partial refinement, phase vocoder (`:160-192`): Hann of length `round(periods x fs/f)`, `periods = max(4, round(0.05 f))`, hop `round(max(2, round(0.025 f)) x fs/f)`; up to `min(8, 1 + Int(1200/f))` partials below 0.45 fs; two DFT projections; frequency from the phase difference.
- Stiff string fit (`:133-158`): keep partials with power > 3e-5 of the strongest and within 2 % of `n f`; weighted line of `(f_n/n)²` against `n²`, B clamped to `0..0.001 x meanY`.
- Tracking (`PitchTracker.swift:16-75`): 3 equal answers for a new note, 0.6 semitone, median of 5, hold 3 s, "held" after 0.2 s; gate -60 dB, noise floor adapts 0.02 up and 0.25 down, `open = max(gate, min(floor + 6, -25))`, 5 dB lower while tracking; smoothing 0.4.
- Judge (`TuningJudge.swift:23-99`): in tune ±3 cents held 0.35 s, leaves above 5; a tuned string is forgotten after 0.6 s beyond 8 cents; nearest string with 0.2 semitone stickiness.
- Loop 0.025 s; UI at most 8 updates a second; lowest window = lowest string minus 5 semitones, floor 27 Hz (`TunerModel.swift:239-244`); deaf while the tone plays plus 0.35 s.
- A4 400..480, default 440, presets 415, 432, 440, 442, 443 (`TunerSetup.swift:123`). Gate -70..-20. Capo 0..9 (guitar, bass, ukulele, mandolin, banjo, bouzouki).
- Instruments and all tunings: `TunerInstrument.swift:42-89`. Copy the table as is; the stored tuning index is positional, only append.
- Reference tone (`StringTone.swift`): 2.6 s, peak 0.4; below 200 Hz partials `[0.7,1,0.8,0.6,0.42,0.3,0.2,0.14]`, else `[1,0.42,0.2,0.1,0.05]`, scaled to sum 0.4; decay `0.9 + 0.5n` per second; only below 0.46 fs; fade 25 ms.
- Needle (`Needle.swift`): critically damped, stiffness 15, exact solution, dt at most 0.25 s.
- Note: `midi = round(69 + 12 log2(f/a4))`, sharps written `♯` (`Audio/Pitch.swift`).

### 2.13 Generator (`Features/Generator/`)

- Level is dB re a full-scale sine (AES17): every signal has RMS `1/√2` at 0 dB. Outputs: both, left, right, opposite polarity (`SignalSource.swift:8-83`). Gain glide tau 20 ms, clamp ±1.
- Fade: 25 ms raised cosine (`Fade.swift`). Nothing above 0.46 fs (`SignalCore.swift:18`).
- Sine and shapes (`:30-47`): frequency glides in the log domain, tau 20 ms per sample.
- Shapes (`:146-240`): wavetables of 8192 points, 4 per octave, 42 tables from 20 Hz, partials up to 20 kHz. Levels: square `4/(πn) x √0.5` odd; triangle `±8/(πn)² x √1.5` odd, plus when `n % 4 == 1`; saw `±2/(πn) x √1.5` alternating. Each table is renormalised to unit power. Linear interpolation and crossfade between the two neighbour tables. Loudest level: sine and square 0, triangle -2, saw -4 dB.
- Sweep (`:51-87`): logarithmic, phase in closed form, 25 ms edge fades, pause 0.3 s, repeats. Default 20..20000 Hz in 10 s (1..60), ends at least 1/3 octave apart.
- White noise (`:91-114`): xorshift64 (shifts 13, 7, 17), random non-zero seed, uniform in ±1. Gain `√0.5 / (√(1/3) x pinkGain)`.
- Pink (`:117-138`), Paul Kellett: `b0 = .99886 b0 + .0555179 w; b1 = .99332 b1 + .0750759 w; b2 = .969 b2 + .153852 w; b3 = .8665 b3 + .3104856 w; b4 = .55 b4 + .5329522 w; b5 = -.7616 b5 - .016898 w; pink = b0+..+b6 + .5362 w; b6 = .115926 w`. `pinkGain` = square root of the energy of a 20000-sample impulse response.
- UI (`GeneratorModel.swift`): level default -20, **not stored**, quietest -60, noise limited to -12; frequency 20..20000, 0.1 Hz steps below 100 Hz, else 1 Hz; accepts `1.5k` and a decimal comma (`:137-149`). Quick keys 31.5 to 16000 (`GeneratorScreen.swift:201`).

### 2.14 Accelerate calls and replacements

Used in: spectrum, scope, levels meters, true peak, room DSP, tuner, wavetables.

| Call | Meaning | Kotlin or C++ replacement |
|---|---|---|
| `vDSP_create_fftsetup`, `vDSP_fft_zrip`, `vDSP_ctoz`, `vDSP_ztoc` | packed real FFT, output 2x | own radix-2 or PFFFT; reproduce the 2x or remove it in the scale |
| `vDSP.FFT` | inverse FFT for wavetables | the same FFT |
| `vDSP_fft_zip` | complex FFT, tests only | the same |
| `vDSP_hann_window` DENORM (NORM in one test) | Hann | formula in 2.1 |
| `vDSP_conv` | **correlation** (positive stride) | loop in C++ (NEON), or FFT correlation |
| `vDSP_zvmags`, `vDSP_zvmul` (flag -1) | `re² + im²`; `conj(a) b` | loop |
| `vDSP_vintb` | `avg + t (new - avg)` | loop |
| `vDSP_vthr`, `vDSP_vdbcon` | clamp low; `10 log10` | loop |
| `vDSP_vmul`, `vsmul`, `vsadd`, `meanv`, `measqv` | element ops, mean, mean square | loop |
| `vDSP.add/multiply/divide/sum/mean/square/sumOfSquares/dot/ramp/absolute/maximum/maximumMagnitude/indexOfMaximum/floatToDouble` | same names | loop |
| `vDSP.Biquad` | `Double` cascade | the TDF-II biquad of 2.8 |
| `vForce.cos`, `vForce.sin` | `Float` cos and sin | `kotlin.math` on the same `Float` angles |

Recommendation: keep all DSP in one pure Kotlin module with `FloatArray` and `DoubleArray`, so it runs in JVM tests. Move only FFT and correlation to C++ if a low-end phone misses the time budget (the tuner test asks under 25 ms per window). Keep `Float` where iOS uses `Float`. In xorshift, Kotlin needs `ushr` for the right shift of the unsigned value.

## 3. Audio engine

### iOS (`Audio/AudioHub.swift`)

- Phases: idle, starting, listening, denied, interrupted, failed (`:25-32`). Route holds input name and id, output, built-in mic, built-in speaker, wireless output (`:8-17`).
- Session (`:130-140`): with mic `.playAndRecord`, mode `.measurement`, options speaker by default, Bluetooth **A2DP only** (no HFP, so a Bluetooth mic is never used), mix with others. Playback only: `.playback`, mix. Preferred 48000 Hz and 10 ms buffer.
- One `rebuild()` is the only start and stop path (`:119-177`): new engine, stereo source node at the hardware output rate (fallback 48000), input through a sink node writing Float to the ring (`:196-206`), up to 2 channels. If no sample arrives in 1 s, a 1024-frame tap is installed (`:182-192`).
- No explicit mic choice: the system picks built-in or USB. Input gain is not set.
- Ring (`Audio/SampleRing.swift`): 2^20 frames (about 21 s), one writer, many readers, lock held only for the copy, absolute positions, `hush()` zeroes after a rate change, `read` returns the number of lost samples.
- Threads: audio callbacks; each tool has its own `AnalysisLoop` timer queue that skips overlapping beats (`Audio/LiveBox.swift:24-52`). Loops: spectrum 1/60 s, meters 0.05 s, room 1/60, room background 0.5 s, tuner 0.025 s.
- Output (`Audio/OutputSource.swift`): `render(left, right, frames, rate)` returns false at the end; `finish()` fades within about 30 ms; `OutputSlot` crossfades old and new, up to 8192 frames.
- Events (`AudioHub.swift:231-278`): engine change or media services reset restart after 250 ms; when headphones or another external output disappear, playback is dropped so it does not jump to the loudspeaker; interruption drops playback and sets "interrupted", its end restarts. Wireless ports: A2DP, HFP, LE, AirPlay, car.

### Android equivalents

| Topic | Do this |
|---|---|
| Capture | `AudioRecord`, float PCM, on its own thread. Source `UNPROCESSED` if `PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED` is true, else `VOICE_RECOGNITION`. Make sure AGC, noise suppression and echo cancelling are off |
| Format | Float, 48000 Hz requested, read the real rate back, mono or stereo. All DSP takes `fs` |
| Output | `AudioTrack`, float PCM, low latency mode, on its own urgent-audio thread that asks `OutputSource` for blocks. No allocation inside the loop |
| Ring | Same design; copy from the callback without a blocking lock (single writer, atomic position) |
| Mic choice | `AudioManager.getDevices`, prefer USB, else built-in; set the device id on the stream; watch with `AudioDeviceCallback` |
| Bluetooth | Never start SCO; A2DP output stays allowed |
| Unplug | `ACTION_AUDIO_BECOMING_NOISY`: drop playback |
| Interruptions | iOS mixes with others, so do not take audio focus just to measure. Detect calls and silenced capture (`AudioRecordingConfiguration.isClientSilenced`, API 29) and show "interrupted" |
| Errors | `ERROR_DEAD_OBJECT` or a route change: debounce 250 ms and rebuild |
| Lifecycle | Stop capture in background (no foreground service needed for parity); `FLAG_KEEP_SCREEN_ON` |
| Permission | `RECORD_AUDIO` with the same welcome screen first and a path to app settings when denied |

Risks to test on real phones:

- **Calibration.** Keep the iOS model (offset per device and input, user calibration). Choose the default by source: about 130 dB for `UNPROCESSED` from the compatibility figure (520 RMS at 94 dB SPL, see [CDD 5.11, Android 9](https://android.googlesource.com/platform/compatibility/cdd/+/refs/tags/android-9.0.0_r9/5_multimedia/5_11_unprocessed-audio.md); check the current document). For `VoiceRecognition` I did not find a confirmed figure. Real phones differ more than iPhones, so label the value "estimate" until calibrated.
- **Frequency response.** Without `UNPROCESSED`, some phones filter the lows or apply gain control. This affects SPL, LUFS and RT60.
- **Latency.** The sweep analysis finds the onset itself, so unknown latency is fine within the 1 s silence and 3 s tail.
- **Speaker processing** (speaker protection, "enhancers") can bend the sweep. Compare RT60 against an iPhone in one room.

## 4. Design system

**Idea.** Colour means frequency: low copper, middle bone, high steel. Everything that is not sound is graphite. The accent has no colour: a switched-on key is light (`Design/Palette.swift:23-27`). Green, amber and red mean only good, careful, wrong. Three themes plus "system": light, dark, stage (deep red on black for a dark hall) (`:7-21`).

### Colours (`Palette.swift:65-91`)

| Token | Dark | Light | Stage |
|---|---|---|---|
| background | 111214 | F3F4F6 | 0D0304 |
| surface | 1B1D20 | FFFFFF | 1C0708 |
| raised | 2A2C31 | E4E6EA | 331011 |
| strip / chosen | 1B1D20 / 34373D | E4E6EA / FFFFFF | 1C0708 / 3D1415 |
| ink | F3F3F1 | 16171A | FF6A57 |
| secondary | ADAEB3 | 55575E | E65745 |
| tertiary | 8B8C92 | 6B6D75 | C94D3E |
| grid | ink 10 % | ink 10 % | ink 14 % |
| accent / onAccent | F3F3F1 / 111214 | 16171A / FFFFFF | FF6A57 / 1C0708 |
| good | 7CC08C | 2F7A45 | FF8A78 |
| warning | E3A63B | 8F6400 | E65745 |
| bad | E8695F | B83A35 | FFB0A3 |

Frequency ramps, 10 stops, linear in the log axis from 20 Hz to 20 kHz (`:53-57,62-63,81-82`):

- Dark: `CF8D65 D39E79 D6AD8D D5B9A0 D0C1B2 AFC7DB A1C4E0 91BCE0 7EB1DD 6AA4D7` (lines and fills).
- Light lines: `8E522A 875633 7F5A3C 775E47 6E6153 4F6679 466782 3D688A 336892 29689A`.
- Light fills: `BC7549 B37B52 AA7F5D A08369 958677 738DA2 688EAC 5E8FB6 548FC0 4A8FC9`.
- Stage: `C23A2C CC4031 D64736 E04F3D EA5845 F4614E FA6B58 FF7664 FF8472 FF9484`.

### Sizes, type, components

- Spacing 4, 8, 12, 20, 32, edge 20. Corner 3, inner 2 (`Design/Components.swift:10-21`). No capsules, no outlines, no shadows. Touch target 44 pt, so 48 dp on Android.
- Big numbers: semibold, **compressed** width, tabular digits; sizes 96, 44, 28; unit is `max(13, 0.32 x size)` medium condensed; large text grows them less (`:26-52`). Android: Roboto Flex (variable width) or Roboto Condensed with `tnum`. SF Pro may not be shipped.
- Components: `Readout`, `ValueTile`, `Panel`, primary button (52 high), quiet button (44, light when on), `Notice`, `Message`, `HelpButton` sheet (`Components.swift:26-225`); segmented switch, fader (moves with the drag, never jumps to the touch), step buttons with repeat, square toggle 48 x 28 (`Design/Controls.swift:43-195`); own tab bar (`App/SectionBar.swift`).
- Icons are SF Symbols, which may not be used on Android. Tabs: `waveform.path.ecg`, gauge, `building.columns`, `tuningfork`, `waveform` (`AppSection.swift:12-19`). Use Material Symbols or Phosphor and check the licence.
- Haptics: tick, press, success, failure; muted while measuring (`Components.swift:263-271`).

### Plots and motion

- All Canvas, redrawn by `TimelineView`; no Metal. Android: Compose `Canvas` driven by `withFrameNanos`, reusing `Path` objects. Do not send 60 fps data through observable state (`Audio/LiveBox.swift:8`).
- `SpectrumPlot.swift:50-321`: axis under the area; line 1.5, hold 1 at 60 % opacity, reference 1; fill is a horizontal frequency gradient masked by a vertical alpha 0.62 to 0.07; level lines every 20 dB with labels on the right; peak labels placed by `LabelPlacer` (`:325-350`); bars are plain rectangles with a 2 pt mark; scope 1.75 line, 4 red where clipped.
- Other canvases: `TunerDial.swift` (±50 cents, half arc 54°, band 16), `LevelChart.swift` (line and min-max band, gaps), `RoomCharts.swift` (band bars 190 high, decay curve 200 high to -60 dB), `LevelStrip.swift` (bars 4, pitch 7, 55 dB), `FrequencyWheel.swift` (1150 pt rim for 10 octaves, momentum), `SweepRange.swift`, `SignalPictures.swift`, `WelcomeView.swift`.
- Motion 150 to 250 ms ease-out; chart grows in over 0.55 s (`SpectrumChart.swift:46-50`); all of it respects Reduce Motion.
- Cursor: drag, snaps to a peak within 12 pt, a tap on it removes it, a tick per third octave (`SpectrumChart.swift:52-77`).

### Layout

- Spectrum: compact height = full screen chart with controls on top; width >= 760 = chart plus side panel `min(32 %, 380)` with peaks and advice; else one column (`SpectrumScreen.swift`).
- Meters: two columns when `width >= max(640, height)`; number size follows the window height (`Views/MeterLayout.swift`).
- Room: saved-rooms column 320 in regular width, else a sheet (`RoomScreen.swift`).
- Content width caps 640 (text), 860 (meters), 560 (calibration).
- Android: use window size classes; test phone portrait and landscape, tablet full and split screen, and foldables.
- Text scales with system settings; charts stay left to right in all languages (`Components.swift:260`).

## 5. Localisation

- Source: `Resources/<lang>.lproj/<Table>.strings`, English is the original. 46 languages: ar bn ca cs da de el en es es-419 fi fr gu he hi hr hu id it ja kn ko ml mr ms nb nl or pa pl pt-BR pt-PT ro ru sk sl sv ta te th tr uk ur vi zh-Hans zh-Hant.
- The Swift files in `L10n/` hold **no translations**. They are typed accessors generated from the English tables by `tools/l10n.py gen`.
- Keys: App 39, Spectrum 72, Levels 98, Room 90, Tuner 67, Generator 46 = **412**, plus 1 in `InfoPlist.strings`. About 2560 English words. `tools/l10n.py check` reports 46 languages, 0 problems (it only reads files).
- Placeholders: `%d`, `%@`, positional `%1$@` when two or more. The only escape in any language is `\"`. No plural files, no `%%`, no raw apostrophes or `&` found. Translator notes are `/* */` comments.
- RTL: ar, he, ur. The UI mirrors; charts, dials, meters, keyboards, steppers stay LTR.
- The app switches language by itself (`L10n/L10n.swift:11-77`); missing text falls back to English.
- Formats (`L10n.swift:82-133`): digits always Latin; minus is U+2212; non-breaking space before units; a missing value shows U+2013; Hz with 1 decimal below 100, kHz with 2 decimals below 9995, else 1. Durations use the system formatter (`Features/Levels/LevelsFormat.swift:19-22`), so there are no plural strings to translate.

### Conversion script (recommended: keep `.strings` as the single source)

Write `tools/strings2android.py` that imports the parser of `l10n.py` (`load()`, `specs()`):

1. Resource folders: `en` to `values/`; `es-419` to `values-b+es+419`; `pt-BR` to `values-pt-rBR`; `pt-PT` to `values-pt-rPT`; `zh-Hans` to `values-b+zh+Hans`; `zh-Hant` to `values-b+zh+Hant`; `he` to `values-iw`; `id` to `values-in`; the rest `values-<code>`.
2. One file per table (`strings_spectrum.xml`), names prefixed and snake case (`spectrum_peak_hold`), because tables repeat keys.
3. `%@` to `%s`, `%1$@` to `%1$s`, `%d` stays.
4. Escape `&`, `<`, `>`, `'`, `"`, a leading `@` or `?`, and literal `%` in texts with arguments, even where none exists today.
5. Comments become XML comments. `NSMicrophoneUsageDescription` becomes the permission rationale string.
6. Also write `locales_config.xml`; set `android:supportsRtl="true"`.
7. Run in CI with a check that the XML matches the source.

In code: per-app language through `AppCompatDelegate.setApplicationLocales`; format arguments with a Latin-digit locale (`-u-nu-latn`); use ICU `MeasureFormat` for durations; language names from `Locale.getDisplayName(locale)`, list sorted by own name after English, searchable by own and current name (`Features/Settings/SettingsView.swift:69-107`). Texts that say "iPhone" or point to iOS settings need an Android pass in all 46 languages.

## 6. Analytics, privacy, settings, export, files, store

### Umami (`App/Analytics.swift`)

- Self-hosted; endpoint and website id are constants at `:16-17`. The Android app reads them from `gradle.properties` at build time and reports its own host name `audiospectrum.android`.
- Host name is a synthetic value for app traffic (`:20`); use the same or a new one if Android should be separate.
- POST JSON `{"type":"event","payload":{website, hostname, screen:"WxH", language, url, name?, data?}}` (`:81-92`). Response field `cache` is sent back as `x-umami-cache` (`:99-108`). Timeout 10 s, fire and forget.
- **User-Agent matters:** Umami drops bot-like agents silently (`:49-54`). Android needs a phone-like agent ending in `Mobile`, and one live check that the event is stored.
- Opt-out key `analytics_opt_out` (`:21`); debug builds never send (`:33-40`). No device id.
- Screen views on tab change: `/spectrum`, `/loudness`, `/rt60`, `/tuner`, `/generator`.

| Event | Data | Where |
|---|---|---|
| `analysis_start` | mode | `App/RootView.swift:55` |
| `microphone_denied` | | `RootView.swift:52` |
| `language` | code or system | `Features/Settings/SettingsView.swift:97` |
| `share` | screen: spectrum, room, file | `Design/ShareButton.swift:25` |
| `spectrum_mode` | mode: spectrum, bars, scope | `SpectrumModel.swift:45` |
| `spectrum_freeze`, `spectrum_compare`, `spectrum_advice` | | `SpectrumModel.swift:117,129,134` |
| `levels_mode` | level, loudness, file | `Views/LevelsScreen.swift:42` |
| `levels_calibrate` | | `Views/CalibrationSheet.swift:111` |
| `levels_file` | result: done, failed | `LevelsModel.swift:140,144` |
| `rt60_measure` | method: sweep, clap; result: good, rough, failed | `RoomModel.swift:163,167` |
| `rt60_save` | | `RoomModel.swift:201` |
| `tuner_instrument`, `tuner_tone` | instrument | `TunerModel.swift:76,149` |
| `generator_play` | type | `GeneratorModel.swift:72` |

### Privacy

- Sources: switch note `app.statisticsNote`; microphone text in `Info.plist` and `InfoPlist.strings`; policy pages in `AppStore/site-src/texts/<lang>.json`, keys `privacy.*` (12 sections); `PrivacyInfo.xcprivacy` declares only product interaction, not linked, no tracking.
- The policy mentions iPhone settings and the advertising identifier of iOS; it needs an Android version.
- Play Data safety: audio is processed on device and not collected. Declare app interactions, and also language, device type, screen size, OS and app version (the iOS manifest understates this). Optional, not shared, encrypted in transit.

### Settings and stored keys

- Settings: language, theme (4), statistics switch, rate, recommend (shares the site), support, privacy, version (`SettingsView.swift:16-66`).
- Keys: `app_language`, `app_color_scheme`, `last_section`, `analytics_opt_out`, `tuner_reference_a4`, `tuner_instrument`, `tuner_tuning_index`, `tuner_capo`, `tuner_noise_gate`, `spectrum_mode|slow|hold|tilt|gain|range|scope_time|scope_height`, `levels_mode|speed|weighting|target|calibrations`, `room_use|length|width|height`, `generator_kind|shape|output|frequency|sweep_low|sweep_high|sweep_duration|sweep_repeats`, `review_good_moments`, `review_asked_version`.
- Review prompt: after 3 good moments, once per version, 2.5 s later (`App/ReviewPrompt.swift:11-25`). Android: In-App Review API.

### Share, export, files

- `ShareButton` renders a picture at tap time: always light palette, width 600, scale 2, title, date, content, app name (`Design/ShareButton.swift:33-54`). Extras: peak list as text (spectrum), CSV (room). Android: draw to a bitmap, `FileProvider`, `ACTION_SEND_MULTIPLE`.
- File input: any audio or movie (`Views/FileView.swift:27`). Android: Storage Access Framework, `MediaExtractor` plus `MediaCodec`, float output. The iOS multichannel downmix coefficients are the system's and unknown; the test only bounds the result.
- Launch arguments for demo and screenshots: `-demo music|howl|tone|guitar|quiet`, `-demo_state`, `-demo_landscape`, `-last_section`, `-app_language`, `-app_color_scheme` (`Audio/DemoSignal.swift:37-84`). Provide the same through intent extras in debug builds.

### Store listing (`AppStore/`)

- `listing/listing.json`: version, manual release, URL templates with `{lang}`, primary `en-US`, site languages.
- `listing/texts/`: 50 locale files with name, subtitle, keywords, promotionalText, description, whatsNew. `listing/captions/`: 47 locale files with 7 captions (spectrum, advice, level, room, tuner, generator, loudness).
- `site-src/` builds a static site (45 languages plus English, privacy, support, terms); App Store badges and links need Play versions.

| iOS field | Longest now | Google Play field and limit (check in the Console) | Reuse |
|---|---|---|---|
| name | 30 | title, 30 | as is |
| subtitle | 30 | short description, 80 | fits, can be longer |
| description | 3110 | full description, 4000 | edit iPhone and iPad mentions |
| promotionalText | 170 | none | source for short description |
| whatsNew | 1102 | release notes, 500 | rewrite shorter |
| keywords | 100 | none | work words into the description |
| captions | | screenshot text | as is |
| iPhone screenshots | 1320 x 2868 | at most 2:1 | retake on Android |

Also needed: feature graphic 1024 x 500, icon 512 x 512 (from `Assets.xcassets/AppIcon.appiconset`). `tools/store-shots.swift` can frame Android screenshots on a Mac if they are at most 2:1. Play locale codes differ from the App Store ones (for example `iw-IL`, `no-NO`, `es-419`); map them in the upload script and check that Play accepts Odia and Punjabi.

## 7. Tests

Seven unit files, about 1900 lines, plus Xcode template UI tests (nothing to port there). Rates: 48000 unless said.

| Set (`Tests/`) | Reference signals | Key tolerances | Kotlin |
|---|---|---|---|
| `LevelsTests.swift:23` weighting | IEC table 31.5 Hz to 16 kHz for A and C at 44.1, 48, 96 kHz; 125 Hz tone at -10 dBFS | ±0.5 dB, 16 kHz ±1; Z ±0.05 | must |
| `:53` level meter | step, decay, -20 and -40 dB tones, pauses | Fast decay 34.7±0.2 dB/s, Slow 4.34±0.05; burst 0.125 s reads -5.0±0.1; Leq ±0.02..0.05 | must |
| `:137` loudness | EBU Tech 3341 gates and 3342 LRA from stereo 1 kHz steps; 12 kHz at 45° phase; `[1,1]` at the end | LUFS ±0.1; LRA ±1; dBTP ±0.2, end 2.07±0.01 | must |
| `:280` files | WAV, AAC, 5.1 written in the test | file equals live ±0.01; AAC ±0.2; surround -30..-19.9 | must, instrumented |
| `:362` meaning | safe time, hysteresis, targets, number input, calibration keys | exact | must |
| `SpectrumDSPTests.swift:67` levels | sines 20 Hz to 20 kHz, pink noise | sine line ±0.4, band ±0.1; peak frequency ±1 %, level ±0.7; pink bands ±1.5 dB | must |
| `:174` feedback | tones and a growing tone in pink noise, four-partial string | ±2 %; no detection on 30 s of noise, on a string, at 50 Hz | must |
| `:214` advice | +10 dB Q 4 resonance at 160 Hz in pink noise | 160±8 Hz, excess 6.8±1.5, one entry; nothing on plain noise | must |
| `:274-390` scope, range, labels, engine | two-partial waves, squares, noise, 20 Hz to 20 kHz | period ±0.5 % (noisy 1 %); picture ±0.03; first summary ±1 Hz, ±0.7 dB | must |
| `RoomAnalysisTests.swift` | synthetic rooms (`Features/Room/DSP/SyntheticRoom.swift:7-88`): seeded noise, times 0.4, 1, 2 s, noise -75 to -22 dB, delays 0 to 0.2 s, 44.1 kHz | mean of 6 rooms ±3 %; one room ±max(5 %, 3.2σ); per band ±8 %; noisy 10 to 15 % or no number, never a wrong one | must, port the generator first |
| `RoomStoreTests.swift` | fixed measurement | exact CSV text; DIN values ±0.001..1e-9 | must |
| `TunerTests.swift:8` detector | strings B0 to E5 with 3 timbres, stiffness up to 1e-4, noise 0.001; sines MIDI 23..108 | ±1 cent (below 60 Hz ±3); sines ±0.3; demo E2 -7±0.2; no note on noise; under 25 ms | must, use a fixed seed for the phases |
| `TunerTests.swift:103-286` logic, tunings | timed frames | exact rules of 2.12 | must |
| `TunerTests.swift:288` contrast | palettes | accent contrast 4.5:1 | should |
| `GeneratorTests.swift:8` | all signals at -40 and -20 dB; 20 s frequency count | level ±0.1 (pink ±0.6); frequency 1e-5; pink slope ±0.1 dB per octave, band ±0.5; aliases below -90 dB; no sample step above the slope of the tone | must |
| `GeneratorTests.swift:253` | model | exact | must |
| `AudioCoreTests.swift` | ring, pitch names, axis, clicks, number formats, RTL | exact; 445 Hz = 19.56±0.05 cents | must |

Test signal helpers to port exactly, because thresholds depend on them: seeded xorshift white noise, the Kellett pink filter with output x0.11, an RBJ peaking filter (top of `SpectrumDSPTests.swift`).

**Recommended extra, needs one Mac run:** dump golden vectors from iOS (input WAV, output JSON for spectrum columns, bands, levels, LUFS, true peak, RT60 per band, pitch) and compare in Kotlin. This is the only direct proof of equal accuracy. Then compare both phones side by side with one reference meter.

Limits that iOS has not measured on hardware: 2.0 untested on a real phone; 105 dB offset, the self-noise floor of about 35 dBA, feedback thresholds and RT60 deviation factors come from literature. Known behaviour: a 32 kHz headset is silent above 14.7 kHz; the tuner reads an octave up when the fundamental is 26 dB under the 2nd overtone. Single-channel tools take the first channel of a stereo input; loudness uses both.

## 8. Defects of the iPhone code that Android must not repeat

Confirmed by reading the code:
- `LevelsModel.swift`, `recentAverage`: the average for calibration takes readings from before a pause. Count only from the last pause.
- `MeterFeed.swift`, `reset()`: the read position does not move, so sound from before the reset enters the new measurement.
- `Calibration.swift`: the key is model plus input, so a backup carries the offset to another phone of the same model. Exclude calibrations from backup.

Reported by a review, not confirmed. Check each one in the code and do it right on Android:
- the microphone works in file mode (`RootView.swift:13`);
- a deleted room stays in the comparison (`RoomScreen.swift:32`);
- the tuner keeps the old note when the string changes (`TunerModel.swift:208`);
- the loudness chart loses the end of a long file (`LoudnessHistogram.swift:83`);
- the sweep level scale is wrong with a wired speaker (`LevelStrip.swift:20`);
- the Arabic decimal sign in the generator (`GeneratorModel.swift:147`);
- the check of translations does not see a language that is missing whole (`tools/l10n.py:81`).

Before calibration the sound level is shown as approximate: microphones of Android phones differ much more than those of iPhones, and the 105 dB offset is not carried over.

## 9. Rules

### Rules for a public repository

- No analytics endpoint or website id, no signing keystore or passwords, no server addresses, no people's names or emails in code, headers, commits or docs. Keep them in `local.properties` and CI secrets, and add these to `.gitignore` in the first commit.
- The iOS project rules apply to Android too (iOS `CLAUDE.md`): no third-party SDKs for tracking, anonymous statistics with a switch, sound never recorded or sent, everything works with the built-in microphone, no spectrogram (removed on purpose), do not use the volume buttons. The licence of the iOS code is MIT.
