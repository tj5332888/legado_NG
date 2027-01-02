package io.legado.app.data.dao

import androidx.room.*
import io.legado.app.data.entities.Bookmark
import kotlinx.coroutines.flow.Flow


@Dao
interface BookmarkDao {

    @get:Query(
        """
        select * from bookmarks order by bookName collate localized, bookAuthor collate localized, chapterIndex, chapterPos
    """
    )
    val all: List<Bookmark>

    @Query("select * from bookmarks order by bookName collate localized, bookAuthor collate localized, chapterIndex, chapterPos")
    fun flowAll(): Flow<List<Bookmark>>

    @Query(
        """select * from bookmarks 
        where bookName = :bookName and bookAuthor = :bookAuthor 
        order by chapterIndex"""
    )
    fun flowByBook(bookName: String, bookAuthor: String): Flow<List<Bookmark>>

    @Query(
        """SELECT * FROM bookmarks
        where bookName = :bookName and bookAuthor = :bookAuthor
        and (chapterName like '%'||:key||'%' escape '\' or content like '%'||:key||'%' escape '\')
        order by chapterIndex"""
    )
    fun flowSearchByKey(bookName: String, bookAuthor: String, key: String): Flow<List<Bookmark>>

    fun flowSearch(bookName: String, bookAuthor: String, key: String): Flow<List<Bookmark>> =
        flowSearchByKey(bookName, bookAuthor, escapeBookmarkSearchKey(key))

    @Query(
        """select * from bookmarks 
        where bookName = :bookName and bookAuthor = :bookAuthor 
        order by chapterIndex"""
    )
    fun getByBook(bookName: String, bookAuthor: String): List<Bookmark>

    @Query(
        """SELECT * FROM bookmarks
        where bookName = :bookName and bookAuthor = :bookAuthor
        and (chapterName like '%'||:key||'%' escape '\' or content like '%'||:key||'%' escape '\')
        order by chapterIndex"""
    )
    fun searchByKey(bookName: String, bookAuthor: String, key: String): List<Bookmark>

    fun search(bookName: String, bookAuthor: String, key: String): List<Bookmark> =
        searchByKey(bookName, bookAuthor, escapeBookmarkSearchKey(key))

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insert(vararg bookmark: Bookmark)

    @Query("""SELECT * FROM bookmarks WHERE bookmarkType = :bookmarkType
        AND bookName = :bookName AND bookAuthor = :bookAuthor
        AND chapterIndex = :chapterIndex AND chapterPos = :chapterPos
        AND endChapterIndex = :endChapterIndex
        AND (endChapterIndex > chapterIndex OR endChapterPos > chapterPos)
        AND (endChapterPos = :endChapterPos OR bookText = :bookText)
        ORDER BY time DESC LIMIT 1""")
    fun findTextHighlight(bookName: String, bookAuthor: String, chapterIndex: Int,
                          chapterPos: Int, endChapterIndex: Int, endChapterPos: Int, bookText: String,
                          bookmarkType: Int): Bookmark?

    @Transaction
    fun getOrInsertTextHighlight(bookmark: Bookmark): Bookmark {
        require(bookmark.isTextHighlight)
        return findTextHighlight(bookmark.bookName, bookmark.bookAuthor, bookmark.chapterIndex,
            bookmark.chapterPos, bookmark.endChapterIndex, bookmark.endChapterPos, bookmark.bookText,
            bookmark.bookmarkType)
            ?: bookmark.also { insert(it) }
    }

    @Update
    fun update(bookmark: Bookmark)

    @Delete
    fun delete(vararg bookmark: Bookmark)

}

/** 书签关键词统一去掉首尾空白并转义 LIKE 通配符，使 % _ \ 按字面搜索且不跨书泄漏。 */
internal fun escapeBookmarkSearchKey(key: String): String = key.trim()
    .replace("\\", "\\\\")
    .replace("%", "\\%")
    .replace("_", "\\_")
