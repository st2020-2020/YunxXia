package app.yunxia.core.data

import app.yunxia.core.data.internal.transfer.ProgressSink
import org.junit.Assert.assertEquals
import org.junit.Test

class ProgressSinkTest {
    @Test
    fun singleObjectTakesTotalFromCallback() {
        val sink = ProgressSink(0, 0)
        sink.listener(10, 100)
        assertEquals(10, sink.done)
        assertEquals(100, sink.total)
    }

    @Test
    fun multiObjectTotalIsNotReplacedByFirstObjectSize() {
        // Folder copy: total is the sum of all objects, the callback reports one object at a time.
        val sink = ProgressSink(0, 1_000).apply { partsTotal = 3; partsDone = 0 }
        sink.listener(50, 100)
        assertEquals(1_000, sink.total)
        sink.base = 100
        sink.listener(20, 400)
        assertEquals(120, sink.done)
        assertEquals(1_000, sink.total)
    }
}
