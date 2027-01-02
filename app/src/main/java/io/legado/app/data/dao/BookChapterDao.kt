package io.legado.app.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import io.legado.app.data.entities.BookChapter
import io.legado.app.data.entities.CatalogOutlineEntry

@Dao
interface BookChapterDao {

    @Query("select url, `index`, isVolume from chapters where bookUrl = :bookUrl order by `index`")
    fun getCatalogOutline(bookUrl: String): List<CatalogOutlineEntry>

    @Query("select url, `index`, isVolume from chapters where bookUrl = :bookUrl and `index` < :maxIndexExclusive order by `index`")
    fun getCatalogOutline(bookUrl: String, maxIndexExclusive: Int): List<CatalogOutlineEntry>

    @Query("select * from chapters where bookUrl = :bookUrl and `index` in (:indices)")
    fun getChaptersByIndices(bookUrl: String, indices: List<Int>): List<BookChapter>

    @Query("SELECT * FROM chapters where bookUrl = :bookUrl and title like '%'||:key||'%' escape '\\' order by `index`")
    fun searchByKey(bookUrl: String, key: String): List<BookChapter>

    fun search(bookUrl: String, key: String): List<BookChapter> =
        searchByKey(bookUrl, escapeChapterSearchKey(key))

    @Query("SELECT * FROM chapters where bookUrl = :bookUrl and `index` >= :start and `index` <= :end and title like '%'||:key||'%' escape '\\' order by `index`")
    fun searchByKey(bookUrl: String, key: String, start: Int, end: Int): List<BookChapter>

    fun search(bookUrl: String, key: String, start: Int, end: Int): List<BookChapter> =
        searchByKey(bookUrl, escapeChapterSearchKey(key), start, end)

    @Query("select * from chapters where bookUrl = :bookUrl order by `index`")
    fun getChapterList(bookUrl: String): List<BookChapter>

    @Query("select * from chapters where bookUrl = :bookUrl and `index` >= :start and `index` <= :end order by `index`")
    fun getChapterList(bookUrl: String, start: Int, end: Int): List<BookChapter>

    @Query("select * from chapters where bookUrl = :bookUrl order by `index` limit :limit offset :offset")
    fun getChapterPage(bookUrl: String, offset: Int, limit: Int): List<BookChapter>

    @Query("select * from chapters where bookUrl = :bookUrl and `index` < :maxIndexExclusive order by `index` limit :limit offset :offset")
    fun getChapterPage(
        bookUrl: String,
        offset: Int,
        limit: Int,
        maxIndexExclusive: Int,
    ): List<BookChapter>

    @Query("select * from chapters where bookUrl = :bookUrl order by `index` desc limit :limit offset :offset")
    fun getChapterPageDescending(bookUrl: String, offset: Int, limit: Int): List<BookChapter>

    @Query("select * from chapters where bookUrl = :bookUrl and `index` < :maxIndexExclusive order by `index` desc limit :limit offset :offset")
    fun getChapterPageDescending(
        bookUrl: String,
        offset: Int,
        limit: Int,
        maxIndexExclusive: Int,
    ): List<BookChapter>

    @Query("SELECT * FROM chapters where bookUrl = :bookUrl and title like '%'||:key||'%' escape '\\' order by `index` limit :limit offset :offset")
    fun searchPageByKey(bookUrl: String, key: String, offset: Int, limit: Int): List<BookChapter>

    fun searchPage(bookUrl: String, key: String, offset: Int, limit: Int): List<BookChapter> =
        searchPageByKey(bookUrl, escapeChapterSearchKey(key), offset, limit)

    @Query("SELECT * FROM chapters where bookUrl = :bookUrl and title like '%'||:key||'%' escape '\\' and `index` < :maxIndexExclusive order by `index` limit :limit offset :offset")
    fun searchPageByKey(
        bookUrl: String,
        key: String,
        offset: Int,
        limit: Int,
        maxIndexExclusive: Int,
    ): List<BookChapter>

