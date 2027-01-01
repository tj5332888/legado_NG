package io.legado.app.help

import io.legado.app.data.appDb
import io.legado.app.ui.design.theme.InterfaceFontTestApplication
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = InterfaceFontTestApplication::class)
class CacheManagerTtlTest {

    @Test
    fun thirtyDaySaveTimeDoesNotOverflowIntMultiplication() {
        val key = "test-30d-ttl-" + UUID.randomUUID().toString()
        try {
            val before = System.currentTimeMillis()
            // 30 天 = 2,592,000 秒：原 saveTime * 1000 在 Int 域计算溢出成负数，deadline 直接落到过去
            CacheManager.put(key, "token-30d", saveTime = 2_592_000)
            assertEquals("token-30d", CacheManager.get(key))
            val row = appDb.cacheDao.get(key)
            assertTrue("30 天 TTL 的 deadline 必须在约 30 天后，实际为 ${row?.deadline}", row != null && row.deadline >= before + 2_500_000_000L)
        } finally {
            CacheManager.delete(key)
        }
    }

    @Test
    fun expiredSaveTimeIsNotServedFromMemoryOrDisk() {
        val key = "test-expire-" + UUID.randomUUID().toString()
        try {
            CacheManager.put(key, "short-lived-value", saveTime = 1) // 1 秒有效期
            assertEquals("刚写入应能读到", "short-lived-value", CacheManager.get(key))
            Thread.sleep(1150) // 等待超过 1 秒 TTL
            assertNull("过期后内存中也不应再返回旧值（原 bug 内存命中不看 deadline）", CacheManager.get(key))
            assertNull(CacheManager.get(key, true))
        } finally {
            CacheManager.delete(key)
        }
    }

    @Test
    fun permanentCacheAndPurePutMemoryHaveNoExpiry() {
        val key = "test-perm-" + UUID.randomUUID().toString()
        try {
            CacheManager.put(key, "permanent", saveTime = 0)
            assertEquals("permanent", CacheManager.get(key))

            // 用无过期纯内存接口覆盖后清除 TTL 记录，纯内存值照常可读
            CacheManager.putMemory(key, "mem-only")
            assertEquals("mem-only", CacheManager.get(key))
            CacheManager.deleteMemory(key)
            assertEquals("permanent", CacheManager.get(key))
        } finally {
            CacheManager.delete(key)
        }
    }
}
