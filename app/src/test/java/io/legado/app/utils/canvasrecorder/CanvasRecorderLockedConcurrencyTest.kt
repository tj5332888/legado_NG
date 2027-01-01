package io.legado.app.utils.canvasrecorder

import android.graphics.Canvas
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE, application = io.legado.app.receiver.NetworkReceiverTestApp::class)
class CanvasRecorderLockedConcurrencyTest {

    private class FakeRecorder(
        var throwOnBegin: Boolean = false,
        var throwOnEnd: Boolean = false,
    ) : CanvasRecorder {
        var drawCount = 0
        override val width: Int = 10
        override val height: Int = 10
        override fun beginRecording(width: Int, height: Int): Canvas {
            if (throwOnBegin) throw RuntimeException("simulated beginRecording failure")
            return Canvas()
        }
        override fun endRecording() {
            if (throwOnEnd) throw RuntimeException("simulated endRecording failure")
        }
        override fun draw(canvas: Canvas) {
            drawCount++
        }
        override fun invalidate() {}
        override fun recycle() {}
        override fun isDirty(): Boolean = true
        override fun isLocked(): Boolean = false
        override fun needRecord(): Boolean = true
    }

    private val pool = Executors.newSingleThreadExecutor { r ->
        Thread(r, "recorder-lock-test").apply { isDaemon = true }
    }

    @Test
    fun beginRecordingExceptionDoesNotLeakLockToOtherThreads() {
        val fake = FakeRecorder(throwOnBegin = true)
        val locked = CanvasRecorderLocked(fake)
        try {
            locked.beginRecording(10, 10)
            fail("expected simulated begin failure")
        } catch (_: RuntimeException) {
            // expected
        }
        fake.throwOnBegin = false
        val future = pool.submit<Boolean> {
            val c = locked.beginRecording(10, 10)
            locked.endRecording()
            true
        }
        try {
            assertTrue(future.get(3, TimeUnit.SECONDS))
        } catch (e: TimeoutException) {
            future.cancel(true)
            fail("beginRecording 抛异常后锁未释放，其他线程 beginRecording 被永久阻塞")
        }
    }

    @Test
    fun endRecordingExceptionDoesNotLeakLockToOtherThreads() {
        val fake = FakeRecorder()
        val locked = CanvasRecorderLocked(fake)
        locked.beginRecording(10, 10)
        fake.throwOnEnd = true
        try {
            locked.endRecording()
            fail("expected simulated end failure")
        } catch (_: RuntimeException) {
            // expected
        }
        fake.throwOnEnd = false
        val future = pool.submit<Boolean> {
            locked.draw(Canvas())
            locked.drawCountCheck(fake)
            true
        }
        try {
            assertTrue(future.get(3, TimeUnit.SECONDS))
            assertTrue(fake.drawCount >= 1)
        } catch (e: TimeoutException) {
            future.cancel(true)
            fail("endRecording 抛异常后锁未释放，其他线程 draw 被永久阻塞")
        }
    }

    private fun CanvasRecorderLocked.drawCountCheck(fake: FakeRecorder) {
        assertTrue(fake.drawCount > 0)
    }

    @Test
    fun recycleThenDrawAndNewCycleAreSafeGuard() {
        val fake = FakeRecorder()
        val locked = CanvasRecorderLocked(fake)
        locked.beginRecording(10, 10)
        locked.endRecording()
        locked.recycle()
        // 回收后 draw 安全跳过
        locked.draw(Canvas())
        // 下一周期可重新初始化锁正常录制
        locked.beginRecording(20, 20)
        assertTrue(locked.isLocked())
        locked.endRecording()
        assertTrue(!locked.isLocked())
    }
}