    fun searchPage(
        bookUrl: String,
        key: String,
        offset: Int,
        limit: Int,
        maxIndexExclusive: Int,
    ): List<BookChapter> =
        searchPageByKey(bookUrl, escapeChapterSearchKey(key), offset, limit, maxIndexExclusive)

    @Query("SELECT * FROM chapters where bookUrl = :bookUrl and title like '%'||:key||'%' escape '\\' order by `index` desc limit :limit offset :offset")
    fun searchPageDescendingByKey(
        bookUrl: String,
        key: String,
        offset: Int,
        limit: Int,
    ): List<BookChapter>

    fun searchPageDescending(
        bookUrl: String,
        key: String,
        offset: Int,
        limit: Int,
    ): List<BookChapter> =
        searchPageDescendingByKey(bookUrl, escapeChapterSearchKey(key), offset, limit)

    @Query("SELECT * FROM chapters where bookUrl = :bookUrl and title like '%'||:key||'%' escape '\\' and `index` < :maxIndexExclusive order by `index` desc limit :limit offset :offset")
    fun searchPageDescendingByKey(
        bookUrl: String,
        key: String,
        offset: Int,
        limit: Int,
        maxIndexExclusive: Int,
    ): List<BookChapter>

    fun searchPageDescending(
        bookUrl: String,
        key: String,
        offset: Int,
        limit: Int,
        maxIndexExclusive: Int,
    ): List<BookChapter> =
        searchPageDescendingByKey(bookUrl, escapeChapterSearchKey(key), offset, limit, maxIndexExclusive)

    @Query("select * from chapters where bookUrl = :bookUrl and `index` = :index")
    fun getChapter(bookUrl: String, index: Int): BookChapter?

    @Query("select * from chapters where bookUrl = :bookUrl and url = :url")
    fun getChapterByUrl(bookUrl: String, url: String): BookChapter?

    @Query("select * from chapters where bookUrl = :bookUrl and `title` = :title")
    fun getChapter(bookUrl: String, title: String): BookChapter?

    @Query("select count(url) from chapters where bookUrl = :bookUrl")
    fun getChapterCount(bookUrl: String): Int

    @Query("select count(url) from chapters where bookUrl = :bookUrl and `index` < :maxIndexExclusive")
    fun getChapterCount(bookUrl: String, maxIndexExclusive: Int): Int

    @Query("select count(url) from chapters where bookUrl = :bookUrl and title like '%'||:key||'%' escape '\\'")
    fun getChapterCountByKey(bookUrl: String, key: String): Int

    fun getChapterCount(bookUrl: String, key: String): Int =
        getChapterCountByKey(bookUrl, escapeChapterSearchKey(key))

    @Query("select count(url) from chapters where bookUrl = :bookUrl and title like '%'||:key||'%' escape '\\' and `index` < :maxIndexExclusive")
    fun getChapterCountByKey(bookUrl: String, key: String, maxIndexExclusive: Int): Int

    fun getChapterCount(bookUrl: String, key: String, maxIndexExclusive: Int): Int =
        getChapterCountByKey(bookUrl, escapeChapterSearchKey(key), maxIndexExclusive)

    @Query("select count(url) from chapters where bookUrl = :bookUrl and `index` < :chapterIndex")
    fun getChapterPosition(bookUrl: String, chapterIndex: Int): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insert(vararg bookChapter: BookChapter)

    @Update
    fun update(vararg bookChapter: BookChapter)

    @Query("delete from chapters where bookUrl = :bookUrl")
    fun delByBook(bookUrl: String)

    @Query("update chapters set wordCount = :wordCount where bookUrl = :bookUrl and url = :url")
    fun upWordCount(bookUrl: String, url: String, wordCount: String)

}

/** 目录标题搜索统一转义 LIKE 通配符并去掉首尾空白，用户输入的 % _ \ 按字面匹配。 */
internal fun escapeChapterSearchKey(key: String): String = key.trim()
    .replace("\\", "\\\\")
    .replace("%", "\\%")
    .replace("_", "\\_")
