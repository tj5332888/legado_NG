package io.legado.app.utils

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import io.legado.app.ui.design.theme.InterfaceFontTestApplication
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = InterfaceFontTestApplication::class)
class BitmapUtilsDecodeAssetsTest {

    private class TrackingStream(bytes: ByteArray) : ByteArrayInputStream(bytes) {
        var closedFlag = false
        override fun close() {
            closedFlag = true
            super.close()
        }
    }

    private fun makePngBytes(): ByteArray {
        val bmp = Bitmap.createBitmap(80, 60, Bitmap.Config.ARGB_8888)
        val bos = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 100, bos)
        bmp.recycle()
        return bos.toByteArray()
    }

    private fun invokeTwoPass(openFactory: () -> InputStream, w: Int, h: Int): Bitmap? {
        val cls = BitmapUtils::class.java
        val m = cls.declaredMethods.firstOrNull {
            it.name.startsWith("decodeBitmapTwoPassFromStreams") && it.parameterTypes.size == 3
        }
        if (m != null) {
            m.isAccessible = true
            return m.invoke(BitmapUtils, openFactory, w, h) as Bitmap?
        }
        // 基线旧 decodeAssetsBitmap 内联逻辑的等价流工厂版（第二个打开的流未关闭）
        val fis = openFactory()
        return fis.use {
            val op = BitmapFactory.Options()
            op.inJustDecodeBounds = true
            BitmapFactory.decodeStream(fis, null, op)
            op.inSampleSize = 1
            var inputStream2: InputStream = fis
            inputStream2 = openFactory() // 第二流泄漏
            op.inJustDecodeBounds = false
            BitmapFactory.decodeStream(inputStream2, null, op)
        }
    }

    @Test
    fun bothBoundsAndDecodeStreamsAreClosed() {
        val png = makePngBytes()
        val opened = mutableListOf<TrackingStream>()
        val out = invokeTwoPass({ val s = TrackingStream(png); opened.add(s); s }, 40, 30)
        assertNotNull(out)
        assertEquals(2, opened.size)
        assertEquals("两遍打开的两条流都必须关闭（原实现第二流泄漏未关）",
            2, opened.count { it.closedFlag })
        out?.recycle()
    }

    @Test
    fun zeroOrNegativeRequestedDimensionsDoNotDivideByZero() {
        val m = BitmapUtils::class.java.declaredMethods.firstOrNull {
            it.name == "calculateInSampleSize" && it.parameterTypes.size == 3
        }!!
        m.isAccessible = true
        val opts = BitmapFactory.Options().apply {
            outWidth = 80
            outHeight = 60
        }
        // width=0 原代码 options.outWidth / 0 抛 ArithmeticException；width<=0 应按未给尺寸返回 1
        val r0 = m.invoke(BitmapUtils, opts, 0, 0) as Int
        assertEquals(1, r0)
        val rNeg = m.invoke(BitmapUtils, opts, -5, -5) as Int
        assertEquals(1, rNeg)
        val rValid = m.invoke(BitmapUtils, opts, 40, 30) as Int
        assertEquals(2, rValid)
    }
}
