package com.croscor.audiospectrumpro.data

/** Decides when to ask for a rating: after the app has been useful three times, and once per version. */
class ReviewCounter(private val settings: Settings, private val version: String) {
    /** Call when something just worked: a room was measured, a file was analysed, all strings are in tune. True = ask now. */
    fun goodMoment(): Boolean {
        settings.goodMoments.value++
        return settings.goodMoments.value >= 3 && settings.reviewAskedVersion.value != version
    }

    /** The question was shown. */
    fun asked() { settings.reviewAskedVersion.value = version }
}
