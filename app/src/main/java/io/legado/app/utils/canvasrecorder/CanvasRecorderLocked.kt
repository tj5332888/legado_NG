package io.legado.app.utils.canvasrecorder

import android.graphics.Canvas
import java.util.concurrent.locks.ReentrantLock

class CanvasRecorderLocked(private val delegate: CanvasRecorder) :
    CanvasRecorder by delegate {

    @Volatile
    var lock: ReentrantLock? = ReentrantLock()

    @Synchronized
    private fun initLock(): ReentrantLock {
        val current = lock
        if (current != null) return current
        val created = ReentrantLock()
        lock = created
        return created
    }

    override fun beginRecording(width: Int, height: Int): Canvas {
        val l = initLock()
        l.lock()
        return try {
            delegate.beginRecording(width, height)
        } catch (error: Throwable) {
            // beginRecording 抛异常时必须释放已获取的锁，否则渲染锁永久泄漏死锁后续页面绘制
            l.unlock()
            throw error
        }
    }

    override fun endRecording() {
        // 捕获本地锁引用：避免并发 recycle 把 lock 置 null 后 lock!! NPE，导致旧锁永远解不开
        val l = lock
        try {
            delegate.endRecording()
        } finally {
            if (l != null && l.isHeldByCurrentThread) {
                l.unlock()
            }
        }
    }

    override fun draw(canvas: Canvas) {
        val l = lock ?: return
        l.lock()
        try {
            delegate.draw(canvas)
        } finally {
            l.unlock()
        }
    }

    override fun isLocked(): Boolean {
        return lock?.isLocked ?: false
    }

    override fun recycle() {
        val l = lock ?: return
        l.lock()
        try {
            delegate.recycle()
        } finally {
            synchronized(this) {
                lock = null
            }
            l.unlock()
        }
    }
}
