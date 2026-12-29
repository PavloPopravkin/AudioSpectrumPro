//  ReviewPrompt.swift
//  AudioSpectrumPro

import StoreKit
import UIKit

/// Asks for a rating after the app has been useful several times, at most once per version.
@MainActor
enum ReviewPrompt {
    /// Call when something just worked: a room was measured, a file was analysed, all strings are in tune.
    static func goodMoment() {
        let defaults = UserDefaults.standard
        let version = Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? ""
        let count = defaults.integer(forKey: "review_good_moments") + 1
        defaults.set(count, forKey: "review_good_moments")
        guard count >= 3, defaults.string(forKey: "review_asked_version") != version, !DemoSignal.requested else { return }
        Task {
            // Let the person see the result first.
            try? await Task.sleep(nanoseconds: 2_500_000_000)
            guard let scene = UIApplication.shared.connectedScenes.first(where: { $0.activationState == .foregroundActive })
                    as? UIWindowScene else { return }
            defaults.set(version, forKey: "review_asked_version")
            SKStoreReviewController.requestReview(in: scene)
        }
    }
}
