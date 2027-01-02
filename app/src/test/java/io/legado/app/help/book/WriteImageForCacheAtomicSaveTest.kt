package io.legado.app.help.book

import android.graphics.Bitmap
import android.graphics.Color
import io.legado.app.ui.design.theme.InterfaceFontTestApplication
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import splitties.init.appCtx
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = InterfaceFontTestApplication::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WriteImageForCacheAtomicSaveTest {

    private fun pngBytes(color: Int): ByteArray = ByteArrayOutputStream().use { out ->
        val b = Bitmap.createBitmap(12, 14, Bitmap.Config.ARGB_8888)
        b.eraseColor(color)
        b.compress(Bitmap.CompressFormat.PNG, 100, out)
        b.recycle()
        out.toByteArray()
    }

    @Test
    fun newNestedDestinationIsSavedEvenAfterBoundsDecode() {
        val bytes = pngBytes(Color.GREEN)
        val target = File(appCtx.cacheDir, "wi-save-${UUID.randomUUID()}/sub/a.png")
        try {
            BookHelp.writeImageForCache(target) { it.writeBytes(bytes) }
            assertTrue("目标缓存文件必须存在且非空", target.isFile && target.length() > 0L)
            assertArrayEquals(bytes, target.readBytes())
            assertNotNull(getCachedBookImage(target))
            // 不应残留 .tmp 临时文件
            val leftovers = target.parentFile!!.listFiles { f -> f.name.endsWith(".tmp") }.orEmpty()
            assertEquals(0, leftovers.size)
        } finally {
            target.parentFile?.parentFile?.deleteRecursively()
        }
    }

    @Test
    fun invalidPayloadRejectedWithoutReplacingExistingCacheGuard() {
        val dir = File(appCtx.cacheDir, "wi-save-${UUID.randomUUID()}").apply { mkdirs() }
        val target = File(dir, "ok.png")
        try {
            BookHelp.writeImageForCache(target) { it.writeBytes(pngBytes(Color.RED)) }
            assertTrue(target.exists())
            assertThrows(IOException::class.java) {
                BookHelp.writeImageForCache(target) { it.writeBytes(byteArrayOf(1, 2, 3, 4)) }
            }
            assertTrue("坏数据写入失败时原有效缓存仍保留", getCachedBookImage(target) != null)
            assertEquals(0, dir.listFiles { f -> f.name.endsWith(".tmp") }.orEmpty().size)
            assertFalse(dir.listFiles().isNullOrEmpty())
        } finally {
            dir.deleteRecursively()
        }
    }
}
