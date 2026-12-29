//  Needle.swift
//  AudioSpectrumPro

import Foundation

/// A critically damped pointer: as quick as possible without swinging past the value, like that of a good meter.
struct Needle {
    private(set) var position = 0.0
    private var velocity = 0.0
    private var time: Double?
    /// 1/s. The needle covers 95 % of a step in 4.7 / stiffness = 0.3 s.
    private let stiffness = 15.0

    /// Exact solution of the motion, so the frame rate does not change it.
    mutating func move(to goal: Double, at now: Double) {
        guard let time else { self.time = now; position = goal; return }
        let step = min(max(now - time, 0), 0.25)
        self.time = now
        let distance = position - goal
        let push = velocity + stiffness * distance
        let decay = exp(-stiffness * step)
        position = goal + (distance + push * step) * decay
        velocity = (velocity - stiffness * push * step) * decay
    }
}
