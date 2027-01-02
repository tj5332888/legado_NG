package io.legado.app.help

import io.legado.app.ui.design.theme.InterfaceFontTestApplication
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = InterfaceFontTestApplication::class)
class CacheManagerPrefixCleanupTest {

    @Suppress("UNCHECKED_CAST")
    private val deadlines: MutableMap<String, Long>
        get() = CacheManager::class.java.getDeclaredField("memoryDeadlines")
            .apply { isAccessible = true }
            .get(CacheManager) as MutableMap<String, Long>

    @Test
    fun deleteMemoryByPrefixesAlsoClearsTtlDeadlines() {
        val prefix = "test-prefix-cleanup-" + UUID.randomUUID().toString() + ":"
        val keys = listOf(prefix + "a", prefix + "b", "unrelated-" + UUID.randomUUID())
        try {
            keys.forEach { CacheManager.put(it, "v-$it", saveTime = 600) }
            assertTrue("TTL 映射应已建立", keys.all { it in deadlines })

            CacheManager.deleteMemoryByPrefix(prefix)

            assertNull(CacheManager.getFromMemory(keys[0]))
            assertNull(CacheManager.getFromMemory(keys[1]))
            assertFalse("按前缀清理必须同步删除 TTL 映射，否则书源删除/重建会永久泄漏死键", keys[0] in deadlines)
            assertFalse(keys[1] in deadlines)
            assertTrue("非目标前缀的 TTL 映射不应被误删", keys[2] in deadlines)
        } finally {
            keys.forEach(CacheManager::delete)
        }
    }
}
