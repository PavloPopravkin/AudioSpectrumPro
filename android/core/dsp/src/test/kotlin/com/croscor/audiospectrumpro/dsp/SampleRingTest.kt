package com.croscor.audiospectrumpro.dsp

import kotlin.concurrent.thread
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SampleRingTest {
    private val ten = FloatArray(10) { it.toFloat() }
    private fun RingReader.heard() = first.copyOf(count)

    private fun assertSamples(expected: List<Number>, actual: FloatArray) =
        assertArrayEquals(FloatArray(expected.size) { expected[it].toFloat() }, actual, 0f)

    @Test fun givesTheLatestSamplesInOrder() {
        val ring = SampleRing(16)
        for (start in 0 until 40 step 5) ring.write(FloatArray(5) { (start + it).toFloat() })
        val latest = FloatArray(8)
        assertEquals(40, ring.latest(latest))
        assertSamples((32 until 40).toList(), latest)
    }

    @Test fun theFrontIsSilentBeforeEnoughSoundHasArrived() {
        val ring = SampleRing(16)
        ring.write(floatArrayOf(1f, 2f))
        val latest = FloatArray(5) { 9f }
        ring.latest(latest)
        assertSamples(listOf(0, 0, 0, 1, 2), latest)
    }

    @Test fun aReaderSeesEverySampleOnceAndCountsTheLost() {
        val ring = SampleRing(16)
        val reader = RingReader(ring, limit = 100)
        ring.write(ten)
        assertEquals(0, reader.read())
        assertArrayEquals(ten, reader.heard(), 0f)
        repeat(3) { ring.write(ten) }
        assertEquals(14, reader.read())
        assertEquals(ring.end, reader.position)
        assertEquals(0, reader.read())
        assertEquals(0, reader.count)
    }

    @Test fun aSmallLimitHandsTheSoundOverInParts() {
        val ring = SampleRing(16)
        val reader = RingReader(ring, limit = 6)
        ring.write(ten)
        reader.read()
        assertSamples((0..5).toList(), reader.heard())
        reader.read()
        assertSamples((6..9).toList(), reader.heard())
    }

    @Test fun skippingLeavesTheOldSoundOut() {
        val ring = SampleRing(16)
        val reader = RingReader(ring)
        ring.write(ten)
        reader.skip()
        ring.write(floatArrayOf(5f))
        assertEquals(0, reader.read())
        assertSamples(listOf(5), reader.heard())
    }

    @Test fun keepsTheSecondChannelBesideTheFirst() {
        val ring = SampleRing(16)
        val reader = RingReader(ring, isStereo = true)
        val minus = FloatArray(10) { -ten[it] }
        repeat(2) { ring.write(ten, second = minus) }
        assertEquals(4, reader.read())
        assertArrayEquals((ten + ten).copyOfRange(4, 20), reader.heard(), 0f)
        assertArrayEquals((minus + minus).copyOfRange(4, 20), reader.second!!.copyOf(reader.count), 0f)
    }

    @Test fun forgetsTheSoundOfAnotherRateButKeepsPositions() {
        val ring = SampleRing(16)
        val ones = FloatArray(10) { 1f }
        ring.write(ones, second = ones)
        val reader = RingReader(ring, isStereo = true)
        ring.hush()
        assertEquals(ring.end, reader.position)
        ring.write(floatArrayOf(2f, 3f), second = floatArrayOf(4f, 5f))
        val latest = FloatArray(6) { 9f }
        ring.latest(latest)
        assertSamples(listOf(0, 0, 0, 0, 2, 3), latest)
        assertEquals(0, reader.read())
        assertSamples(listOf(2, 3), reader.heard())
        assertSamples(listOf(4, 5), reader.second!!.copyOf(reader.count))
    }

    /** The writer counts upwards; whatever a reader gets has to be a run of neighbours. Float counts exactly up to 2^24. */
    @Test fun aWriterAndAReaderOnTwoThreadsNeverMixOldAndNew() {
        val total = 8_000_000
        val ring = SampleRing(1 shl 12)
        val reader = RingReader(ring, limit = 1_000)
        val writer = thread {
            val block = FloatArray(480)
            for (start in 0 until total step block.size) {
                for (i in block.indices) block[i] = (start + i).toFloat()
                ring.write(block)
            }
        }
        var seen = 0L
        var lost = 0L
        val latest = FloatArray(512)
        while (true) {
            val isLast = !writer.isAlive
            lost += reader.read()
            for (i in 0 until reader.count) {
                assertEquals((reader.position - reader.count + i).toFloat(), reader.first[i], 0f)
            }
            seen += reader.count
            val end = ring.latest(latest)
            if (end >= latest.size) for (i in latest.indices) assertEquals((end - latest.size + i).toFloat(), latest[i], 0f)
            if (isLast && reader.count == 0) break
        }
        assertEquals(ring.end, seen + lost)
        assertTrue(seen > 0)
    }
}
