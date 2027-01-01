package io.legado.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE, application = io.legado.app.receiver.NetworkReceiverTestApp::class)
class CookieAndBaseUrlTargetTest {

    @Test
    fun getBaseUrlHandlesShortHostWithHttpAndHttps() {
        assertEquals("http://a", NetworkUtils.getBaseUrl("http://a/x"))
        assertEquals("https://a", NetworkUtils.getBaseUrl("https://a/x"))
        assertEquals("http://a", NetworkUtils.getBaseUrl("http://a"))
        assertEquals("https://www.example.com:8443", NetworkUtils.getBaseUrl("https://www.example.com:8443/a/b"))
        assertEquals(null, NetworkUtils.getBaseUrl("example.com"))
    }

    @Test
    fun cookieRemovalTargetsAlwaysUseFullSchemeUrlsAndIncludeHostAndDomainVariants() {
        val targets = cookieRemovalTargets("https://sub.example.com/page?x=1")
        assertTrue(targets.isNotEmpty())
        assertTrue("每个目标 URL 必须带 http(s):// scheme", targets.all { it.first.startsWith("https://") || it.first.startsWith("http://") })
        assertTrue(targets.contains("https://sub.example.com" to ""))
        assertTrue(targets.any { it.second.isNotEmpty() })
        assertTrue(targets.all { !it.first.contains("://http") && !it.first.contains("://https") })

        // 裸域名输入补全 scheme 且全为合法完整 URL
        val bareTargets = cookieRemovalTargets("bare-host.example.com")
        assertTrue(bareTargets.isNotEmpty())
        assertTrue(bareTargets.all { it.first.startsWith("https://") || it.first.startsWith("http://") })
        assertTrue(bareTargets.contains("https://bare-host.example.com" to ""))
    }
}
