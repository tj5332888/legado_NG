package io.legado.app.data.dao

import android.database.Cursor
import androidx.sqlite.db.SimpleSQLiteQuery
import io.legado.app.data.entities.BookSource
import java.io.ByteArrayOutputStream

/**
 * 大书源脚本/库字段防 CursorWindow 超限读取辅助。
 *
 * Android SQLite 默认 CursorWindow 上限约 2MB：当单行 mainJs/jsLib 脚本超过窗口时，部分设备会把整行
 * 静默丢弃（上层误判书源不存在）或直接抛 SQLiteBlobTooBigException/SQLiteException。这里在常规直读
 * 拿不到行但库内实际存在时，改用「大列置 NULL 投影 + 按 512KB 字节块 substr 读取后拼完整 UTF-8 字节」还原。
 */
private val LARGE_TEXT_COLUMNS = setOf("mainJs", "jsLib")
private const val CHUNK_BYTES = 512 * 1024
private const val KEYS_PER_QUERY = 100

internal fun readBookSourceSafely(dao: BookSourceDao, key: String): BookSource? {
    val direct = runCatching { dao.getBookSourceDirect(key) }.getOrNull()
    if (direct != null) return direct
    // 直读返回 null 可能是真不存在，也可能是整行太大被 CursorWindow 丢弃：用轻量 EXISTS 确认后回退分块读
    if (!runCatching { dao.has(key) }.getOrDefault(false)) return null
    return readBookSourceChunked(dao, key)
}

internal fun readBookSourcesSafely(dao: BookSourceDao, keys: List<String>): List<BookSource> {
    val distinctKeys = keys.distinct()
    if (distinctKeys.isEmpty()) return emptyList()
    val out = ArrayList<BookSource>(distinctKeys.size)
    for (batch in distinctKeys.chunked(KEYS_PER_QUERY)) {
        val batchMap = HashMap<String, BookSource>(batch.size)
        runCatching { dao.getBookSourcesDirect(batch) }.getOrNull()?.let { list ->
            list.forEach { batchMap[it.bookSourceUrl] = it }
        }
        for (k in batch) {
            val found = batchMap[k]
            if (found != null) {
                out.add(found)
            } else {
                readBookSourceChunked(dao, k)?.let(out::add)
            }
        }
    }
    return out
}

internal fun readMainJsSafely(dao: BookSourceDao, key: String): String? =
    readLargeTextColumnChunked(dao, key, "mainJs")

internal fun readBookSourceChunked(dao: BookSourceDao, key: String): BookSource? {
    val allColumns = dao.rawQueryCursor(SimpleSQLiteQuery("SELECT * FROM book_sources LIMIT 0", emptyArray<Any>()))
        .use { cursor: Cursor -> cursor.columnNames?.toList() ?: emptyList() }
    if (allColumns.isEmpty()) return null
    // 把可能超大的 mainJs / jsLib 列在 SQL 层置 NULL，保证整行元数据投影始终远小于 CursorWindow
    val projection = allColumns.joinToString(", ") { col ->
        if (col in LARGE_TEXT_COLUMNS) "NULL AS \"$col\"" else "\"$col\""
    }
    val entity = dao.rawQueryBookSources(
        SimpleSQLiteQuery("SELECT $projection FROM book_sources WHERE bookSourceUrl = ?", arrayOf<Any>(key))
    ).firstOrNull() ?: return null
    entity.mainJs = readLargeTextColumnChunked(dao, key, "mainJs")
    entity.jsLib = readLargeTextColumnChunked(dao, key, "jsLib")
    return entity
}

private fun readLargeTextColumnChunked(dao: BookSourceDao, key: String, column: String): String? {
    require(column in LARGE_TEXT_COLUMNS) { "Unsupported large column: $column" }
    // SQLite substr 对 BLOB 为 1-based 字节下标；用 cast as blob 避免多字节字符在边界截断成乱码
    val sql = """
        SELECT CASE WHEN "$column" IS NOT NULL THEN
            coalesce(substr(cast("$column" AS BLOB), ?, ?), X'') END
        FROM book_sources WHERE bookSourceUrl = ?
    """
    fun readChunk(offset: Int): ByteArray? =
        dao.rawQueryCursor(SimpleSQLiteQuery(sql, arrayOf<Any>(offset + 1, CHUNK_BYTES, key))).use { cursor ->
            if (cursor.moveToFirst()) {
                if (cursor.isNull(0)) null else cursor.getBlob(0)
            } else {
                null
            }
        }

    val first = readChunk(0) ?: return null
    if (first.size < CHUNK_BYTES) return first.decodeToString()
    val bytes = ByteArrayOutputStream(CHUNK_BYTES * 2)
    bytes.write(first)
    while (true) {
        val next = readChunk(bytes.size()) ?: break
        if (next.isEmpty()) break
        bytes.write(next)
        if (next.size < CHUNK_BYTES) break
    }
    return bytes.toString("UTF-8")
}

/** 全量/启用书源列表在含超大行时直读会抛 SQLiteBlobTooBigException：按轻量 allPart 键序保留直读结果并分块补齐缺失行。 */
internal fun readBookSourceListSafely(
    dao: BookSourceDao,
    enabledOnly: Boolean,
    direct: () -> List<BookSource>,
): List<BookSource> {
    val directList = runCatching(direct).getOrNull()
    val keys = dao.allPart.asSequence()
        .filter { !enabledOnly || it.enabled }
        .map { it.bookSourceUrl }
        .toList()
    if (directList != null && directList.size == keys.size) return directList
    val directMap = HashMap<String, BookSource>()
    directList.orEmpty().forEach { item ->
        if (!directMap.containsKey(item.bookSourceUrl)) directMap[item.bookSourceUrl] = item
    }
    return keys.mapNotNull { key -> directMap[key] ?: readBookSourceChunked(dao, key) }
}
