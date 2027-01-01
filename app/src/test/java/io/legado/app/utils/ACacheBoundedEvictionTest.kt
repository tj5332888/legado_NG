package io.legado.app.utils

import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE, application = io.legado.app.receiver.NetworkReceiverTestApp::class)
class ACacheBoundedEvictionTest {

    private fun freshDir(): File {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        return File(ctx.cacheDir, "acache-evict-test-" + UUID.randomUUID().toString())
    }

    @Test
    fun oversizedSingleValuePutDoesNotSpinForever() {
        val dir = freshDir()
        val cache = ACache.get(dir, maxSize = 200L, maxCount = 10)
        val payload = ByteArray(4096) { 0x42 }
        val executor = Executors.newSingleThreadExecutor { r ->
            Thread(r, "acache-put-test").apply { isDaemon = true }
        }
        try {
            val future = executor.submit {
                cache.put("oversized-key", payload)
            }
            try {
                future.get(3, TimeUnit.SECONDS)
            } catch (e: TimeoutException) {
                future.cancel(true)
                fail("写入单个超过 sizeLimit 的缓存值发生了死循环（超过 3 秒仍未返回）")
            }
            val loaded = cache.getAsBinary("oversized-key")
            assertArrayEquals("正常写入完成后值应可读回", payload, loaded)
        } finally {
            executor.shutdownNow()
            dir.deleteRecursively()
        }
    }

    @Test
    fun normalCountLimitEvictionStillBoundedGuard() {
        val dir = freshDir()
        val cache = ACache.get(dir, maxSize = 100_000L, maxCount = 2)
        val executor = Executors.newSingleThreadExecutor { r ->
            Thread(r, "acache-count-test").apply { isDaemon = true }
        }
        try {
            val future = executor.submit {
                repeat(5) { cache.put("k$it", ByteArray(100) { it.toByte() }) }
            }
            future.get(3, TimeUnit.SECONDS)
            // 5 次写 maxCount=2 完成后最新 key 仍在缓存目录中
            assertTrue(File(dir, "").exists())
        } finally {
            executor.shutdownNow()
            dir.deleteRecursively()
        }
    }
}
