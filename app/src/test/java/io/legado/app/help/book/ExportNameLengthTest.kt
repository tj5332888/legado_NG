package io.legado.app.help.book

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportNameLengthTest {

    @Test
    fun windowsReservedNamesGetUnderscoreSuffix() {
        assertEquals("CON_", normalizeExportFileName("CON"))
        assertEquals("con_", normalizeExportFileName("con"))
        assertEquals("NUL_", normalizeExportFileName("NUL"))
        assertEquals("LPT1_", normalizeExportFileName("LPT1"))
        assertEquals("COM2_", normalizeExportFileName("COM2"))
        assertEquals("CON_.txt", safeExportFileName("CON", "fallback", "txt"))
    }

    @Test
    fun longChineseBookTitleIsCappedAtSafeUtf8BytesWithoutSplittingChars() {
        val title = "超长篇玄幻小说标题" + "章".repeat(200)
        val fileName = safeExportFileName(title, "fallback", "epub")
        assertTrue("文件名应限长在 205 字节内（含 .epub），实际 ${fileName.toByteArray().size}",
            fileName.toByteArray(Charsets.UTF_8).size <= 205)
        assertFalse("截断不能产生半个 UTF-8 字符（U+FFFD）", fileName.contains('\uFFFD'))
        assertTrue("应保留 .epub 后缀", fileName.endsWith(".epub"))
    }

    @Test
    fun longNamesDifferingOnlyInMiddleGetDistinctHashMarkers() {
        val prefix = "长".repeat(80)
        val suffix = "尾".repeat(30)
        val a = safeExportFileName(prefix + "甲" + suffix, "f", "txt")
        val b = safeExportFileName(prefix + "乙" + suffix, "f", "txt")
        assertTrue(a != b)
    }
}
