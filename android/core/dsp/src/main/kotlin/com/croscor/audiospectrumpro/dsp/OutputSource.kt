package com.croscor.audiospectrumpro.dsp

/** Something that makes sound through `AudioHub.play`. */
interface OutputSource {
    /**
     * Fills the first [frames] values of both channels. Returns false once there is nothing more to play; the hub then
     * lets the source go. Runs on the audio thread: no allocation, no waiting, phase in `Double`.
     */
    fun render(left: FloatArray, right: FloatArray, frames: Int, sampleRate: Double): Boolean

    /** Asks for an ending without a click: fade out within about 30 ms, then return false from [render]. */
    fun finish()
}

/** The place on the audio thread where sources sit. The one that leaves fades out under the one that comes in. */
class OutputSlot {
    private val lock = Any()
    private var current: OutputSource? = null
    private var leaving: OutputSource? = null
    private val spareLeft = FloatArray(MAX_FRAMES)
    private val spareRight = FloatArray(MAX_FRAMES)

    val isActive get() = synchronized(lock) { current != null || leaving != null }

    /** Null = silence after the fade. */
    fun put(source: OutputSource?) {
        val old = synchronized(lock) {
            if (current === source) return
            current.also {
                if (it != null) leaving = it
                current = source
            }
        }
        // Outside the lock: the audio thread waits for it.
        old?.finish()
    }

    /** For an output that stands still: nobody would play the fade. */
    fun clear() {
        put(null)
        synchronized(lock) { leaving = null }
    }

    /** Writes over the first [frames] values, at most [MAX_FRAMES]. False = silence. */
    fun render(left: FloatArray, right: FloatArray, frames: Int, sampleRate: Double): Boolean {
        left.fill(0f, 0, frames)
        right.fill(0f, 0, frames)
        if (frames > MAX_FRAMES) return false
        synchronized(lock) {
            var isAudible = false
            val playing = current
            if (playing != null) {
                isAudible = playing.render(left, right, frames, sampleRate)
                if (!isAudible) current = null
            }
            val fading = leaving
            if (fading != null) {
                spareLeft.fill(0f, 0, frames)
                spareRight.fill(0f, 0, frames)
                if (fading.render(spareLeft, spareRight, frames, sampleRate)) {
                    for (i in 0 until frames) { left[i] += spareLeft[i]; right[i] += spareRight[i] }
                    isAudible = true
                } else {
                    leaving = null
                }
            }
            return isAudible
        }
    }

    companion object {
        const val MAX_FRAMES = 8192
    }
}
