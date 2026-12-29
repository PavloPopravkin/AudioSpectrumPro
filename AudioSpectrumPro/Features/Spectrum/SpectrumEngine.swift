//  SpectrumEngine.swift
//  AudioSpectrumPro

import Foundation

/// Everything the chart draws. Levels are dBFS as measured: tilt, sensitivity and range are applied while drawing.
struct SpectrumFrame {
    /// One value per column of `SpectrumLine`.
    var line = [Float](repeating: Decibel.silence, count: SpectrumLine.columns)
    /// The slow average of the same curve, the source of a reference.
    var average = [Float](repeating: Decibel.silence, count: SpectrumLine.columns)
    var hold = [Float](repeating: Decibel.silence, count: SpectrumLine.columns)
    var bands = [Float](repeating: Decibel.silence, count: ThirdOctave.count)
    var bandAverage = [Float](repeating: Decibel.silence, count: ThirdOctave.count)
    var bandMarks = [Float](repeating: Decibel.silence, count: ThirdOctave.count)
    var wave = Oscilloscope.Wave()
    /// Upper ends of the automatic ranges in dB.
    var lineTop = 0.0
    var bandTop = 0.0
    /// The same for the wave, as an amplitude.
    var waveTop = 1.0
    /// When the first frame came; the chart grows in from there.
    var began: Date?

    /// Level of a curve at a frequency. The best of three columns, because a tone is one column wide.
    static func level(of values: [Float], at hz: Double) -> Double {
        let column = min(max(Int((FrequencyScale.position(hz) * Double(values.count - 1)).rounded()), 0), values.count - 1)
        return Double(values[max(column - 1, 0)...min(column + 1, values.count - 1)].max() ?? Decibel.silence)
    }
}

/// What is said in words and numbers a few times a second.
struct SpectrumSummary: Equatable {
    var strongest: SpectrumPeak?
    /// Strongest first.
    var peaks: [SpectrumPeak] = []
    var loudestBand: Int?
    var advice: [Advice] = []
    var feedback: Double?
    /// Frequency of the wave, if it repeats.
    var tone: Double?
    var isClipping = false
}

/// The choices of the person that the analysis has to know.
struct SpectrumOptions: Equatable {
    var isSlow = false
    var holdsPeaks = false
    var isFrozen = false
    /// Added to every shown level; only the automatic range needs it here.
    var gain = 0.0
    var isTilted = false
    /// Seconds per screen, nil = from the period of the wave.
    var scopeSpan: Double?
}

/// Runs on the analysis queue: reads the newest sound, updates the picture 60 times and the summary 8 times a second.
final class SpectrumEngine {
    private enum Pace {
        static let summary = 0.125
        static let period = 0.1
    }

    private let ring: SampleRing
    private let options: LiveBox<SpectrumOptions>
    private let frame: LiveBox<SpectrumFrame>
    private let report: (SpectrumSummary) -> Void

    private let analyzer: SpectrumAnalyzer
    private let shownLine: SpectrumLine
    private let slowLine: SpectrumLine
    private let bandBank: BandBank
    private let feedback: FeedbackDetector
    private let scope = Oscilloscope()
    private let periodFinder = PeriodFinder()
    private var resonances: ResonanceFinder
    private var advice = AdviceList()
    private var steadyPeak = SteadyPeak()
    private var summary = SpectrumSummary()

    private var samples = [Float](repeating: 0, count: SpectrumAnalyzer.longSize)
    private var end = 0
    private var untilFeedback = 0
    private var untilSummary = 0.0
    private var untilPeriod = 0.0
    private var clippedFor = 0.0
    private var span = 0.02
    private var wasHolding = false

    private var line = [Float](repeating: Decibel.silence, count: SpectrumLine.columns)
    private var hold = [Float](repeating: Decibel.silence, count: SpectrumLine.columns)
    private var bands = [Float](repeating: Decibel.silence, count: ThirdOctave.count)
    private var bandAverage = [Float](repeating: Decibel.silence, count: ThirdOctave.count)
    private var marks = [Float](repeating: Decibel.silence, count: ThirdOctave.count)
    private var markAges = [Double](repeating: 0, count: ThirdOctave.count)
    /// 10 log10(f / 1 kHz): 3 dB per octave.
    private let tilt: [Float] = (0..<SpectrumLine.columns).map { Float(SpectrumRange.tilt(at: FrequencyScale.hz(Double($0) / Double(SpectrumLine.columns - 1)))) }
    private var lineTop = SteadyTop(steps: SpectrumRange.steps, margin: 5)
    private var bandTop = SteadyTop(steps: SpectrumRange.steps, margin: 5)
    private var waveTop = SteadyTop(steps: [0.001, 0.002, 0.005, 0.01, 0.02, 0.05, 0.1, 0.2, 0.5, 1].map { 20 * log10($0) }, margin: 1)
    private var isFirst = true

