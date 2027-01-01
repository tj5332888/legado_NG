package io.legado.app.utils

import android.graphics.Color
import io.legado.app.receiver.NetworkReceiverTestApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE, application = NetworkReceiverTestApp::class)
class ColorAndChineseUtilsFixTest {

    @Test
    fun argbThreeArgsUsesOpaque255AlphaInsteadOfByteMax127() {
        val c = ColorUtils.argb(10, 20, 30)
        assertEquals(255, Color.alpha(c))
        assertEquals(10, Color.red(c))
        assertEquals(20, Color.green(c))
        assertEquals(30, Color.blue(c))
    }

    @Test
    fun shiftColorLightenAboveMaxValueClampsToBrightNotWrapsAround() {
        // 纯白 V=1.0 再调亮 1.5 倍：V 必须夹取在 [0,1]，不能超出 1.0 造成 RGB 通道计算溢出变暗
        val white = ColorUtils.shiftColor(0xFFFFFFFF.toInt(), 1.5f)
        assertEquals(255, Color.alpha(white))
        assertTrue("调亮纯白结果应为亮色: ${Integer.toHexString(white)}",
            Color.red(white) >= 200 && Color.green(white) >= 200 && Color.blue(white) >= 200)
        // 纯红 V=1.0 调亮 1.1 倍不崩且保持红色主通道高值
        val red = ColorUtils.shiftColor(0xFFFF0000.toInt(), 1.1f)
        assertTrue(Color.red(red) >= 240)
        assertTrue(ColorUtils.adjustAlpha(0xFF123456.toInt(), 2f).let { Color.alpha(it) == 255 })
    }

    @Test
    fun chineseT2sConcurrentInitializationSafeAndConsistent() {
        val pool = Executors.newFixedThreadPool(8)
        try {
            val input = "繁體中文與簡體字轉換測試"
            val expected = ChineseUtils.t2s(input)
            val futures = (1..32).map {
                pool.submit(java.util.concurrent.Callable<String> {
                    repeat(50) {
                        check(ChineseUtils.t2s(input) == expected) { "并发 t2s 结果不一致" }
                        ChineseUtils.t2s(it.toString() + input)
                    }
                    expected
                })
            }
            futures.forEach { it.get(30, TimeUnit.SECONDS) }
            assertTrue(expected.isNotBlank())
            ChineseUtils.fixT2sDict() // 重复显式调用幂等不抛异常
        } finally {
            pool.shutdownNow()
        }
    }
}
