package io.legado.app.ui.code

import android.content.Intent
import io.legado.app.help.CacheManager
import java.util.UUID

/**
 * CodeEditActivity 非会话文本的 Intent 传输中转。
 *
 * 超过阈值的文本直接放入 Intent extra 容易在 Binder 事务（约 500KB 悬崖）触发
 * TransactionTooLargeException 或导致进程被系统杀掉；超限时改走进程内纯内存 LRU 中转，
 * Intent 只携带随机 key，读取后即删除缓存（纯内存操作，无磁盘 I/O）。
 */
internal object CodeEditTextTransport {

    internal const val VIA_INTENT_MAX_CHARS = 32_000
    private const val KEY_EXTRA = "codeEditTransportKey"
    private const val CACHE_PREFIX = "codeEditTransport_"

    fun putText(intent: Intent, text: String) {
        if (text.length > VIA_INTENT_MAX_CHARS) {
            val key = UUID.randomUUID().toString().replace("-", "")
            CacheManager.putMemory(CACHE_PREFIX + key, text)
            intent.putExtra(KEY_EXTRA, key)
        } else {
            intent.putExtra("text", text)
        }
    }

    fun readText(intent: Intent?): String? = readFromData(intent)

    fun readFromData(data: Intent?): String? {
        data ?: return null
        val key = data.getStringExtra(KEY_EXTRA)
        if (key != null) {
            val text = CacheManager.getFromMemory(CACHE_PREFIX + key) as? String
            CacheManager.deleteMemory(CACHE_PREFIX + key)
            return text
        }
        return data.getStringExtra("text")
    }
}
