package io.legado.app.ui.book.search

import io.legado.app.data.entities.SearchBook
import java.text.Collator
import java.util.Locale
import java.util.regex.Pattern

/**
 * 搜索结果排序。纯客户端重排，不发起任何网络请求。
 *
 * 当前只提供服务端未提供的「按字数降序」一个维度：结果集默认已按来源数量排好，
 * 再叠加一个字数维度成本最低、收益最直接。
 */
object SearchResultOrdering {

    private val WORD_COUNT_PATTERN: Pattern = Pattern.compile("^([0-9]+(?:\\.[0-9]+)?)\\s*万?字?$")

    /** 中文按拼音排序，避免按 Unicode 码点错乱。 */
    private val collator: Collator = Collator.getInstance(Locale.CHINA)

    /**
     * 把 `wordCount` 解析成可比较的整数（单位：字）。
     *
     * 该字段是**格式化后的字符串**，实际形态并不统一：
     * - `"12345字"`   → 12345
     * - `"12.3万字"`  → 123000
     * - `"12.3万"`    → 123000
     * - `"1.46 MB"`   → null（部分书源把文件大小塞进了该字段）
     * - `""` / `null` → null
     *
     * 解析失败返回 null，由调用方统一排到末尾，不能当成 0 参与比较，
     * 否则「未知字数」会混进最小值里，看起来像真实的极短篇。
     */
    fun parseWordCount(raw: String?): Int? {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return null
        val matcher = WORD_COUNT_PATTERN.matcher(text)
        if (!matcher.matches()) return null
        val number = matcher.group(1)?.toDoubleOrNull() ?: return null
        if (number <= 0.0) return null
        val scaled = if (text.contains('万')) number * 10_000.0 else number
        if (scaled > Int.MAX_VALUE) return Int.MAX_VALUE
        return scaled.toInt()
    }

    fun isSortableByWordCount(books: List<SearchBook>): Boolean =
        books.any { parseWordCount(it.wordCount) != null }

    /**
     * 按字数降序重排。
     *
     * 稳定排序：字数相同、或字数不可解析的条目之间，保持传入列表的原有相对顺序
     * （即默认的来源数量排序），不会因为一次排序把好结果打散。
     * 不可解析的条目统一沉底。
     */
    fun sortByWordCountDescending(books: List<SearchBook>): List<SearchBook> {
        if (books.size < 2) return books
        return books
            .map { it to parseWordCount(it.wordCount) }
            .sortedWith(
                compareByDescending<Pair<SearchBook, Int?>> { it.second != null }
                    .thenByDescending { it.second ?: 0 }
            )
            .map { it.first }
    }

    /** 书名排序，中文按拼音。目前未被菜单使用，留作后续扩展点。 */
    fun sortByName(books: List<SearchBook>, descending: Boolean = false): List<SearchBook> {
        val comparator = Comparator<SearchBook> { a, b -> collator.compare(a.name, b.name) }
        return if (descending) books.sortedWith(comparator.reversed())
        else books.sortedWith(comparator)
    }
}
