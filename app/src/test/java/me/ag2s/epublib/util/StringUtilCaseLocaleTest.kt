package me.ag2s.epublib.util

import me.ag2s.epublib.domain.MediaTypes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class StringUtilCaseLocaleTest {

    @Test
    fun turkishLocaleDoesNotBreakGifSuffixOrInfoPrefixCheck() {
        val prev = Locale.getDefault()
        try {
            Locale.setDefault(Locale("tr", "TR"))
            assertTrue("土耳其语 Locale 下 'BOOK.GIF'.endsWithIgnoreCase('.gif') 不应因 I->ı 变 .gıf 而失败",
                StringUtil.endsWithIgnoreCase("BOOK.GIF", ".gif"))
            assertTrue("startsWithIgnoreCase 在土耳其语下 'INFO:' 前缀比较也不应受 I->ı 影响",
                StringUtil.startsWithIgnoreCase("INFO:123", "info:"))
            val mt = MediaTypes.determineMediaType("cover.GIF")
            assertNotNull("大写 .GIF 封面文件名在土耳其语下仍应识别出 image/gif 媒体类型", mt)
            assertEquals("image/gif", mt.getName())
        } finally {
            Locale.setDefault(prev)
        }
    }

    @Test
    fun normalCaseInsensitiveBehaviorGuardUnchanged() {
        assertTrue(StringUtil.endsWithIgnoreCase("chapter.HTML", ".html"))
        assertTrue(StringUtil.endsWithIgnoreCase("chapter.html", ".HTML"))
        assertFalse(StringUtil.endsWithIgnoreCase("chapter", ".html"))
        assertFalse(StringUtil.endsWithIgnoreCase("a.htm", ".html"))
        assertTrue(StringUtil.startsWithIgnoreCase("Data:image/png", "data"))
        assertFalse(StringUtil.startsWithIgnoreCase("da", "data"))
    }
}
