package io.legado.app.ui.book.manage

import io.legado.app.App
import io.legado.app.constant.IntentAction
import io.legado.app.data.entities.Book
import io.legado.app.help.cache.ReadingPaceController
import io.legado.app.help.config.AppConfig
import io.legado.app.model.CacheBook
import io.legado.app.model.CacheBookQueueApplication
import io.legado.app.service.CacheBookService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers
import splitties.init.appCtx

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = CacheBookQueueApplication::class, manifest = Config.NONE)
class BookshelfCacheViewModelTest {

    @After
    fun tearDown() {
        CacheBook.close()
    }

    @Test
    fun cacheBookStartsServiceWithManualFeedbackReceiver() {
        // BaseViewModel.context 需要 App；沿用现有 MainViewModel 测试的反射基类挂接方式。
        val app = App().apply { ReflectionHelpers.setField(this, "mBase", appCtx) }
        val viewModel = BookshelfCacheViewModel(app)
        val book = Book(
            bookUrl = "manual-feedback-book",
            name = "手动缓存测试",
            origin = "https://manual.invalid",
        )

        viewModel.cacheBook(book, 2, 11)

        val intent = shadowOf(app).nextStartedService
        assertEquals(IntentAction.start, intent.action)
        assertEquals(CacheBookService::class.java.name, intent.component?.className)
        assertEquals(book.bookUrl, intent.getStringExtra("bookUrl"))
        assertEquals(2, intent.getIntExtra("start", -1))
        assertEquals(11, intent.getIntExtra("end", -1))
        assertTrue(intent.hasExtra(CacheBookService.EXTRA_START_FEEDBACK))
    }

    @Suppress("UNCHECKED_CAST")
    private fun lastFinishMap(): MutableMap<String, Long> =
        ReadingPaceController.javaClass.getDeclaredField("lastFinishTime").run {
            isAccessible = true
            get(ReadingPaceController) as MutableMap<String, Long>
        }

    private suspend fun awaitStatus() {
        withTimeout(1500) {
            while (ReadingPaceController.statusText == null) delay(5)
        }
    }

    @Test
    fun paceSwitchesWakeOnlyMatchingWaitersThroughViewModel() = runBlocking {
        val oldEnabled = AppConfig.readingPaceEnabled
        val oldManual = AppConfig.cachePaceManualEnabled
        val oldMin = AppConfig.readingPaceMinInterval
        val oldMax = AppConfig.readingPaceMaxInterval
        val oldLongRest = AppConfig.readingPaceLongRest
        val oldQuiet = AppConfig.readingPaceQuietHours
        try {
            AppConfig.readingPaceEnabled = true
            AppConfig.cachePaceManualEnabled = true
            AppConfig.readingPaceMinInterval = 5000
            AppConfig.readingPaceMaxInterval = 5000
            AppConfig.readingPaceLongRest = true
            AppConfig.readingPaceQuietHours = false
            val app = App().apply { ReflectionHelpers.setField(this, "mBase", appCtx) }
            val viewModel = BookshelfCacheViewModel(app)

            lastFinishMap()["vm-interval"] = System.currentTimeMillis()
            val intervalWaiter = async(Dispatchers.Default) {
                ReadingPaceController.withPacedTurn("vm-interval") { 9 }
            }
            awaitStatus()
            // 关闭夜间静默不能打断普通间隔等待。
            viewModel.setPaceQuietHours(false)
            delay(150)
            assertFalse(intervalWaiter.isCompleted)
            // 关闭长休息应放行间隔等待。
            viewModel.setPaceLongRest(false)
            withTimeout(1000) { assertEquals(9, intervalWaiter.await()) }
            assertNull(ReadingPaceController.statusText)

            lastFinishMap()["vm-manual"] = System.currentTimeMillis()
            val manualWaiter = async(Dispatchers.Default) {
                ReadingPaceController.withPacedTurn("vm-manual") { 11 }
            }
            awaitStatus()
            // 从手动间隔切回内置默认节奏：已按旧手动长间隔开始的等待应立即结束。
            viewModel.setPaceManualEnabled(false)
            withTimeout(1000) { assertEquals(11, manualWaiter.await()) }
            assertNull(ReadingPaceController.statusText)

            lastFinishMap()["vm-global"] = System.currentTimeMillis()
            val globalWaiter = async(Dispatchers.Default) {
                ReadingPaceController.withPacedTurn("vm-global") { 10 }
            }
            awaitStatus()
            // 关闭总开关应立即放行仍处于普通间隔等待的请求。
            viewModel.setPaceEnabled(false)
            withTimeout(1000) { assertEquals(10, globalWaiter.await()) }
            assertNull(ReadingPaceController.statusText)
        } finally {
            ReadingPaceController.wakeWaiters()
            lastFinishMap().clear()
            AppConfig.readingPaceEnabled = oldEnabled
            AppConfig.cachePaceManualEnabled = oldManual
            AppConfig.readingPaceMinInterval = oldMin
            AppConfig.readingPaceMaxInterval = oldMax
            AppConfig.readingPaceLongRest = oldLongRest
            AppConfig.readingPaceQuietHours = oldQuiet
        }
    }
}
