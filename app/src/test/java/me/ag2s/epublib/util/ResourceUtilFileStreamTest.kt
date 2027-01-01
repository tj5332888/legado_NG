package me.ag2s.epublib.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.nio.file.Path

class ResourceUtilFileStreamTest {

    @Test
    fun createResourceFromFileClosesFileStreamSoFileCanBeDeletedImmediately() {
        val file = File.createTempFile("epub-res-util-", ".html")
        val payload = "测试资源内容 0123456789 ".repeat(500).toByteArray(Charsets.UTF_8)
        Files.write(file.toPath(), payload)
        try {
            val res = ResourceUtil.createResource(file)
            assertNotNull(res)
            assertEquals(payload.size.toLong(), res.size)
            // Windows 下只要 FileInputStream 没关闭，文件句柄未释放，Files.delete 会抛 FileSystemException
            try {
                val deleted = Files.deleteIfExists(file.toPath())
                assertTrue("createResource(File) 返回后文件流必须已关闭（文件应可立即删除）", deleted)
            } catch (e: Exception) {
                fail("文件流未关闭导致文件仍被占用无法删除: ${e.javaClass.simpleName}: ${e.message}")
            }
        } finally {
            file.deleteOnExit()
        }
    }
}
