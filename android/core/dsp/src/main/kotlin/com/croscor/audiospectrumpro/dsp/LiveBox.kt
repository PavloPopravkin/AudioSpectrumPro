package com.croscor.audiospectrumpro.dsp

/**
 * A value that changes many times a second. An analysis thread writes it, a drawing reads it. It is not observable on
 * purpose: a state that changes 60 times a second would rebuild the whole screen instead of one drawing.
 *
 * Put a new object in for every frame and do not change it afterwards: the drawing may still be reading the last one.
 */
class LiveBox<T>(value: T) {
    @Volatile var value: T = value
}
