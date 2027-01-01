package io.legado.app.model

import android.os.Looper
import androidx.appcompat.app.AppCompatActivity
import io.legado.app.data.entities.Book
import io.legado.app.data.entities.BookSource
import io.legado.app.data.entities.rule.ContentRule
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = io.legado.app.ui.design.theme.InterfaceFontTestApplication::class)
class SourceCallBackFallbackTest {

    private fun newActivity(): AppCompatActivity {
        val controller = Robolectric.buildActivity(AppCompatActivity::class.java)
        controller.get().setTheme(androidx.appcompat.R.style.Theme_AppCompat_DayNight_NoActionBar)
        controller.create().start().resume()
        return controller.get()
    }

    private fun sourceWithJs(js: String) = BookSource(
        bookSourceUrl = "https://cb-source.invalid",
        bookSourceName = "回调测试源",
        eventListener = true,
        ruleContent = ContentRule().apply { callBackJs = js },
    )

    private fun runCase(js: String, waitMs: Long = 4000L): Pair<Boolean, Int> {
        val activity = newActivity()
        val book = Book(bookUrl = "https://b.invalid/1", name = "测试书")
        val called = AtomicBoolean(false)
        val count = java.util.concurrent.atomic.AtomicInteger(0)
        val latch = CountDownLatch(1)
        SourceCallBack.callBackBtn(
            activity = activity,
            event = SourceCallBack.CLICK_COPY_PLAY_URL,
            source = sourceWithJs(js),
            book = book,
            chapter = null,
            noCall = {
                called.set(true)
                count.incrementAndGet()
                latch.countDown()
            }
        )
        val deadline = System.currentTimeMillis() + waitMs
        while (System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            if (latch.await(40, TimeUnit.MILLISECONDS)) {
                shadowOf(Looper.getMainLooper()).idle()
                break
            }
        }
        shadowOf(Looper.getMainLooper()).idle()
        return called.get() to count.get()
    }

    @Test
    fun jsReturningTrueHandlesEventWithoutFallback() {
        val (called, _) = runCase("true", waitMs = 1500L)
        assertFalse("JS 已处理返回 true 时不应执行默认兜底 noCall", called)
    }

    @Test
    fun jsReturningFalseRunsFallback() {
        val (called, count) = runCase("false", waitMs = 4000L)
        assertTrue("JS 返回 false 未处理时应执行默认兜底 noCall", called)
        assertTrue(count == 1)
    }

    @Test
    fun jsThrowingExceptionStillRunsFallbackDefaultAction() {
        // 书源回调脚本自身抛错：用户点「复制链接」「清除缓存」等按钮时不应静默毫无反应，必须回退默认动作
        val (called, count) = runCase("throw new Error('callback-script-boom');", waitMs = 4000L)
        assertTrue("回调 JS 抛异常时也必须执行默认兜底 noCall，不能吞错后静默无响应", called)
        assertTrue("兜底动作只应执行一次", count == 1)
    }
}
