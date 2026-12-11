package app.yunxia.core.oss.internal

import app.yunxia.core.oss.ProgressListener

/**
 * Forwards progress at most every [intervalMs] (about 10 Hz), always forwarding completion
 * (done == total) and never letting the reported value go backwards. Thread-safe.
 */
internal class ThrottledProgress(
    private val listener: ProgressListener,
    private val intervalMs: Long = 100,
    private val clock: () -> Long = { System.nanoTime() / 1_000_000 },
) {
    private var lastEmit = Long.MIN_VALUE
    private var lastDone = -1L
    private var finished = false

    fun report(done: Long, total: Long) {
        val emit = synchronized(this) {
            if (finished || done < lastDone) return
            val now = clock()
            val complete = total in 1..done
            if (!complete && lastEmit != Long.MIN_VALUE && now - lastEmit < intervalMs) return
            if (complete) finished = true
            lastEmit = now
            lastDone = done
            true
        }
        if (emit) listener(done, total)
    }

    /** Emits the final value unless it was already emitted. */
    fun finish(done: Long, total: Long) {
        val emit = synchronized(this) {
            if (finished && lastDone == done) return
            finished = true
            lastDone = done
            true
        }
        if (emit) listener(done, total)
    }
}
