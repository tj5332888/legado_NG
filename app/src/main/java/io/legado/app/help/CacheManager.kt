package io.legado.app.help

import android.webkit.JavascriptInterface
import androidx.annotation.Keep
import androidx.collection.LruCache
import io.legado.app.data.appDb
import io.legado.app.data.entities.Cache
import io.legado.app.model.analyzeRule.QueryTTF
import io.legado.app.utils.ACache
import io.legado.app.utils.memorySize

private val queryTTFMap = LruCache<String, QueryTTF>(4)

/**
 * 最多只缓存50M的数据,防止OOM
 */
private val memoryLruCache = object : LruCache<String, Any>(1024 * 1024 * 50) {

    override fun sizeOf(key: String, value: Any): Int {
        return value.toString().memorySize()
    }

}

object AppCacheManager {

    fun put(key: String, queryTTF: QueryTTF) {
        queryTTFMap.put(key, queryTTF)
    }

    fun getQueryTTF(key: String): QueryTTF? {
        return queryTTFMap[key]
    }

    internal fun clearSourceVariables(matches: (String) -> Boolean) {
        memoryLruCache.snapshot().keys.forEach {
            if (matches(it)) {
                CacheManager.deleteMemory(it)
            }
        }
    }

}


@Keep
@Suppress("unused")
object CacheManager {

    private val memoryDeadlines = java.util.concurrent.ConcurrentHashMap<String, Long>()

    /**
     * saveTime 单位为秒
     */
    @JvmOverloads
    fun put(key: String, value: Any, saveTime: Int = 0) {
        // 先用 Long 计算乘法，避免 30 天（2,592,000 秒）等 TTL 在 Int * 1000 时溢出为负数导致写库即过期
        val deadline =
            if (saveTime == 0) 0 else System.currentTimeMillis() + saveTime.toLong() * 1000L
        when (value) {
            is ByteArray -> {
                deleteMemory(key)
                ACache.get().put(key, value, saveTime)
            }
            else -> {
                val valueStr = value.toString()
                memoryLruCache.put(key, valueStr)
                memoryDeadlines[key] = deadline
                val cache = Cache(key, valueStr, deadline)
                appDb.cacheDao.insert(cache)
            }
        }
    }

    fun putMemory(key: String, value: Any) {
        memoryLruCache.put(key, value)
        // 纯内存缓存接口写入的键不带 saveTime 语义，清除可能残留的 TTL 记录
        memoryDeadlines.remove(key)
    }

    //从内存中获取数据 使用lruCache
    fun getFromMemory(key: String): Any? {
        return memoryLruCache[key]
    }

    fun deleteMemory(key: String) {
        memoryLruCache.remove(key)
        memoryDeadlines.remove(key)
    }

    internal fun deleteMemoryByPrefix(prefix: String) {
        deleteMemoryByPrefixes(listOf(prefix))
    }

    internal fun deleteMemoryByPrefixes(prefixes: Collection<String>) {
        if (prefixes.isEmpty()) return
        memoryLruCache.snapshot().keys.forEach { key ->
            if (prefixes.any(key::startsWith)) {
                memoryLruCache.remove(key)
                // 与 deleteMemory 保持一致：同时清掉 TTL 记录，避免按前缀清理书源缓存时长期残留死键
                memoryDeadlines.remove(key)
            }
        }
    }

    fun get(key: String): String? {
        val now = System.currentTimeMillis()
        getFromMemory(key)?.let { cached ->
            if (cached is String) {
                val dl = memoryDeadlines[key] ?: 0L
                if (dl == 0L || dl > now) return cached
                // 内存条目已过期：清除内存项，继续回落检查数据库（磁盘条目同样按 deadline 判断）
                deleteMemory(key)
            }
        }
        val cache = appDb.cacheDao.get(key)
        if (cache != null && (cache.deadline == 0L || cache.deadline > now)) {
            return cache.value?.also {
                memoryLruCache.put(key, it)
                memoryDeadlines[key] = cache.deadline
            }
        }
        return null
    }

    fun get(key: String, onlyDisk: Boolean): String? {
        if (!onlyDisk) {
            return get(key)
        }
        val cache = appDb.cacheDao.get(key)
        if (cache != null && (cache.deadline == 0L || cache.deadline > System.currentTimeMillis())) {
            return cache.value
        }
        return null
    }

    fun getInt(key: String): Int? {
        getFromMemory(key)?.let {
            if (it is Int) return it
        }
        return get(key, true)?.toIntOrNull()
    }

    fun getLong(key: String): Long? {
        getFromMemory(key)?.let {
            if (it is Long) return it
        }
        return get(key, true)?.toLongOrNull()
    }

    fun getDouble(key: String): Double? {
        getFromMemory(key)?.let {
            if (it is Double) return it
        }
        return get(key, true)?.toDoubleOrNull()
    }

    fun getFloat(key: String): Float? {
        getFromMemory(key)?.let {
            if (it is Float) return it
        }
        return get(key, true)?.toFloatOrNull()
    }

    fun getByteArray(key: String): ByteArray? {
        return ACache.get().getAsBinary(key)
    }

    fun putFile(key: String, value: String, saveTime: Int = 0) {
        ACache.get().put(key, value, saveTime)
    }

    fun getFile(key: String): String? {
        return ACache.get().getAsString(key)
    }

    fun delete(key: String) {
        appDb.cacheDao.delete(key)
        deleteMemory(key)
        ACache.get().remove(key)
    }
}

@Keep
@Suppress("unused")
object WebCacheManager {
    @JvmOverloads
    @JavascriptInterface
    fun put(key: String, value: String, saveTime: Int = 0) {
        CacheManager.put(key, value, saveTime)
    }
    @JavascriptInterface
    fun putMemory(key: String, value: String) {
        CacheManager.putMemory(key, value)
    }
    @JavascriptInterface
    fun getFromMemory(key: String): String? {
        return CacheManager.getFromMemory(key)?.toString()
    }
    @JavascriptInterface
    fun deleteMemory(key: String) {
        CacheManager.deleteMemory(key)
    }
    @JavascriptInterface
    fun get(key: String): String? {
        return CacheManager.get(key)
    }
    @JavascriptInterface
    fun get(key: String, onlyDisk: Boolean): String? {
        return CacheManager.get(key, onlyDisk)
    }
    @JavascriptInterface
    fun putFile(key: String, value: String, saveTime: Int = 0) {
        CacheManager.putFile(key, value, saveTime)
    }
    @JavascriptInterface
    fun getFile(key: String): String? {
        return CacheManager.getFile(key)
    }
    @JavascriptInterface
    fun delete(key: String) {
        CacheManager.delete(key)
    }
}
