package io.legado.app.model.analyzeRule

import io.legado.app.receiver.NetworkReceiverTestApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE, application = NetworkReceiverTestApp::class)
class AnalyzeUrlOptionsSafetyTest {

    @Test
    fun pageZeroOrNegativeDoesNotIndexPagesAtMinusOne() {
        val url0 = AnalyzeUrl("https://example.com/list?page=<1,2,3>", page = 0)
        assertTrue("page=0 不应越界崩溃且不应留未替换尖括号: ${url0.url}", url0.url.contains("page=1"))
        val urlNeg = AnalyzeUrl("https://example.com/list?page=<1,2,3>", page = -2)
        assertTrue(urlNeg.url.contains("page=1"))
        val url2 = AnalyzeUrl("https://example.com/list?page=<1,2,3>", page = 2)
        assertTrue(url2.url.contains("page=2"))
        val url99 = AnalyzeUrl("https://example.com/list?page=<1,2,3>", page = 99)
        assertTrue(url99.url.contains("page=3"))
    }

    private fun encodedQueryOf(au: AnalyzeUrl): String? {
        val f = AnalyzeUrl::class.java.getDeclaredField("encodedQuery")
        f.isAccessible = true
        return f.get(au) as String?
    }

    @Test
    fun invalidCharsetFallsBackToUtf8AndEscapeCaseInsensitive() {
        // 旧实现 charset("invalid_charset_xyz") 在构造阶段直接抛 UnsupportedCharsetException
        val au2 = AnalyzeUrl("https://example.com/search?q=中,{\"charset\":\"invalid_charset_xyz\"}")
        assertEquals("q=%E4%B8%AD", encodedQueryOf(au2))

        val esc = AnalyzeUrl("https://example.com/search?q=中,{\"charset\":\"Escape\"}")
        assertEquals("q=%u4E2D", encodedQueryOf(esc))
    }

    @Test
    fun nullHeaderValueSkippedInsteadOfLiteralNullString() {
        val au = AnalyzeUrl("https://example.com/,{\"method\":\"GET\",\"headers\":{\"X-Keep\":\"yes\",\"X-Null\":null}}")
        assertEquals("yes", au.headerMap["X-Keep"])
        assertFalse(au.headerMap.containsKey("X-Null"))
        assertFalse(au.headerMap.containsValue("null"))
    }

    @Test
    fun urlOptionWebViewBooleanNumberAndStringForms() {
        val opt = AnalyzeUrl.UrlOption()
        assertFalse(opt.useWebView())
        opt.setHeaders("{\"a\":\"b\"}") // no-op 保持非空测试链独立
        val zeroNum = AnalyzeUrl.UrlOption(webView = 0)
        assertFalse("数值 webView=0 不应开启 WebView", zeroNum.useWebView())
        val zeroDouble = AnalyzeUrl.UrlOption(webView = 0.0)
        assertFalse(zeroDouble.useWebView())
        val oneNum = AnalyzeUrl.UrlOption(webView = 1)
        assertTrue(oneNum.useWebView())
        assertFalse(AnalyzeUrl.UrlOption(webView = "FALSE").useWebView())
        assertTrue(AnalyzeUrl.UrlOption(webView = "true").useWebView())
        assertTrue(AnalyzeUrl.UrlOption(webView = true).useWebView())
    }

    @Test
    fun nonNumericServerIdAndDelayDoNotThrow() {
        val opt = AnalyzeUrl.UrlOption()
        opt.setServerID("abc")
        assertNull(opt.getServerID())
        opt.setServerID(" 42 ")
        assertEquals(42L, opt.getServerID())
        opt.setWebViewDelayTime("xyz")
        assertNull(opt.getWebViewDelayTime())
        opt.setWebViewDelayTime("1500")
        assertEquals(1500L, opt.getWebViewDelayTime())
    }
}
