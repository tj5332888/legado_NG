package io.legado.app.help.book

import io.legado.app.utils.normalizeFileName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportFileNameSanitizeTest {

    @Test
    fun normalizeFileNameReplacesSeparatorsAndControlCharsAndTrimsDots() {
        assertEquals("盗墓_笔记", "盗墓/笔记".normalizeFileName())
        assertEquals("Re_从零开始", "Re:从零开始".normalizeFileName())
        assertEquals("第一章_上", "  第一章\n上  ".normalizeFileName())
        assertEquals("name", "name...".normalizeFileName())
        assertEquals("chapter___", "chapter\u0000\u001F\u007F".normalizeFileName())
        assertEquals("", " .. ".normalizeFileName())
    }

    @Test
    fun safeExportFileNameSanitizesDefaultAndCustomBases() {
        assertEquals(
            "《盗墓_笔记》-作者.txt",
            safeExportFileName(null, "《盗墓/笔记》-作者", "txt"),
        )
        assertEquals(
            "《Re_从零开始》-作者 [1].epub",
            safeExportFileName(null, "《Re:从零开始》-作者 [1]", "epub"),
        )
        assertEquals("未命名.txt", safeExportFileName("...", "fallback", "txt"))
        assertEquals("默认.epub", safeExportFileName("  ", "默认", "epub"))
        assertEquals("书名_副标题.txt", safeExportFileName("书名/副标题", "默认", "txt"))
    }

    @Test
    fun generatedExportFileNamesNeverContainPathSeparatorsOrControlChars() {
        val samples = listOf(
            "《斗破/苍穹》-天蚕土豆" to "斗破_苍穹",
            "Re:从零开始 - 作者" to "Re_从零开始",
            "CON" to "CON",
            "尾点." to "尾点",
        )
        for ((raw, expectedPart) in samples) {
            val out = safeExportFileName(raw, "fallback", "txt")
            assertTrue(out.endsWith(".txt"))
            assertFalse(out.contains('/'))
            assertFalse(out.contains('\\'))
            assertFalse(out.contains(':'))
            assertTrue(out.contains(expectedPart))
        }
    }
}
