package io.legado.app.utils

import android.graphics.Bitmap
import android.graphics.Color
import io.legado.app.ui.design.theme.InterfaceFontTestApplication
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import kotlin.io.path.createTempDirectory

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = InterfaceFontTestApplication::class)
class SvgAndMeanColorFixTest {

    private class TrackStream(bytes: ByteArray) : ByteArrayInputStream(bytes) {
        var closedFlag = false
        override fun close() {
            closedFlag = true
            super.close()
        }
    }

    private fun invokeWithSvgStream(path: String, open: (String) -> InputStream): Any? {
        val m = SvgUtils::class.java.declaredMethods.firstOrNull {
            it.name.startsWith("withSvgFileStream") && it.parameterTypes.size == 3
        }
        if (m != null) {
            m.isAccessible = true
            return m.invoke(SvgUtils, path, open, { input: InputStream -> "done:${input.read()}" })
        }
        // 基线原实现等价：开流后 block 用完不 close
        val ins = open(path)
        return ins.read().let { "done:$it" }
    }

    @Test
    fun filePathSvgHelpersCloseOwnedStreamAndParseSvgDimensions() {
        val opened = mutableListOf<TrackStream>()
        val result = invokeWithSvgStream("dummy.svg") { _ ->
            TrackStream(byteArrayOf(7, 8, 9)).also { opened.add(it) }
        }
        assertEquals("done:7", result)
        assertEquals("由 filePath 打开的流必须关闭", 1, opened.size)
        assertEquals(true, opened[0].closedFlag)

        // 真实小 SVG 文件解析尺寸与流正常关闭
        val dir = createTempDirectory("svg-size-test").toFile()
        try {
            val f = File(dir, "icon.svg")
            f.writeText("""<svg xmlns="http://www.w3.org/2000/svg" width="120" height="80" viewBox="0 0 120 80"><rect width="120" height="80"/></svg>""")
            val size = SvgUtils.getSize(f.absolutePath)
            assertNotNull(size)
            assertEquals(120, size!!.width)
            assertEquals(80, size.height)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun getMeanColorDoesNotCrashOnSmallBitmapsUpTo50Px() {
        // 宽或高 <= 50 时原 i=99 四舍五入坐标等于 width/height，getPixel 直接抛 IllegalArgumentException
        for (dim in intArrayOf(1, 2, 17, 49, 50)) {
            val bmp = Bitmap.createBitmap(dim, dim, Bitmap.Config.ARGB_8888)
            bmp.eraseColor(Color.rgb(10, 20, 30))
            val c = bmp.getMeanColor()
            assertNotNull(c)
            bmp.recycle()
        }
        // 正常大尺寸颜色均值合理（含原 +3 偏移在有效范围内）
        val big = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
        big.eraseColor(Color.rgb(10, 20, 30))
        val cb = big.getMeanColor()
        assertEquals(Color.rgb(13, 23, 33), cb)
        big.recycle()
    }
}
