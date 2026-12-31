package io.legado.app.utils

import io.legado.app.utils.compress.ZipUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ZipContentAndPathSafetyTest {

    private fun zipOf(vararg items: Pair<String, String>): ByteArray {
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { zos ->
            for ((name, content) in items) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(content.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
        }
        return bos.toByteArray()
    }

    @Test
    fun readEntryBytesFindsEntriesAtAnyIndexWithoutSkippingAlternates() {
        val bytes = zipOf(
            "first.txt" to "AAA",
            "second.txt" to "BBB-second-目标",
            "third.txt" to "CCC",
            "dir/" to "",
            "fourth.txt" to "DDD",
        )
        // 修复前循环体里多调一次 nextEntry：索引 1（second.txt）会被直接吞掉跳过
        assertEquals(
            "BBB-second-目标",
            String(ZipUtils.readEntryBytes(ByteArrayInputStream(bytes), "second.txt")!!, Charsets.UTF_8),
        )
        assertEquals(
            "CCC",
            String(ZipUtils.readEntryBytes(ByteArrayInputStream(bytes), "third.txt")!!, Charsets.UTF_8),
        )
        assertEquals(
            "DDD",
            String(ZipUtils.readEntryBytes(ByteArrayInputStream(bytes), "fourth.txt")!!, Charsets.UTF_8),
        )
        assertNull(ZipUtils.readEntryBytes(ByteArrayInputStream(bytes), "missing.txt"))
    }

    @Test
    fun readEntryBytesEnforcesSizeLimitAndSkipsDirectoryMatch() {
        val big = zipOf("big.bin" to "x".repeat(500))
        try {
            ZipUtils.readEntryBytes(ByteArrayInputStream(big), "big.bin", maxBytes = 100)
            throw AssertionError("超过 maxBytes 应抛 IllegalArgumentException")
        } catch (_: IllegalArgumentException) {
            // expected
        }
        // 同名目录条目不应作为文件返回
        val dirOnly = zipOf("folder/" to "")
        assertNull(ZipUtils.readEntryBytes(ByteArrayInputStream(dirOnly), "folder/"))
    }

    @Test
    fun unZipToPathBlocksSiblingPrefixEscapeAndParentTraversal() {
        val root = kotlin.io.path.createTempDirectory("zip-slip-test-").toFile()
        try {
            val target = java.io.File(root, "restore")
            assertTrue(target.mkdirs())
            val sibling = java.io.File(root, "restore_evil")
            assertTrue(sibling.mkdirs())

            // 1. 同前缀兄弟目录穿越：目标目录名 "restore"，条目 "../restore_evil/pwn.txt"
            //    规范路径为 ".../restore_evil/pwn.txt"，旧 String.startsWith(".../restore") 会误判为安全！
            val siblingEscape = zipOf("../restore_evil/pwn.txt" to "pwned")
            val e1 = runCatching {
                ZipUtils.unZipToPath(ByteArrayInputStream(siblingEscape), target)
            }.exceptionOrNull()
            assertTrue("同前缀兄弟目录穿越必须抛 SecurityException，实际: $e1", e1 is SecurityException)
            assertFalse("不能在目标目录外创建 pwn.txt", java.io.File(sibling, "pwn.txt").exists())

            // 2. 普通上级目录穿越
            val parentEscape = zipOf("../../outside.txt" to "evil")
            assertTrue(runCatching {
                ZipUtils.unZipToPath(ByteArrayInputStream(parentEscape), target)
            }.exceptionOrNull() is SecurityException)

            // 3. 合法子目录正常解压
            val ok = zipOf("sub/ok.txt" to "正常内容")
            val written = ZipUtils.unZipToPath(ByteArrayInputStream(ok), target)
            assertEquals(1, written.size)
            assertEquals("正常内容", java.io.File(target, "sub/ok.txt").readText())
        } finally {
            root.deleteRecursively()
        }
    }
}
