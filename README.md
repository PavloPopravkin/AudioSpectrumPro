# Audio Spectrum Pro

A measuring kit for sound on iPhone and iPad: spectrum analyzer, sound level and loudness meter, room reverberation, tuner and tone generator. For people who run live sound, play an instrument, or want to know what a room does to a voice.

[App Store](https://apps.apple.com/app/id6780856025) · [Website](https://audiospectrum.croscor.com)

## What it measures

| Tab | What it does |
|---|---|
| Spectrum | Narrowband spectrum 20 Hz to 20 kHz, 31 third-octave bands, oscilloscope, frozen picture, comparison with a reference curve, advice for the equalizer |
| Levels | Sound level in dBA, dBC and dBZ with calibration and exposure time, loudness by EBU R 128 with true peak, analysis of a finished file |
| Room | Reverberation time RT60 per octave band from a sweep, a clap or a balloon |
| Tuner | Guitar, bass, ukulele, violin and others, down to B0, with a tone for every string |
| Generator | Tone, sweep, pink and white noise |

Everything is calculated on the device. Sound is never recorded or sent anywhere. The app sends anonymous statistics of screens and features, with a switch in Settings.

## Code

Swift and SwiftUI, AVAudioEngine, Accelerate. iOS 16.2 and later. No third-party packages. 46 interface languages.

The layout of the code, the rules for screens and the way sound flows through the app are in [docs/v2.md](docs/v2.md). Why things are the way they are: [DECISIONS.md](DECISIONS.md) (in Russian).

Open `AudioSpectrumPro.xcodeproj`, run the `AudioSpectrumPro` scheme. In a debug build the launch argument `-demo music` replaces the microphone with a synthetic signal, so the app is usable in the simulator.

## License

MIT
