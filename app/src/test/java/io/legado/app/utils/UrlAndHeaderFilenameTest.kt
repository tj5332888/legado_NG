package io.legado.app.utils

import io.legado.app.receiver.NetworkReceiverTestApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE, application = NetworkReceiverTestApp::class)
class UrlAndHeaderFilenameTest {

    @Test
    fun contentDispositionPrefersRfc5987FilenameStarOverAsciiFallbackDeterministically() {
        // RFC 5987 标准服务器常同时发 filename* 和 filename 回退：必须稳定优先取 filename* 的 UTF-8 中文名
        repeat(10) {
            val raw = "attachment; filename=\"fallback.txt\"; filename*=UTF-8''%E4%B8%8B%E8%BD%BD%E4%B9%A6.txt"
            assertEquals("下载书.txt", UrlUtil.parseContentDispositionFilename(raw))
        }
        // 带语言标签非空 `UTF-8'zh-CN'...`（原 split("''") 解析不了）
        assertEquals(
            "章节名.epub",
            UrlUtil.parseContentDispositionFilename("attachment; filename*=UTF-8'zh-CN'%E7%AB%A0%E8%8A%82%E5%90%8D.epub")
        )
    }

    @Test
    fun quotedSemicolonEscapedQuotesAndPathTraversalAreHandledSafely() {
        // 引号内带分号的文件名不能被分号切开（旧实现按 ; 硬切会得到 "a 半名）
        assertEquals("a;b.pdf", UrlUtil.parseContentDispositionFilename("attachment; filename=\"a;b.pdf\""))
        // 服务端恶意或错误返回完整路径/相对穿越路径时只保留纯文件名
        assertEquals("evil.txt", UrlUtil.parseContentDispositionFilename("attachment; filename=\"../../evil.txt\""))
        assertEquals("win.txt", UrlUtil.parseContentDispositionFilename("attachment; filename=\"C:\\\\fake\\\\win.txt\""))
        // 缺 '' 分隔符的畸形 filename* 不崩溃，回退到有效 filename
        assertEquals(
            "ok.txt",
            UrlUtil.parseContentDispositionFilename("attachment; filename*=broken; filename=ok.txt")
        )
        assertNull(UrlUtil.parseContentDispositionFilename("attachment; filename=\"..\"; filename*=UTF-8''"))
        assertNull(UrlUtil.parseContentDispositionFilename("attachment; size=123"))
    }

    @Test
    fun plusSignInRfc5987IsLiteralNotSpaceAndDecodePercentBytesPreservesInvalid() {
        // RFC 5987 中 '+' 是字面字符不是空格（URLDecoder 会误把 '+' 转空格）
        assertEquals("a+b.pdf", UrlUtil.parseContentDispositionFilename("attachment; filename*=UTF-8''a+b.pdf"))
        assertEquals("100%okA", UrlUtil.decodePercentBytes("100%ok%41", Charsets.UTF_8))
    }

    @Test
    fun jsUrlQueryParamsDecodeKeysHandleBareFlagsAndSurviveMalformedPercent() {
        val url = JsURL("https://example.com:8080/path/p?a%20b=hello+world&flag&100%25=x&bad=100%&empty=&a=b=c")
        val sp = url.searchParams!!
        assertEquals("hello world", sp["a b"]) // key 百分号与 + 解码
        assertEquals("", sp["flag"])          // 裸 flag 参数按 URLSearchParams 值为 ""（旧实现直接丢弃）
        assertEquals("x", sp["100%"])
        assertEquals("100%", sp["bad"])       // 非法 % 转义回退原字符串不抛 IllegalArgumentException（旧实现直接崩）
        assertEquals("", sp["empty"])
        assertEquals("b=c", sp["a"])
        assertEquals("example.com", url.host)
        assertEquals("https://example.com:8080", url.origin)
        assertEquals("/path/p", url.pathname)
    }
}