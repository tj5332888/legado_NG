package io.legado.app.utils

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 纯 JVM 测试：FileUtils 文件过滤、删除、扩展名与排序 */
class FileUtilsOperationsTest {

    @Test
    fun getExtensionParsesFilenameOnlyNotDirectoriesOrUrlQueries() {
        assertEquals("txt", FileUtils.getExtension("a.txt"))
        assertEquals("gz", FileUtils.getExtension("a.tar.gz"))
        assertEquals("", FileUtils.getExtension("README")) // 原实现返回写死的 "ext"
        assertEquals("", FileUtils.getExtension("/dir.name/sub/README"))
        assertEquals("png", FileUtils.getExtension("https://example.com/dir.v2/pic.png?ver=1.2#x.y"))
        assertEquals("", FileUtils.getExtension("http://example.com/download?file=a.txt")) // 点只在 query 里
        assertEquals("", FileUtils.getExtension("file."))
        assertEquals("txt", FileUtils.getExtension("C:\\docs.dir\\note.txt"))
    }

    @Test
    fun listFilesExtensionFilterUsesExactElementsAndDoesNotStackOverflow() {
        val dir = kotlin.io.path.createTempDirectory("listfiles-ext-").toFile()
        try {
            File(dir, "a.txt").writeText("1")
            File(dir, "b.x").writeText("2")   // 原 contentDeepToString("[txt]") 不含 x，但 allow ["t"] 时 b.t 之类会子串误配
            File(dir, "c.t").writeText("3")
            File(dir, "d.md").writeText("4")
            File(dir, "sub.txt").mkdir()     // 目录名带 .txt 也不应作为文件列出

            val txtFiles = FileUtils.listFiles(dir.absolutePath, arrayOf("txt"))!!.map { it.name }.toList()
            assertEquals(listOf("a.txt"), txtFiles)

            // 允许列表 ["t"] 时只能匹配扩展名恰为 t 的 c.t（不能误配 txt 或其它）
            val tFiles = FileUtils.listFiles(dir.absolutePath, arrayOf("t"))!!.map { it.name }.toList()
            assertEquals(listOf("c.t"), tFiles)

            // 单字符串重载传 null：原代码命名参数 allowExtension = null 命中自身无限递归 StackOverflowError
            val allFromStringOverload = FileUtils.listFiles(dir.absolutePath, null as String?)!!
            assertEquals(4, allFromStringOverload.size) // a,b,c,d 四个文件（不含目录 sub.txt）

            // 大小写不敏感匹配扩展名
            assertEquals(1, FileUtils.listFiles(dir.absolutePath, "TXT")!!.size)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun listDirsExcludeUsesExactNamesNotSubstrings() {
        val dir = kotlin.io.path.createTempDirectory("listdirs-exclude-").toFile()
        try {
            listOf("log", "catalog", "log-backup").forEach { File(dir, it).mkdir() }
            val remaining = FileUtils.listDirs(dir.absolutePath, arrayOf("log")).map { it.name }.toSet()
            assertEquals(setOf("catalog", "log-backup"), remaining)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun deleteRecursivelyRemovesSubdirsAndReturnsAccurateBoolean() {
        val base = kotlin.io.path.createTempDirectory("delete-test-").toFile()
        try {
            // 1. delete(file, deleteRootDir = true) 全删并返回 true
            val r1 = File(base, "r1")
            File(r1, "sub/deep").mkdirs()
            File(r1, "a.txt").writeText("1")
            File(r1, "sub/b.txt").writeText("2")
            File(r1, "sub/deep/c.txt").writeText("3")
            assertTrue(FileUtils.delete(r1, true))
            assertFalse(r1.exists())

            // 2. delete(file, deleteRootDir = false)：清空全部内容但保留空根目录且返回 true（原实现返回 false 且残留空子目录）
            val r2 = File(base, "r2")
            File(r2, "sub/deep").mkdirs()
            File(r2, "sub/deep/c.txt").writeText("3")
            assertTrue(FileUtils.delete(r2, false))
            assertTrue(r2.isDirectory)
            assertEquals(0, r2.listFiles()!!.size)

            // 3. 不存在路径返回 false
            assertFalse(FileUtils.delete(File(base, "missing"), true))
        } finally {
            base.deleteRecursively()
        }
    }

    @Test
    fun timeAndSizeSortFollowAscDescConstantsWithoutContractViolation() {
        val dir = kotlin.io.path.createTempDirectory("sort-test-").toFile()
        try {
            val fOld = File(dir, "old.txt").apply { writeText("x"); setLastModified(1_000_000L) }
            val fMid = File(dir, "mid.txt").apply { writeText("xx"); setLastModified(2_000_000L) }
            val fNew = File(dir, "new.txt").apply { writeText("xxx"); setLastModified(3_000_000L) }

            val timeAsc = FileUtils.listFiles(dir.absolutePath, null as java.util.regex.Pattern?, FileUtils.BY_TIME_ASC).map { it.name }
            assertArrayEquals(arrayOf("old.txt", "mid.txt", "new.txt"), timeAsc.toTypedArray())
            val timeDesc = FileUtils.listFiles(dir.absolutePath, null as java.util.regex.Pattern?, FileUtils.BY_TIME_DESC).map { it.name }
            assertArrayEquals(arrayOf("new.txt", "mid.txt", "old.txt"), timeDesc.toTypedArray())

            val sizeAsc = FileUtils.listFiles(dir.absolutePath, null as java.util.regex.Pattern?, FileUtils.BY_SIZE_ASC).map { it.name }
            assertArrayEquals(arrayOf("old.txt", "mid.txt", "new.txt"), sizeAsc.toTypedArray())

            // 相等时间戳/大小排序稳定不抛 Comparison method violates its general contract
            listOf(fOld, fMid, fNew).forEach { it.setLastModified(5_000_000L) }
            assertEquals(3, FileUtils.listFiles(dir.absolutePath, null as java.util.regex.Pattern?, FileUtils.BY_TIME_ASC).size)
        } finally {
            dir.deleteRecursively()
        }
    }
}
