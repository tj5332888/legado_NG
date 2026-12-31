package io.legado.app.ui.book.manage

import io.legado.app.App
import io.legado.app.constant.IntentAction
import io.legado.app.data.entities.Book
import io.legado.app.model.CacheBook
import io.legado.app.model.CacheBookQueueApplication
import io.legado.app.service.CacheBookService
import org.junit.After
import org.junit.Assert.assertEquals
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
}