    init(ring: SampleRing, sampleRate: Double, options: LiveBox<SpectrumOptions>, frame: LiveBox<SpectrumFrame>,
         report: @escaping (SpectrumSummary) -> Void) {
        self.ring = ring
        self.options = options
        self.frame = frame
        self.report = report
        analyzer = SpectrumAnalyzer(sampleRate: sampleRate)
        shownLine = SpectrumLine(analyzer: analyzer)
        slowLine = SpectrumLine(analyzer: analyzer)
        bandBank = BandBank(edges: (0..<ThirdOctave.count).map(ThirdOctave.edges), analyzer: analyzer)
        feedback = FeedbackDetector(sampleRate: sampleRate)
        resonances = ResonanceFinder(analyzer: analyzer)
    }

    func tick() {
        let options = options.value
        guard !options.isFrozen else { return }
        let newEnd = ring.latest(into: &samples)
        // Half a picture would show bass notes too quiet, so the first frame waits for a third of a second of sound.
        guard newEnd >= SpectrumAnalyzer.longSize, newEnd > end else { return }
        let fresh = min(newEnd - end, 1 << 20)
        end = newEnd
        let elapsed = min(Double(fresh) / analyzer.sampleRate, 0.1)

        analyzer.process(samples, fresh: isFirst ? 800 : fresh)
        updateLine(options, elapsed)
        updateBands(options, elapsed)
        updateWave(options, elapsed)
        updateFeedback(fresh)
        noteClipping(fresh, elapsed)
        publish()

        untilSummary -= elapsed
        if untilSummary <= 0 {
            untilSummary = Pace.summary
            summarize(elapsed: Pace.summary)
            report(summary)
        }
        isFirst = false
    }

    /// Hands over the words that belong to the last picture, when it is frozen.
    func summarizeNow(_ answer: (SpectrumSummary) -> Void) {
        guard !isFirst else { return }
        summarize(elapsed: 0)
        answer(summary)
    }

    // MARK: - Picture

    private func updateLine(_ options: SpectrumOptions, _ elapsed: Double) {
        shownLine.update(from: options.isSlow ? analyzer.slow : analyzer.fast)
        slowLine.update(from: analyzer.slow)
        Self.follow(&line, shownLine.values, rise: 0.03, fall: 0.12, elapsed: isFirst ? .infinity : elapsed)

        let startsHolding = options.holdsPeaks && !wasHolding
        wasHolding = options.holdsPeaks
        var peak = Float(Decibel.silence)
        for column in line.indices {
            if options.holdsPeaks { hold[column] = startsHolding ? line[column] : max(hold[column], line[column]) }
            peak = max(peak, line[column] + (options.isTilted ? tilt[column] : 0))
        }
        lineTop.update(peak: Double(peak) + options.gain, elapsed: elapsed)
    }

    private func updateBands(_ options: SpectrumOptions, _ elapsed: Double) {
        let average = options.isSlow ? analyzer.slow : analyzer.fast
        var peak = Decibel.silence
        for band in bands.indices {
            let level = Decibel.level(power: bandBank.power(band, in: average))
            bandAverage[band] = Decibel.level(power: bandBank.power(band, in: analyzer.slow))
            let time = level > bands[band] ? 0.03 : 0.3
            bands[band] = isFirst ? level : bands[band] + Float(1 - exp(-elapsed / time)) * (level - bands[band])
            peak = max(peak, bands[band])
            // A mark waits for a second and a half and then sinks by 20 dB per second.
            markAges[band] += elapsed
            if !options.holdsPeaks && markAges[band] > 1.5 { marks[band] -= Float(20 * elapsed) }
            if bands[band] >= marks[band] { marks[band] = bands[band]; markAges[band] = 0 }
        }
        bandTop.update(peak: Double(peak) + options.gain, elapsed: elapsed)
    }

    private func updateWave(_ options: SpectrumOptions, _ elapsed: Double) {
        untilPeriod -= elapsed
        if untilPeriod <= 0 {
            untilPeriod = Pace.period
            summary.tone = periodFinder.frequency(of: samples, sampleRate: analyzer.sampleRate)
        }
        span = options.scopeSpan ?? ScopeTime.automatic(for: summary.tone, now: span)
        scope.capture(samples, span: span, sampleRate: analyzer.sampleRate)
        waveTop.update(peak: 20 * log10(Double(max(scope.wave.peak, 1e-6))), elapsed: elapsed)
    }

