package io.legado.app.data.dao

/**
 * 将用户自由输入的搜索词转换为 SQL LIKE 字面匹配串：
 * 去掉首尾空白并转义反斜杠、% 与 _，配合查询中的 `escape '\'` 使用，
 * 避免用户搜索 "50%" / "a_b" 时退化为宽泛通配匹配。
 * 只应用于参数本身，SQL 中结构性的 '%' 连接符不受影响。
 */
internal fun escapeSqlLike(key: String): String = key.trim()
    .replace("\\", "\\\\")
    .replace("%", "\\%")
    .replace("_", "\\_")
