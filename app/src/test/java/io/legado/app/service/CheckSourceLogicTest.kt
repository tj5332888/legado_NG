package io.legado.app.service

import com.script.ScriptException
import io.legado.app.data.entities.BookChapter
import io.legado.app.exception.NoStackTraceException
import io.legado.app.exception.TocEmptyException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

/** 纯 JVM 测试：书源校验的端口解析、选章边界与失败分组分类 */
class CheckSourceLogicTest {

    @Test
    fun httpsWithoutExplicitPortUses443AndHttpUses80() {
        assertEquals("example.com" to 443, resolveSourceProbeEndpoint("https://example.com"))
        assertEquals("example.com" to 80, resolveSourceProbeEndpoint("http://example.com"))
        assertEquals("example.com" to 8443, resolveSourceProbeEndpoint("https://example.com:8443/api#frag"))
        assertEquals("example.com" to 443, resolveSourceProbeEndpoint("  https://example.com/  #anchor"))
        assertNull(resolveSourceProbeEndpoint(""))
        assertNull(resolveSourceProbeEndpoint("not a uri"))
    }

    @Test
    fun emptyOrAllVolumeTocThrowsTocEmptyExceptionInsteadOfNoSuchElement() {
        val emptyEx = assertThrows(TocEmptyException::class.java) {
            pickCheckChapters(emptyList())
        }
        // TocEmptyException 是 NoStackTraceException 子类，checkFailureGroup 返回 null 不误标「网站失效」
        assertEquals(null, checkFailureGroup(emptyEx))
        assertEquals(emptyEx.javaClass.simpleName.isNotEmpty(), true)

        val volume = BookChapter(title = "第一卷", url = "第一卷", isVolume = true, bookUrl = "b")
        assertThrows(TocEmptyException::class.java) {
            pickCheckChapters(listOf(volume))
        }
    }

    @Test
    fun pickCheckChaptersFiltersVolumeHeadersAndTakesTwo() {
        val vol = BookChapter(title = "第一卷", url = "第一卷", isVolume = true, bookUrl = "b")
        val c1 = BookChapter(title = "第1章", url = "ch1", bookUrl = "b")
        val c2 = BookChapter(title = "第2章", url = "ch2", bookUrl = "b")
        val c3 = BookChapter(title = "第3章", url = "ch3", bookUrl = "b")
        assertEquals(listOf(c1, c2), pickCheckChapters(listOf(vol, c1, c2, c3)))
    }

    @Test
    fun failureGroupClassificationKeepsBusinessVsGenericSemantics() {
        // 原空目录泄露的 NoSuchElementException 会被误标成「网站失效」，而目录失效经 TocEmptyException 保留原分组
        assertEquals("网站失效", checkFailureGroup(NoSuchElementException("List is empty.")))
        assertEquals("网站失效", checkFailureGroup(java.io.IOException("connect timeout")))
        assertEquals("js失效", checkFailureGroup(ScriptException("js error")))
        assertNull(checkFailureGroup(NoStackTraceException("搜索失效,搜索正文失效")))
    }
}
