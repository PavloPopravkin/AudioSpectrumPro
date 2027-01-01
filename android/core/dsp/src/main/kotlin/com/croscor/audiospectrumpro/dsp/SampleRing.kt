package com.croscor.audiospectrumpro.dsp

/**
 * The last seconds of microphone sound at the rate of the hardware. Everything reads the first channel; the second one is
 * kept beside it for the loudness of a stereo mixer on a USB interface.
 *
 * One writer, the capture thread, and any number of readers. The lock is held only for a copy of a few microseconds.
 * The capture thread has a system buffer of a tenth of a second behind it, so a short wait never costs a sample.
 * Positions count the samples since launch and only grow; a reader keeps its own place, see [RingReader].
 */
class SampleRing(val capacity: Int) {
    private val mask = capacity - 1
    private val first = FloatArray(capacity)
    /** Old sound while the input has only one channel: ask `AudioHub.channels` first. */
    private val second = FloatArray(capacity)
    private val lock = Any()
    private var head = 0L

    init { require(capacity > 0 && capacity and mask == 0) { "$capacity is not a power of two" } }

    /** Position after the newest sample. */
    val end: Long get() = synchronized(lock) { head }

    fun write(samples: FloatArray, count: Int = samples.size, second: FloatArray? = null) {
        if (count !in 1..capacity) return
        synchronized(lock) {
            put(samples, this.first, count)
            if (second != null) put(second, this.second, count)
            head += count
        }
    }

    /**
     * Turns everything heard so far into silence, when the next sound comes at another rate: read together, the old part
     * would have the wrong pitch. Positions stay as they are.
     */
    fun hush() = synchronized(lock) { first.fill(0f); second.fill(0f) }

    /**
     * Copies the newest `into.size` samples, oldest first. Before enough sound has arrived the front is silence.
     * Returns the position after the newest copied sample.
     */
    fun latest(into: FloatArray): Long {
        require(into.size <= capacity)
        return synchronized(lock) {
            val start = head - into.size
            val silent = (-start).coerceIn(0, into.size.toLong()).toInt()
            into.fill(0f, 0, silent)
            copy(first, start + silent, into, silent, into.size - silent)
            head
        }
    }

    /** Fills [reader] from its position on. */
    internal fun serve(reader: RingReader) = synchronized(lock) {
        val start = maxOf(reader.position, head - capacity)
        val count = minOf(head - start, reader.first.size.toLong()).toInt()
        copy(first, start, reader.first, 0, count)
        reader.second?.let { copy(second, start, it, 0, count) }
        reader.count = count
        reader.position = start + count
    }

    private fun put(samples: FloatArray, storage: FloatArray, count: Int) {
        val start = (head and mask.toLong()).toInt()
        val part = minOf(count, capacity - start)
        samples.copyInto(storage, start, 0, part)
        samples.copyInto(storage, 0, part, count)
    }

    private fun copy(storage: FloatArray, position: Long, into: FloatArray, offset: Int, count: Int) {
        val start = (position and mask.toLong()).toInt()
        val part = minOf(count, capacity - start)
        storage.copyInto(into, offset, start, start + part)
        storage.copyInto(into, offset + part, 0, count - part)
    }
}

/**
 * The place of one reader that needs every sample. It starts at the newest one and belongs to one thread.
 *
 *     val lost = reader.read()
 *     for (i in 0 until reader.count) use(reader.first[i])
 */
class RingReader(private val ring: SampleRing, limit: Int = 1 shl 16, isStereo: Boolean = false) {
    val first = FloatArray(minOf(limit, ring.capacity))
    val second: FloatArray? = if (isStereo) FloatArray(first.size) else null

    /** How many values of [first] and [second] the last [read] has filled. */
    var count = 0
        internal set
    var position = ring.end
        internal set

    /** Takes the next samples, at most `limit` of them, oldest first. Returns how many were gone before they could be read. */
    fun read(): Long {
        val wanted = position
        ring.serve(this)
        return position - count - wanted
    }

    /** Goes to the newest sample, so that nothing from before this moment is read. */
    fun skip() {
        position = ring.end
        count = 0
    }
}
