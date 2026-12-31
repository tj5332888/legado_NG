package io.legado.app.help.http

import android.os.Handler
import android.os.Looper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.lang.reflect.Field
import java.util.concurrent.atomic.AtomicBoolean

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE, application = io.legado.app.receiver.NetworkReceiverTestApp::class)
class BackstageWebViewDestroyGuardTest {

    private fun field(name: String): Field =
        BackstageWebView::class.java.getDeclaredField(name).apply { isAccessible = true }

    @Test
    fun destroyCancelsQueuedCallbacksAndIsIdempotent() {
        val wv = BackstageWebView(url = "https://example.com/page")
        val handler = field("mHandler").get(wv) as Handler
        var fired = 0
        val token = Any()
        handler.postDelayed({ fired++ }, 50)
        handler.post { fired++ }

        // 在任务执行前调用销毁
        val destroyMethod = BackstageWebView::class.java.getDeclaredMethod("destroy").apply { isAccessible = true }
        destroyMethod.invoke(wv)
        assertTrue((field("destroyed").get(wv) as AtomicBoolean).get())

        // 再次调用不会抛异常（幂等）
        destroyMethod.invoke(wv)

        // 驱动主线程把剩余队列消息跑完，验证已排队的回调已被清空
        org.robolectric.Shadows.shadowOf(Looper.getMainLooper()).idle()
        org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(200))
        org.robolectric.Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals("销毁后不得再执行任何已排队的 mHandler 任务", 0, fired)
    }
}
