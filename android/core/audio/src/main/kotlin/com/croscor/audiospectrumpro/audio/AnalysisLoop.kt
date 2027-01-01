package com.croscor.audiospectrumpro.audio

import android.os.Handler
import android.os.Looper
import android.os.Process
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit

/**
 * Repeats work on its own background thread. A beat that comes while the last one is still running is skipped.
 * The thread ends by itself ten seconds after the last work.
 */
class AnalysisLoop(name: String, priority: Int = Process.THREAD_PRIORITY_DISPLAY) {
    private val thread = ScheduledThreadPoolExecutor(1) { work ->
        Thread({ Process.setThreadPriority(priority); work.run() }, name)
    }.apply {
        setKeepAliveTime(10, TimeUnit.SECONDS)
        allowCoreThreadTimeOut(true)
        removeOnCancelPolicy = true
    }

    /** The beat that counts. Another object means that this one was stopped. */
    @Volatile private var beat: Beat? = null

    val isRunning get() = beat != null

    /** Calls [body] now and then every [interval] seconds until [stop]. */
    fun start(interval: Double, body: () -> Unit) {
        val beat = Beat((interval * 1e9).toLong(), body)
        this.beat = beat
        thread.execute(beat)
    }

    /** No beat begins after this. One that is under way still finishes. */
    fun stop() { beat = null }

    /** Runs [body] on the thread of the loop, between two beats: the safe place to change what the loop reads. */
    fun perform(body: () -> Unit) = thread.execute { guarded(body) }

    private inner class Beat(private val interval: Long, private val body: () -> Unit) : Runnable {
        private var due = System.nanoTime()

        override fun run() {
            if (beat !== this) return
            guarded(body)
            val now = System.nanoTime()
            due += interval
            if (due < now) due += (now - due) / interval * interval + interval
            if (beat === this) thread.schedule(this, due - now, TimeUnit.NANOSECONDS)
        }
    }

    /** An executor swallows what is thrown in it. A mistake in an analysis has to be seen. */
    private fun guarded(body: () -> Unit) {
        try {
            body()
        } catch (error: Throwable) {
            Handler(Looper.getMainLooper()).post { throw error }
        }
    }
}
