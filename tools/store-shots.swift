//  store-shots.swift - App Store pictures from plain screenshots.
//
//  swiftc -O -parse-as-library tools/store-shots.swift -o /tmp/store-shots && /tmp/store-shots jobs.json
//
//  jobs.json: [{"raw": "in.png", "out": "out.png", "title": "See every frequency", "index": 0, "count": 6,
//               "rtl": false, "language": "en"}]
//  The canvas has the size of the screenshot. One spectrum of straight bars runs behind the whole row of pictures, from
//  copper at 20 Hz in the first to steel at 20 kHz in the last, so that the gallery in the store reads as one band of sound.

import AppKit
import SwiftUI

struct Job: Decodable {
    let raw, out, title, language: String
    let index, count: Int
    let rtl: Bool
}

/// `Palette.metal` of the app.
let metal: [UInt32] = [0xCF8D65, 0xD39E79, 0xD6AD8D, 0xD5B9A0, 0xD0C1B2, 0xAFC7DB, 0xA1C4E0, 0x91BCE0, 0x7EB1DD, 0x6AA4D7]

extension Color {
    init(_ hex: UInt32) {
        self.init(.sRGB, red: Double(hex >> 16 & 0xFF) / 255, green: Double(hex >> 8 & 0xFF) / 255, blue: Double(hex & 0xFF) / 255)
    }

    /// The colour at `place`, 0...1 of the whole row.
    init(metal place: Double) {
        let p = min(max(place, 0), 1) * Double(metal.count - 1), i = min(Int(p), metal.count - 2), t = p - Double(i)
        func channel(_ shift: UInt32) -> Double {
            (Double(metal[i] >> shift & 0xFF) * (1 - t) + Double(metal[i + 1] >> shift & 0xFF) * t) / 255
        }
        self.init(.sRGB, red: channel(16), green: channel(8), blue: channel(0))
    }
}

/// Height 0...1 of the band at `x`, counted in pictures from the first one.
func hill(_ x: Double) -> Double {
    let peaks: [(Double, Double, Double)] = [
        (0.10, 0.62, 0.10), (0.42, 0.98, 0.13), (0.80, 0.70, 0.09), (1.18, 0.90, 0.12), (1.60, 0.60, 0.10), (1.93, 0.95, 0.12),
        (2.35, 0.74, 0.10), (2.72, 0.98, 0.13), (3.10, 0.62, 0.09), (3.48, 0.92, 0.12), (3.90, 0.72, 0.10), (4.27, 0.98, 0.12),
        (4.66, 0.66, 0.10), (5.05, 0.88, 0.12), (5.46, 0.96, 0.12), (5.85, 0.64, 0.10), (6.25, 0.92, 0.12), (6.70, 0.80, 0.12)]
    return min(1, 0.16 + peaks.reduce(0) { $0 + $1.1 * 0.84 * exp(-pow((x - $1.0) / $1.2, 2)) })
}

/// The bars of one picture. `rise` is the part of the height where they differ, below it they stand side by side.
struct Bars: View {
    let index, count: Int
    let rise: Double

    var body: some View {
        Canvas { context, area in
            let bars = 7, step = area.width / Double(bars), gap = step * 0.22
            for bar in 0..<bars {
                let x = Double(index) + (Double(bar) + 0.5) / Double(bars), top = rise * (1 - hill(x))
                let rect = CGRect(x: step * Double(bar) + gap / 2, y: top, width: step - gap, height: area.height - top)
                context.fill(Path(rect), with: .color(Color(metal: x / Double(count))))
            }
        }
    }
}

struct Picture: View {
    let job: Job
    let image: NSImage
    let size: CGSize

    /// Letters of these scripts hang far below the line: at the usual step the lines touch and the last one is cut.
    private var tall: Bool { ["te", "kn", "ml", "or"].contains(job.language) }
    private var tablet: Bool { size.width / size.height > 0.6 }
    private var deviceWidth: Double { size.width * (tablet ? 0.80 : 0.835) }
    private var deviceTop: Double { size.height * (tablet ? 0.215 : 0.243) }
    private var titleHeight: Double { deviceTop - size.height * (tablet ? 0.085 : 0.095) }

    var body: some View {
        ZStack(alignment: .top) {
            Color(0x111214)
            Bars(index: job.rtl ? job.count - 1 - job.index : job.index, count: max(job.count, 1), rise: size.height * 0.26)
            .frame(height: size.height * 1.1 - deviceTop)
            .offset(y: deviceTop - size.height * 0.075)
            Text(job.title)
                .font(.system(size: size.width * (tablet ? 0.062 : 0.088) * (tall ? 0.86 : 1), weight: .bold))
                .typesettingLanguage(.init(identifier: job.language))
                .lineSpacing(size.width * (tall ? 0.02 : 0.002))
                .foregroundStyle(Color(0xF3F3F1))
                .multilineTextAlignment(.center)
                .lineLimit(2)
                .minimumScaleFactor(0.55)
                .padding(.horizontal, size.width * 0.06)
                .frame(width: size.width, height: titleHeight - size.height * 0.035)
                .offset(y: size.height * 0.035)
            Image(nsImage: image)
                .resizable()
                .interpolation(.high)
                .frame(width: deviceWidth, height: deviceWidth * size.height / size.width)
                .clipShape(RoundedRectangle(cornerRadius: size.width * (tablet ? 0.012 : 0.03), style: .continuous))
                .shadow(color: .black.opacity(0.55), radius: size.width * 0.03, y: size.width * 0.01)
                .offset(y: deviceTop)
        }
        .frame(width: size.width, height: size.height, alignment: .top)
        .clipped()
        .environment(\.layoutDirection, job.rtl ? .rightToLeft : .leftToRight)
        .environment(\.locale, Locale(identifier: job.language))
        .environment(\.colorScheme, .dark)
    }
}

@main
struct Main {
    @MainActor static func main() throws {
        let jobs = try JSONDecoder().decode([Job].self, from: Data(contentsOf: URL(fileURLWithPath: CommandLine.arguments[1])))
        for job in jobs {
            try autoreleasepool {
                guard let data = FileManager.default.contents(atPath: job.raw), let rep = NSBitmapImageRep(data: data) else {
                    print("no picture", job.raw); exit(1)
                }
                let size = CGSize(width: rep.pixelsWide, height: rep.pixelsHigh)
                let image = NSImage(size: size)
                image.addRepresentation(rep)
                let renderer = ImageRenderer(content: Picture(job: job, image: image, size: size))
                renderer.scale = 1
                renderer.isOpaque = true
                guard let cg = renderer.cgImage else { print("no render", job.out); exit(1) }
                // App Store Connect refuses pictures with transparency.
                let flat = CGContext(data: nil, width: cg.width, height: cg.height, bitsPerComponent: 8, bytesPerRow: 0,
                                     space: CGColorSpace(name: CGColorSpace.sRGB)!, bitmapInfo: CGImageAlphaInfo.noneSkipLast.rawValue)!
                flat.draw(cg, in: CGRect(origin: .zero, size: size))
                let png = NSBitmapImageRep(cgImage: flat.makeImage()!).representation(using: .png, properties: [:])!
                try FileManager.default.createDirectory(at: URL(fileURLWithPath: job.out).deletingLastPathComponent(), withIntermediateDirectories: true)
                try png.write(to: URL(fileURLWithPath: job.out))
            }
        }
        print("\(jobs.count) pictures")
    }
}