    private func publish() {
        frame.update { frame in
            Self.copy(line, into: &frame.line)
            Self.copy(slowLine.values, into: &frame.average)
            Self.copy(hold, into: &frame.hold)
            Self.copy(bands, into: &frame.bands)
            Self.copy(bandAverage, into: &frame.bandAverage)
            Self.copy(marks, into: &frame.bandMarks)
            frame.wave.count = scope.wave.count
            frame.wave.start = scope.wave.start
            frame.wave.step = scope.wave.step
            frame.wave.span = scope.wave.span
            frame.wave.peak = scope.wave.peak
            Self.copy(scope.wave.values, into: &frame.wave.values)
            frame.lineTop = lineTop.value
            frame.bandTop = bandTop.value
            frame.waveTop = pow(10, waveTop.value / 20)
            if isFirst { frame.began = Date() }
        }
    }

    /// Copies into the storage that is already there instead of making a new array for every picture.
    private static func copy(_ source: [Float], into target: inout [Float]) {
        target.withUnsafeMutableBufferPointer { target in
            source.withUnsafeBufferPointer { source in _ = target.update(fromContentsOf: source) }
        }
    }

    /// Moves every value towards its goal, faster up than down.
    private static func follow(_ values: inout [Float], _ goals: [Float], rise: Double, fall: Double, elapsed: Double) {
        let up = Float(1 - exp(-elapsed / rise)), down = Float(1 - exp(-elapsed / fall))
        for index in values.indices {
            let way = goals[index] - values[index]
            values[index] += way * (way > 0 ? up : down)
        }
    }

    // MARK: - Words

    private func updateFeedback(_ fresh: Int) {
        untilFeedback -= fresh
        guard untilFeedback <= 0 else { return }
        untilFeedback += FeedbackDetector.hop
        if untilFeedback < 0 { untilFeedback = FeedbackDetector.hop }
        feedback.add(analyzer.newest)
    }

    private func noteClipping(_ fresh: Int, _ elapsed: Double) {
        clippedFor -= elapsed
        for index in max(samples.count - fresh, 0)..<samples.count where abs(samples[index]) >= Oscilloscope.clipping {
            clippedFor = 1
            break
        }
    }

    /// Like the strongest tone, it changes only for a band that is clearly louder.
    private func updateLoudestBand() {
        guard let loudest = bands.indices.max(by: { bands[$0] < bands[$1] }) else { return }
        if let now = summary.loudestBand, bands[loudest] < bands[now] + 2 { return }
        summary.loudestBand = loudest
    }

    private func summarize(elapsed: Double) {
        steadyPeak.update(PeakFinder.find(in: shownLine))
        // The list and the names on a frozen picture come from the calm curve, as long as the tone still sounds.
        summary.peaks = PeakFinder.find(in: slowLine, excess: PeakFinder.calmExcess).compactMap { peak in
            let level = SpectrumFrame.level(of: line, at: peak.hz)
            return level > peak.level - 10 ? SpectrumPeak(hz: peak.hz, level: level) : nil
        }
        summary.strongest = steadyPeak.current
        updateLoudestBand()
        if elapsed > 0 { advice.update(resonances.find(in: analyzer.slow), elapsed: elapsed) }
        summary.advice = advice.shown
        // The detector works with wide steps; the name of the tone comes from the finer curve.
        summary.feedback = feedback.frequency.map { hz in summary.peaks.first { abs(log2($0.hz / hz)) < 1.0 / 12 }?.hz ?? hz }
        summary.isClipping = clippedFor > 0
    }
}

/// Seconds per screen of the oscilloscope.
enum ScopeTime {
    static let choices = [0.005, 0.01, 0.02, 0.05, 0.1]

    /// About three periods. The present choice stays as long as it still shows the wave well.
    static func automatic(for tone: Double?, now: Double) -> Double {
        guard let tone, !(1.8...7).contains(now * tone) else { return now }
        return choices.first { $0 * tone >= 2.5 } ?? 0.1
    }
}

/// The levels between the lower and the upper end of the chart.
enum SpectrumRange: String, CaseIterable {
    case automatic, loud, wide, middle, quiet

    /// Ends an automatic range can choose.
    static let steps = stride(from: -60.0, through: 40, by: 10).map { $0 }
    /// A band collects more noise than a line, so less of the range under it stays empty.
    static func automaticSpan(_ mode: SpectrumMode) -> Double { mode == .bars ? 50 : 60 }

    var fixed: ClosedRange<Double>? {
        switch self {
        case .automatic: return nil
        case .loud:      return -60...0
        case .wide:      return -90...0
        case .middle:    return -100...(-30)
        case .quiet:     return -120...(-50)
        }
    }

    /// 3 dB per octave, 0 at 1 kHz.
    static func tilt(at hz: Double) -> Double { 10 * log10(hz / 1_000) }
}
