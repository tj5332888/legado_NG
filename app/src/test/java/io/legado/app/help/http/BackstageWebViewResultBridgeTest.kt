package io.legado.app.help.http

import io.legado.app.help.webView.WebJsExtensions
import io.legado.app.help.webView.WebViewPool
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.lang.reflect.Field

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE, application = io.legado.app.receiver.NetworkReceiverTestApp::class)
class BackstageWebViewResultBridgeTest {

    @Test
    fun concurrentBridgesKeepIndependentResultsWithoutSharedCacheKey() {
        val bridgeA = RuleResultBridge("""{"page":1,"title":"第一页结果"}""")
        val bridgeB = RuleResultBridge("""{"page":2,"title":"第二页结果"}""")
        assertEquals("""{"page":1,"title":"第一页结果"}""", bridgeA.read())
        assertEquals("""{"page":2,"title":"第二页结果"}""", bridgeB.read())
        assertEquals("""{"page":1,"title":"第一页结果"}""", bridgeA.read())
    }

    @Suppress("UNCHECKED_CAST")
    @Test
    fun webViewPoolCleansRuleResultBridgeOnAcquireAndRelease() {
        val pool = WebViewPool
        val field = WebViewPool::class.java.getDeclaredField("javascriptInterfaceNames\$delegate")
        field.isAccessible = true
        val lazyDelegate = field.get(pool) as Lazy<*>
        val names = (lazyDelegate.value as Array<*>).filterIsInstance<String>()
        assertTrue("WebViewPool 清理列表应包含 nameRuleResult: $names", WebJsExtensions.nameRuleResult in names)
        assertTrue(WebJsExtensions.nameRuleResult != WebJsExtensions.nameCache)
        assertFalse(WebJsExtensions.nameRuleResult.isBlank())
    }
}
