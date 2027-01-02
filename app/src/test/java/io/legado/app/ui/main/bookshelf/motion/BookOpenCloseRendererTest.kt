package io.legado.app.ui.main.bookshelf.motion

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import androidx.test.core.app.ApplicationProvider
import io.legado.app.help.config.BookshelfOpenAnimation
import io.legado.app.help.config.BookshelfOpenAnimationStore
import io.legado.app.help.config.BookshelfOpenStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import splitties.init.injectAsAppCtx

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class BookOpenCloseRendererTest {

    @Test
    fun allSixStylesDrawCoverAtZeroPageAtOneAndDeterministicMiddleBothWays() {
        val origin = RectF(40f, 120f, 124f, 244f)
        val cover = Bitmap.createBitmap(84, 124, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        for (dark in listOf(false, true)) {
            for (style in BookshelfOpenStyle.entries) {
                val renderer = BookMotionRenderer(style, cover, dark)
                fun render(t: Float): Bitmap {
                    val bmp = Bitmap.createBitmap(400, 800, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(bmp)
                    canvas.drawColor(Color.WHITE)
                    var pageCalls = 0
                    renderer.draw(canvas, origin, t) { c ->
                        pageCalls++
                        c.drawColor(Color.BLUE)
                    }
                    if (t == 0f) assertEquals("$style closed cover exposed page", 0, pageCalls)
                    return bmp
                }
                val start = render(0f)
                assertEquals("$style start left", Color.RED, start.getPixel(45, 125))
                assertEquals("$style start right", Color.RED, start.getPixel(118, 238))
                assertEquals("$style outside untouched", Color.WHITE, start.getPixel(30, 125))
                val mid1 = render(.5f)
                val mid2 = render(.5f)
                assertTrue("$style mid deterministic", mid1.sameAs(mid2))
                assertFalse("$style mid differs from start", mid1.sameAs(start))
                val end = render(1f)
                assertEquals("$style end full page", Color.BLUE, end.getPixel(4, 4))
                assertEquals("$style end bottom right", Color.BLUE, end.getPixel(396, 796))
            }
        }
    }

    @Test
    fun storeRoundTripsIndependentCloseStyleAndFollowSentinel() {
        ApplicationProvider.getApplicationContext<Application>().injectAsAppCtx()
        val previous = BookshelfOpenAnimationStore.read()
        try {
            val custom = BookshelfOpenAnimation(
                enabled = true,
                style = BookshelfOpenStyle.CURTAIN,
                speed = 65,
                close = true,
                closeStyle = BookshelfOpenStyle.BLOOM,
            )
            BookshelfOpenAnimationStore.save(custom)
            assertEquals(custom, BookshelfOpenAnimationStore.read())

            val follow = custom.copy(closeStyle = null)
            BookshelfOpenAnimationStore.save(follow)
            assertEquals(follow, BookshelfOpenAnimationStore.read())
        } finally {
            BookshelfOpenAnimationStore.save(previous)
        }
    }
}
