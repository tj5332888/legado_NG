package io.legado.app.help.http

import io.legado.app.help.CacheManager
import io.legado.app.ui.design.theme.InterfaceFontTestApplication
import io.legado.app.utils.NetworkUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = InterfaceFontTestApplication::class)
class CookieManagerMergeAndRemoveTest {

    @Test
    fun mergeAllNullInputsDoesNotThrowAndOverridesInOrder() {
        val m = CookieManager.mergeCookiesToMap(null, null)
        assertTrue(m.isEmpty())
        assertNull(CookieManager.mergeCookies(null, null))

        val merged = CookieManager.mergeCookiesToMap("a=1; b=2", null, "b=3; c=4")
        assertEquals("1", merged["a"])
        assertEquals("3", merged["b"])
        assertEquals("4", merged["c"])
        assertEquals("a=1; b=3; c=4", CookieManager.mergeCookies("a=1; b=2", "b=3; c=4"))
    }

    @Test
    fun removingLastPersistentCookieActuallyClearsDatabaseAndMemoryCache() {
        val domain = "lastcookie-test.example.com"
        val url = "https://$domain/login"
        CookieStore.setCookie(url, "keep=1; lastKey=secret")
        assertEquals("secret", CookieStore.getCookie(url).let { CookieStore.cookieToMap(it)["lastKey"] })

        // 先删非最后一个键
        CookieManager.removeCookie(url, "keep")
        val afterOne = CookieStore.getCookie(url)
        assertFalse("keep 应被删除: $afterOne", afterOne.contains("keep="))
        assertTrue("lastKey 应保留: $afterOne", afterOne.contains("lastKey=secret"))

        // 再删最后一个键：旧代码因 mapToCookie 空 map 返回 null 跳过写入，导致 lastKey 仍残留
        CookieManager.removeCookie(url, "lastKey")
        val afterAll = CookieStore.getCookie(url)
        assertFalse("最后一个 cookie 删除后不应残留 lastKey: $afterAll", afterAll.contains("lastKey"))
        assertEquals("", afterAll)
        assertEquals("", CookieManager.getCookieNoSession(url))
        CookieStore.removeCookie(url)
    }

    @Test
    fun removingLastSessionCookieClearsMemoryCache() {
        val url = "https://lastsession-test.example.com/"
        val domain = NetworkUtils.getSubDomain(url)
        CacheManager.deleteMemory("${domain}_session_cookie")
        CookieStore.setCookie(url, "")
        CacheManager.putMemory("${domain}_session_cookie", "sessA=x; sessB=y")

        CookieManager.removeCookie(url, "sessA")
        assertEquals("sessB=y", CookieManager.getSessionCookie(domain))

        CookieManager.removeCookie(url, "sessB")
        val after = CookieManager.getSessionCookie(domain)
        assertTrue("删完最后一个会话 cookie 后缓存应清空: $after", after.isNullOrEmpty())
        assertFalse(CookieStore.getCookie(url).contains("sessB"))
        CookieStore.removeCookie(url)
    }
}
