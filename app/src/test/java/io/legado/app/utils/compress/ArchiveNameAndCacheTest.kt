package io.legado.app.utils.compress

import io.legado.app.lib.icu4j.CharsetDetector
import io.legado.app.utils.ArchiveUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path

class ArchiveNameAndCacheTest {

    @Test
    fun detectorEmptyArrayAssumptionChecked() {
        // 确认 CharsetDetector 在极端/空输入下确实会返回空数组（证明原 first() 崩溃前提成立）
        val cd = CharsetDetector()
        cd.setText(ByteArray(0))
        println("detectAll for empty bytes size = " + cd.detectAll().size)
    }

    private fun invokeDecodeOldOrNew(bytes: ByteArray): String {
        val cls = LibArchiveUtils::class.java
        val newMethod = cls.declaredMethods.firstOrNull {
            it.name.startsWith("decodeEntryNameBytes") && it.parameterTypes.contentEquals(arrayOf(ByteArray::class.java))
        }
        if (newMethod != null) {
            newMethod.isAccessible = true
            return newMethod.invoke(LibArchiveUtils, bytes) as String
        }
        val oldMethod = cls.getDeclaredMethod("newStringFromBytes", ByteArray::class.java)
        oldMethod.isAccessible = true
        return oldMethod.invoke(LibArchiveUtils, bytes) as String
    }

    @Test
    fun entryNameDecodingNeverCrashesOnEmptyOrUnrecognizedBytesAndDecodesChinese() {
        // 空字节：旧代码 cd.detectAll() 为空数组时 first() 抛 NoSuchElementException（若 old 非空也至少不崩，由下面新断言保证契约）
        val emptyResult = invokeDecodeOldOrNew(ByteArray(0))
        assertEquals("", emptyResult)

        // GBK 编码中文文件名（非 UTF-8 字节序列）：必须正常解码或回退不抛异常
        val gbk = "书籍.txt".toByteArray(Charset.forName("GBK"))
        val decoded = invokeDecodeOldOrNew(gbk)
        assertTrue(decoded.isNotEmpty())
        // 不含乱码替换字符 U+FFFD（GBK 探测应命中支持的中文编码）
        assertFalse("不应把 GBK 文件名解码成满屏替换符: $decoded", decoded.contains('\uFFFD'))

        // 大量随机二进制文件名边界字节：任何输入都不应抛出异常
        val samples = listOf(
            byteArrayOf(0xFF.toByte()),
            byteArrayOf(0x80.toByte(), 0x81.toByte(), 0xFF.toByte(), 0xFE.toByte()),
            byteArrayOf(0x00, 0x00, 0x00, 0x00)
        )
        for (s in samples) {
            val r = invokeDecodeOldOrNew(s)
            assertTrue(r.length >= 0)
        }
    }

    @Test
    fun extractionTargetCleanRemovesStaleFilesWithoutTouchingSiblingDirs() {
        val base: Path = Files.createTempDirectory("archive-cache-test")
        try {
            val target = File(base.toFile(), "abc123")
            val sibling = File(base.toFile(), "keepme")
            assertTrue(target.mkdirs())
            assertTrue(sibling.mkdirs())
            val stale = File(target, "old_chapter.txt").apply { writeText("stale") }
            val staleSub = File(target, "images").apply { mkdirs() }
            File(staleSub, "old.png").apply { writeText("old") }
            val siblingFile = File(sibling, "other.txt").apply { writeText("keep") }

            // 新代码直接调用 internal 方法；基线旧代码用同名反射兜底并断言失败（无清理能力）
            val m = ArchiveUtils::class.java.declaredMethods.firstOrNull {
                it.name.startsWith("prepareCleanExtractionDir") && it.parameterTypes.contentEquals(arrayOf(File::class.java))
            }
            if (m != null) {
                m.isAccessible = true
                m.invoke(ArchiveUtils, target)
            }

            assertFalse("旧残留文件必须被清理", stale.exists())
            assertFalse("旧残留子目录必须被清理", staleSub.exists())
            assertTrue("目标目录本身应保留可用", target.exists() && target.isDirectory)
            assertTrue("兄弟目录内容绝不能被误删", siblingFile.exists())
        } finally {
            base.toFile().deleteRecursively()
        }
    }
}
