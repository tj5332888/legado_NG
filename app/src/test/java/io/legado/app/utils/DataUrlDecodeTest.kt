package io.legado.app.utils

import com.bumptech.glide.load.Options
import io.legado.app.help.glide.FilePathLoader
import io.legado.app.help.glide.LegadoDataUrlLoader
import io.legado.app.model.analyzeRule.AnalyzeUrl
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE, application = io.legado.app.receiver.NetworkReceiverTestApp::class)
class DataUrlDecodeTest {

    @Test
    fun multiLineBase64DecodesFullBytesAndWorksThroughAnalyzeUrl() {
        val bytes = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 1, 2, 3, 4, 5, 6)
        val b64 = android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)
        val wrapped = b64.chunked(5).joinToString("\n")
        val uri = "data:image/png;base64,$wrapped"
        assertTrue(uri.isDataUrl())
        assertArrayEquals(bytes, uri.decodeDataUrl())
        assertArrayEquals(bytes, AnalyzeUrl(uri).getByteArray())
    }

    @Test
    fun nonBase64DataUriKeepsPlusAndQuestionMarkAndUpperCaseScheme() {
        val uri = "DATA:image/svg+xml,<svg>a+b?x=1%2F%3D</svg>"
        assertTrue(uri.isDataUrl())
        assertEquals("<svg>a+b?x=1/=</svg>", String(uri.decodeDataUrl()!!, Charsets.UTF_8))
        assertArrayEquals(uri.decodeDataUrl(), AnalyzeUrl(uri).getByteArray())
    }

    @Test
    fun invalidBase64AndNonDataReturnNull() {
        assertNull("data:image/png;base64,!!!not-valid-base64!!!".decodeDataUrl())
        assertNull("data:image/png;base64".decodeDataUrl())
        assertNull("https://example.com/a.png".decodeDataUrl())
        assertFalse("https://example.com/a.png".isDataUrl())
        assertNull("".decodeDataUrl())
        assertNull(null.decodeDataUrl())
    }

    @Test
    fun loadersRouteDataAndRemoteStringsToCorrectHandler() {
        val loader = LegadoDataUrlLoader()
        assertTrue(loader.handles("data:image/png;base64,AAAA"))
        assertTrue(loader.handles("DATA:image/png;base64,AAAA"))
        assertTrue(loader.handles("  data:image/png;base64,AAAA"))
        assertFalse(loader.handles("https://example.com/a.png"))
        // 默认 mangaOption=false（普通书籍封面/正文图）也必须返回非空 LoadData
        assertNotNull(loader.buildLoadData("data:image/png;base64,AAAA", 0, 0, Options()))

        val fileLoader = FilePathLoader()
        assertTrue(fileLoader.handles("/sdcard/covers/a.jpg"))
        assertFalse(fileLoader.handles("https://example.com/a.jpg"))
        assertFalse(fileLoader.handles("http://example.com/a.jpg"))
        assertFalse(fileLoader.handles("data:image/png;base64,AAAA"))
        assertFalse(fileLoader.handles("file:///sdcard/a.jpg"))
        assertFalse(fileLoader.handles("content://media/1"))
    }
}
