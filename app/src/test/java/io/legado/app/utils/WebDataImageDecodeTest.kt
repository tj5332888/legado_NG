package io.legado.app.utils

import android.util.Base64
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.lang.reflect.InvocationTargetException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE, application = io.legado.app.receiver.NetworkReceiverTestApp::class)
class WebDataImageDecodeTest {

    private fun decodeTarget(data: String): ByteArray? {
        return try {
            val m = UrlUtil::class.java.methods.firstOrNull {
                it.name == "decodeDataImageBytes" && it.parameterTypes.contentEquals(arrayOf(String::class.java))
            }
            if (m != null) {
                m.invoke(UrlUtil, data) as ByteArray?
            } else {
                // HEAD 基线旧内联 else 分支原样执行
                Base64.decode(data.split(",").toTypedArray()[1], Base64.DEFAULT)
            }
        } catch (e: InvocationTargetException) {
            throw (e.cause ?: e)
        }
    }

    @Test
    fun nonBase64PercentEncodedDataUriDecodedCorrectly() {
        val uri = "data:image/svg+xml,%3Csvg%3Ehello%3C%2Fsvg%3E"
        val bytes = decodeTarget(uri)
        assertEquals("<svg>hello</svg>", bytes?.toString(Charsets.UTF_8))
    }

    @Test
    fun malformedCommaLessInputReturnsNullInsteadOfThrowing() {
        val out = decodeTarget("data:image/png")
        assertNull("非法缺逗号的数据串应返回 null 而不是抛 IndexOutOfBoundsException", out)
    }

    @Test
    fun base64DataUriStillDecodesIdenticallyGuard() {
        val out = decodeTarget("data:image/png;base64,aGVsbG8=")
        assertArrayEquals("hello".toByteArray(Charsets.UTF_8), out)
    }
}
