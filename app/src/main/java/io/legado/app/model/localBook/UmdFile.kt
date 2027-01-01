package io.legado.app.model.localBook

import io.legado.app.data.entities.Book
import io.legado.app.data.entities.BookChapter
import io.legado.app.utils.DebugLog
import io.legado.app.utils.FileUtils
import io.legado.app.utils.printOnDebug
import me.ag2s.umdlib.domain.UmdBook
import me.ag2s.umdlib.umd.UmdReader
import java.io.File
import java.io.InputStream

class UmdFile(var book: Book) {
    companion object : BaseLocalBookParse {
        private var uFile: UmdFile? = null

        @Synchronized
        private fun getUFile(book: Book, reload: Boolean = false): UmdFile {
            if (reload || uFile == null || uFile?.book?.bookUrl != book.bookUrl) {
                uFile = UmdFile(book)
                return uFile!!
            }
            uFile?.book = book
            return uFile!!
        }

        @Synchronized
        override fun getChapterList(book: Book): ArrayList<BookChapter> {
            return getUFile(book).getChapterList()
        }

        @Synchronized
        override fun getContent(book: Book, chapter: BookChapter): String? {
            return getUFile(book).getContent(chapter)
        }

        @Synchronized
        override fun getImage(
            book: Book,
            href: String
        ): InputStream? {
            return getUFile(book).getImage(href)
        }


        @Synchronized
        override fun upBookInfo(book: Book) {
            return getUFile(book).upBookInfo()
        }

        @Synchronized
        override fun upCover(book: Book, force: Boolean): Boolean =
            extractBookCover(File(book.coverUrl?.takeIf { it.isNotBlank() } ?: LocalBook.getCoverPath(book)), force) {
                getUFile(book, reload = force).upBookCover(fastCheck = !force)
            }
    }


    private var umdBook: UmdBook? = null
        get() {
            if (field != null) {
                return field
            }
            field = readUmd()
            return field
        }

    init {
        upBookCover(true)
    }

    private fun readUmd(): UmdBook? {
        // UmdReader 会把章节标题与正文全部读入内存，读取完成后立即关闭文件/SAF 输入流，避免泄漏 fd
        return LocalBook.getBookInputStream(book).use { input ->
            UmdReader().read(input)
        }
    }

    private fun upBookCover(fastCheck: Boolean = false): Boolean {
        return try {
            umdBook?.let {
                val coverData: ByteArray? = it.cover?.coverData
                if (coverData == null || coverData.size == 0) {
                    // 无封面或封面为空字节时不写入空封面文件（避免产生 0 字节封面文件/脏 coverUrl）
                    return !book.coverUrl.isNullOrBlank() && File(book.coverUrl!!).hasBookCover()
                }
                if (book.coverUrl.isNullOrBlank()) {
                    book.coverUrl = LocalBook.getCoverPath(book)
                }
                if (fastCheck && File(book.coverUrl!!).hasBookCover()) {
                    return true
                }
                FileUtils.writeBytes(book.coverUrl!!, coverData)
            } ?: false
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            e.printOnDebug()
            false
        }
    }

    private fun upBookInfo() {
        if (umdBook == null) {
            uFile = null
            book.intro = "书籍导入异常"
        } else {
            upBookCover()
            val hd = umdBook!!.header
            if (!hd.title.isNullOrBlank()) book.name = hd.title
            if (!hd.author.isNullOrBlank()) book.author = hd.author
            if (!hd.bookType.isNullOrBlank()) book.kind = hd.bookType
        }
    }

    private fun getContent(chapter: BookChapter): String? {
        return umdBook?.chapters?.getContentString(chapter.index)
    }

    private fun getChapterList(): ArrayList<BookChapter> {
        val chapterList = ArrayList<BookChapter>()
        umdBook?.chapters?.titles?.forEachIndexed { index, _ ->
            val title = umdBook!!.chapters.getTitle(index)
            val chapter = BookChapter()
            chapter.title = title
            chapter.index = index
            chapter.bookUrl = book.bookUrl
            chapter.url = index.toString()
            DebugLog.d(javaClass.name, chapter.url)
            chapterList.add(chapter)
        }
        return chapterList
    }

    private fun getImage(@Suppress("UNUSED_PARAMETER") href: String): InputStream? {
        return null
    }

}
