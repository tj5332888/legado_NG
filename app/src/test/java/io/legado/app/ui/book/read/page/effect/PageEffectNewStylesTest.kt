package io.legado.app.ui.book.read.page.effect

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.test.core.app.ApplicationProvider
import io.legado.app.R
import io.legado.app.help.config.ReadPageEffect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class PageEffectNewStylesTest {

    private val newEffects = listOf(
        ReadPageEffect.BLINDS, ReadPageEffect.WAVE, ReadPageEffect.MOSAIC,
        ReadPageEffect.SAKURA, ReadPageEffect.SNOW, ReadPageEffect.STARS,
    )

    private fun page(second: Boolean): Bitmap =
        Bitmap.createBitmap(240, 480, Bitmap.Config.ARGB_8888).also { bmp ->
            val c = Canvas(bmp)
            if (!second) c.drawColor(Color.rgb(248, 244, 234))
            else c.drawColor(Color.rgb(234, 242, 248))
            val paint = Paint().apply { color = if (second) Color.rgb(30, 90, 160) else Color.rgb(40, 40, 45) }
            repeat(14) { i ->
                val y = 20f + i * 32f
                c.drawRect(22f, y, if (second) 214f else 196f, y + 11f, paint)
            }
        }

    @Test
    fun allTwelveStylesResolveByStableKeyAndOwnDrawablePreviews() {
        assertEquals(12, ReadPageEffect.entries.size)
        assertEquals(12, ReadPageEffect.entries.map { it.key }.distinct().size)
        for (effect in ReadPageEffect.entries) {
            assertEquals(effect, ReadPageEffect.fromKey(effect.key))
            assertTrue(effect.label != 0)
        }
        val context = ApplicationProvider.getApplicationContext<Application>()
        val previewIds = listOf(
            R.drawable.read_effect_blinds, R.drawable.read_effect_wave, R.drawable.read_effect_mosaic,
            R.drawable.read_effect_sakura, R.drawable.read_effect_snow, R.drawable.read_effect_stars,
        )
        for (res in previewIds) {
            val drawable = context.getDrawable(res)
            assertNotNull(drawable)
            drawable!!.setBounds(0, 0, 264, 200)
            val bmp = Bitmap.createBitmap(264, 200, Bitmap.Config.ARGB_8888)
            drawable.draw(Canvas(bmp))
            assertTrue(bmp.sameAs(Bitmap.createBitmap(264, 200, Bitmap.Config.ARGB_8888)).not())
        }
    }

    @Test
    fun newShadersBindDayAndNightFramesAndUniforms() {
        val first = page(false)
        val second = page(true)
        for (effect in newEffects) {
            val shader = PageEffectShader(effect)
            shader.bind(first, second, Color.rgb(248, 244, 234), false)
            shader.bind(first, second, Color.rgb(24, 28, 34), true)
        }
    }


    @Test
    fun particleOverlayAppearsMidTurnAndClearsAtBothEnds() {
        val overlay = PageParticleOverlay()
        for (kind in listOf(ReadPageEffect.SAKURA, ReadPageEffect.SNOW, ReadPageEffect.STARS)) {
            fun drawAt(p: Float) = Bitmap.createBitmap(240, 480, Bitmap.Config.ARGB_8888).also {
                overlay.draw(Canvas(it), kind, p, false)
            }
            assertTrue(kind.key, drawAt(0f).sameAs(drawAt(1f)))
            assertFalse(kind.key, drawAt(.5f).sameAs(drawAt(0f)))
            assertTrue(kind.key, drawAt(.5f).sameAs(drawAt(.5f)))
        }
    }
}
