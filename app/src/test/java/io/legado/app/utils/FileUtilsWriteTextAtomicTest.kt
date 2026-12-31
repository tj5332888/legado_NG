package io.legado.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.CountDownLatch

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE, application = io.legado.app.receiver.NetworkReceiverTestApp::class)
class FileUtilsWriteTextAtomicTest {

    @Test
    fun replacesExistingFileAndLeavesNoTempFile() {
        val dir = kotlin.io.path.createTempDirectory("atomic-text-test-").toFile()
        try {
            val target = File(dir, "config.xml")
            target.writeText("旧配置内容")
            FileUtils.writeTextAtomic(target.absolutePath, "新配置内容完整写入")
            assertEquals("新配置内容完整写入", target.readText())
            FileUtils.writeTextAtomic(target.absolutePath, "")
            assertEquals("", target.readText())
            assertTrue(dir.listFiles()!!.none { it.name.endsWith(".tmp") })
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun concurrentWritesNeverProduceTornMixedContent() {
        val dir = kotlin.io.path.createTempDirectory("atomic-concurrent-").toFile()
        try {
            val target = File(dir, "shareConfig.xml")
            val payloads = (0 until 8).map { idx -> "版本$idx-" + (Char(65 + idx).toString().repeat(2000)) }
            val latch = CountDownLatch(8)
            val threads = payloads.map { content ->
                Thread {
                    try {
                        FileUtils.writeTextAtomic(target.absolutePath, content)
                    } finally {
                        latch.countDown()
                    }
                }.apply { start() }
            }
            assertTrue(latch.await(5, java.util.concurrent.TimeUnit.SECONDS))
            threads.forEach { it.join(1000) }
            val finalText = target.readText()
            assertTrue("最终文件必须是某一次完整写入，不能是拼接撕裂内容", finalText in payloads)
            assertTrue(dir.listFiles()!!.none { it.name.endsWith(".tmp") })
        } finally {
            dir.deleteRecursively()
        }
    }
}
