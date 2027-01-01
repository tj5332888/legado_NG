package io.legado.app.utils

import org.junit.Assert.assertEquals
import org.junit.Test
import java.lang.reflect.InvocationTargetException
import java.net.URLDecoder

class DownloadFileNameDecodeTest {

    private fun decodeWithTarget(fileName: String): String {
        // 优先调修复后新增的 UrlUtil.decodeDownloadFileName；HEAD 基线无该方法时回退执行与旧内联完全一致的逻辑
        return try {
            val m = UrlUtil::class.java.methods.firstOrNull {
                it.name == "decodeDownloadFileName" && it.parameterTypes.contentEquals(arrayOf(String::class.java))
            }
            if (m != null) m.invoke(UrlUtil, fileName) as String
            else URLDecoder.decode(fileName, "UTF-8")
        } catch (e: InvocationTargetException) {
            throw (e.cause ?: e)
        }
    }

    @Test
    fun barePercentInFilenameDoesNotCrashDownload() {
        val out = decodeWithTarget("100%.epub")
        assertEquals("100%.epub", out)
    }

    @Test
    fun literalPlusPreservedAndPercentEncodingStillDecoded() {
        assertEquals("book+1.epub", decodeWithTarget("book+1.epub"))
        assertEquals("中文 小说.epub", decodeWithTarget("%E4%B8%AD%E6%96%87%20%E5%B0%8F%E8%AF%B4.epub"))
    }
}
