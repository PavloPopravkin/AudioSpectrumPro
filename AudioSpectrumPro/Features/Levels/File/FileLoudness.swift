//  FileLoudness.swift
//  AudioSpectrumPro

import AVFoundation

/// The loudness of one finished audio or video file.
struct FileLoudness {
    var name: String
    var duration: Double
    var sampleRate: Double
    /// Channels in the file; more than two are mixed to stereo before measuring.
    var channels: Int
    var integrated: Double
    var truePeak: Double
    var range: Double?
    var loudestShortTerm: Double?
    var timeline: LoudnessTimeline
}

enum FileLoudnessError: Error {
    case unreadable, noSound, protected, silent
}

extension FileLoudness {
    /// Reads the file block by block on the thread of the caller's task, many times faster than it plays.
    /// `progress` gets 0...1. Throws `FileLoudnessError` or `CancellationError`.
    static func measure(_ url: URL, progress: @escaping @Sendable (Double) -> Void) async throws -> FileLoudness {
        do {
            return try await read(url, progress: progress)
        } catch let error as FileLoudnessError {
            throw error
        } catch is CancellationError {
            throw CancellationError()
        } catch let error as AVError where error.code == .contentIsProtected || error.code == .contentIsNotAuthorized {
            throw FileLoudnessError.protected
        } catch {
            throw FileLoudnessError.unreadable
        }
    }

    private static func read(_ url: URL, progress: @escaping @Sendable (Double) -> Void) async throws -> FileLoudness {
        let isScoped = url.startAccessingSecurityScopedResource()
        defer { if isScoped { url.stopAccessingSecurityScopedResource() } }

        let asset = AVURLAsset(url: url)
        if try await asset.load(.hasProtectedContent) { throw FileLoudnessError.protected }
        guard let track = try await asset.loadTracks(withMediaType: .audio).first else { throw FileLoudnessError.noSound }
        let expected = try await asset.load(.duration).seconds
        let channels = try await track.load(.formatDescriptions).first?.audioStreamBasicDescription
            .map { Int($0.mChannelsPerFrame) } ?? 2

        var settings: [String: Any] = [
            AVFormatIDKey: kAudioFormatLinearPCM,
            AVLinearPCMBitDepthKey: 32,
            AVLinearPCMIsFloatKey: true,
            AVLinearPCMIsBigEndianKey: false,
            AVLinearPCMIsNonInterleaved: false
        ]
        if channels > 2 { settings[AVNumberOfChannelsKey] = 2 }
        let output = AVAssetReaderTrackOutput(track: track, outputSettings: settings)
        output.alwaysCopiesSampleData = false
        let reader = try AVAssetReader(asset: asset)
        guard reader.canAdd(output) else { throw FileLoudnessError.unreadable }
        reader.add(output)
        guard reader.startReading() else { throw reader.error ?? FileLoudnessError.unreadable }
        defer { reader.cancelReading() }

        var meter: LoudnessMeter?
        var sampleRate = 0.0
        var frames = 0
        var reported = 0.0
        /// Nil at the end of the file. The pool frees the buffers at once: a film has many thousands.
        func nextBlock() throws -> AudioBlock? {
            try autoreleasepool {
                while let buffer = output.copyNextSampleBuffer() {
                    if let block = try AudioBlock(buffer) { return block }
                }
                return nil
            }
        }
        while let block = try nextBlock() {
            try Task.checkCancellation()
            let current = meter ?? LoudnessMeter(sampleRate: block.sampleRate, channels: block.channels.count)
            meter = current
            sampleRate = block.sampleRate
            current.process(block.channels)
            frames += block.channels[0].count
            let share = expected > 0 ? min(Double(frames) / sampleRate / expected, 1) : 0
            if share - reported >= 0.01 {
                reported = share
                progress(share)
            }
        }
        if reader.status == .failed { throw reader.error ?? FileLoudnessError.unreadable }

        meter?.finish()
        guard let reading = meter?.reading else { throw FileLoudnessError.noSound }
        guard let integrated = reading.integrated, let truePeak = reading.truePeak else { throw FileLoudnessError.silent }
        return FileLoudness(name: url.deletingPathExtension().lastPathComponent, duration: Double(frames) / sampleRate,
                            sampleRate: sampleRate, channels: channels, integrated: integrated, truePeak: truePeak,
                            range: reading.range, loudestShortTerm: reading.loudestShortTerm, timeline: reading.timeline)
    }
}

/// One decoded buffer as separate channels.
private struct AudioBlock {
    let channels: [[Float]]
    let sampleRate: Double

    init?(_ buffer: CMSampleBuffer) throws {
        guard let format = buffer.formatDescription?.audioStreamBasicDescription, let data = buffer.dataBuffer else { return nil }
        let count = Int(format.mChannelsPerFrame), frames = buffer.numSamples
        guard count > 0, frames > 0, format.mSampleRate > 0 else { return nil }
        var interleaved = [Float](repeating: 0, count: frames * count)
        try interleaved.withUnsafeMutableBytes { try data.copyDataBytes(to: $0) }
        sampleRate = format.mSampleRate
        channels = (0..<count).map { channel in
            stride(from: channel, to: interleaved.count, by: count).map { interleaved[$0] }
        }
    }
}
