package io.legado.app.utils

import android.os.Looper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE, application = io.legado.app.receiver.NetworkReceiverTestApp::class)
class DebounceFlushTimerTest {

    @Test
    fun flushCancelsPendingTimerSoTrailingFuncNotInvokedTwice() {
        val calls = AtomicInteger(0)
        val d = Debounce<String>(wait = 100L, leading = false, trailing = true) {
            calls.incrementAndGet()
            "done"
        }
        d.invoke()
        assertEquals(0, calls.get())
        assertEquals(true, d.pending())

        val out = d.flush()
        assertEquals("done", out)
        assertEquals(1, calls.get())
        assertFalse(d.pending())

        // 推进主线程时钟超过原定延迟：原实现未取消已排队的 Runnable，到点后又执行一次 func
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500L))
        assertEquals("flush 已经执行过一次后，原定 timer 到点不应再执行第二次", 1, calls.get())
    }

    @Test
    fun debounceStillWorksForSubsequentCallsAfterFlush() {
        val calls = AtomicInteger(0)
        val d = Debounce<Int>(wait = 100L, leading = false, trailing = true) {
            calls.incrementAndGet()
        }
        repeat(5) { d.invoke() }
        d.flush()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500L))
        assertEquals(1, calls.get())

        // flush 后再次调用仍能正常防抖执行一次
        d.invoke()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(150L))
        assertEquals("flush 后新一轮防抖仍应正常触发尾部回调", 2, calls.get())
    }
}
