package me.ag2s.umdlib.tool

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.zip.DeflaterOutputStream

/** 纯 JVM 测试：UMD 解压死循环防护与正常解压/文件读写 */
class UmdUtilsDecompressTest {

    private fun zlibCompress(data: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        DeflaterOutputStream(out).use { it.write(data) }
        return out.toByteArray()
    }

    @Test
    fun validCompressedBytesRoundTripAndEmptyInputSafe() {
        val text = "UMD 章节正文测试 ABC 123\n".repeat(500).toByteArray(Charsets.UTF_8)
        val compressed = zlibCompress(text)
        assertArrayEquals(text, UmdUtils.decompress(compressed))
        assertEquals(0, UmdUtils.decompress(ByteArray(0)).size)
    }

    @Test
    fun truncatedCompressedInputThrowsPromptlyInsteadOfInfiniteLoop() {
        val text = "需要解压的长文本内容块".repeat(2000).toByteArray(Charsets.UTF_8)
        val compressed = zlibCompress(text)
        val truncated = compressed.copyOf(compressed.size * 4 / 10) // 只留前 40% 压缩数据

        val pool = Executors.newSingleThreadExecutor { r -> Thread(r).apply { isDaemon = true } } // daemon 防回归时挂死测试 JVM
        try {
            val future = pool.submit(java.util.concurrent.Callable<Throwable?> {
                try {
                    UmdUtils.decompress(truncated)
                    null
                } catch (t: Throwable) {
                    t
                }
            })
            // 旧代码在 !finished() 循环里 inflate 恒返回 0 永久空转：这里 get(3s) 超时抛 TimeoutException 直接失败
            val thrown = future.get(3, TimeUnit.SECONDS)
            org.junit.Assert.assertNotNull("截断输入必须抛出异常而不能正常返回或死循环", thrown)
        } finally {
            pool.shutdownNow()
        }
    }

    @Test
    fun readFileAndSaveFileRoundTripLargeBytes() {
        val dir = createTempDirCompat()
        try {
            val f = java.io.File(dir, "umd-sample.bin")
            val raw = ByteArray(100_000) { (it % 251).toByte() }
            UmdUtils.saveFile(f, raw)
            assertArrayEquals(raw, UmdUtils.readFile(f))
        } finally {
            dir.deleteRecursively()
        }
    }

    private fun createTempDirCompat(): java.io.File =
        java.nio.file.Files.createTempDirectory("umd-test-").toFile()
}
