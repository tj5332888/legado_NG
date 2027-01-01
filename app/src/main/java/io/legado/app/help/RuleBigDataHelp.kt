package io.legado.app.help

import io.legado.app.data.appDb
import io.legado.app.utils.FileUtils
import io.legado.app.utils.MD5Utils
import io.legado.app.utils.externalFiles
import io.legado.app.utils.getFile
import kotlinx.coroutines.Dispatchers.IO
import kotlinx.coroutines.withContext
import splitties.init.appCtx
import java.io.File

object RuleBigDataHelp {

    private val ruleDataDir = FileUtils.createFolderIfNotExist(appCtx.externalFiles, "ruleData")
    private val bookData = FileUtils.createFolderIfNotExist(ruleDataDir, "book")
    private val rssData = FileUtils.createFolderIfNotExist(ruleDataDir, "rss")

    suspend fun clearInvalid() {
        withContext(IO) {
            bookData.listFiles()?.forEach {
                if (it.isFile) {
                    FileUtils.delete(it)
                } else {
                    val bookUrlFile = it.getFile("bookUrl.txt")
                    if (!bookUrlFile.exists()) {
                        FileUtils.delete(it, true)
                    } else {
                        val bookUrl = bookUrlFile.readText()
                        if (bookUrl.isBlank() || !appDb.bookDao.has(bookUrl)) {
                            FileUtils.delete(it, true)
                        }
                    }
                }
            }
            rssData.listFiles()?.forEach {
                if (it.isFile) {
                    FileUtils.delete(it)
                } else {
                    val originFile = it.getFile("origin.txt")
                    if (!originFile.exists()) {
                        FileUtils.delete(it, true)
                    } else {
                        val origin = originFile.readText()
                        if (origin.isBlank() || !appDb.rssSourceDao.has(origin)) {
                            FileUtils.delete(it, true)
                        }
                    }
                }
            }
        }
    }

    fun putBookVariable(bookUrl: String, key: String, value: String?) {
        val md5BookUrl = MD5Utils.md5Encode(bookUrl)
        val md5Key = MD5Utils.md5Encode(key)
        if (value == null) {
            FileUtils.delete(FileUtils.getPath(bookData, md5BookUrl, "$md5Key.txt"), true)
        } else {
            // 先原子写好 bookUrl 标记文件再原子写值文件，避免 clearInvalid 读到缺失/半截标记误删活跃目录，
            // 也避免并发 getBookVariable 读到 writeText 截断后的空串或半截内容。
            val bookUrlFile = File(FileUtils.getPath(bookData, md5BookUrl, "bookUrl.txt"))
            FileUtils.writeTextAtomic(bookUrlFile.absolutePath, bookUrl)
            FileUtils.writeTextAtomic(
                FileUtils.getPath(bookData, md5BookUrl, "$md5Key.txt"),
                value
            )
        }
    }

    fun getBookVariable(bookUrl: String, key: String?): String? {
        val md5BookUrl = MD5Utils.md5Encode(bookUrl)
        val md5Key = MD5Utils.md5Encode(key)
        val file = File(FileUtils.getPath(bookData, md5BookUrl, "$md5Key.txt"))
        return runCatching { if (file.isFile) file.readText() else null }.getOrNull()
    }

    fun hasBookVariable(bookUrl: String, key: String): Boolean {
        val md5BookUrl = MD5Utils.md5Encode(bookUrl)
        val md5Key = MD5Utils.md5Encode(key)
        val file = File(FileUtils.getPath(bookData, md5BookUrl, "$md5Key.txt"))
        return file.exists()
    }

    fun putChapterVariable(bookUrl: String, chapterUrl: String, key: String, value: String?) {
        val md5BookUrl = MD5Utils.md5Encode(bookUrl)
        val md5ChapterUrl = MD5Utils.md5Encode(chapterUrl)
        val md5Key = MD5Utils.md5Encode(key)
        if (value == null) {
            FileUtils.delete(FileUtils.getPath(bookData, md5BookUrl, md5ChapterUrl, "$md5Key.txt"))
        } else {
            val bookUrlFile = File(FileUtils.getPath(bookData, md5BookUrl, "bookUrl.txt"))
            FileUtils.writeTextAtomic(bookUrlFile.absolutePath, bookUrl)
            FileUtils.writeTextAtomic(
                FileUtils.getPath(bookData, md5BookUrl, md5ChapterUrl, "$md5Key.txt"),
                value
            )
        }
    }

    fun getChapterVariable(bookUrl: String, chapterUrl: String, key: String): String? {
        val md5BookUrl = MD5Utils.md5Encode(bookUrl)
        val md5ChapterUrl = MD5Utils.md5Encode(chapterUrl)
        val md5Key = MD5Utils.md5Encode(key)
        val file = File(FileUtils.getPath(bookData, md5BookUrl, md5ChapterUrl, "$md5Key.txt"))
        return runCatching { if (file.isFile) file.readText() else null }.getOrNull()
    }

    fun getDanmakuFile(bookUrl: String, chapterUrl: String):File? {
        val md5BookUrl = MD5Utils.md5Encode(bookUrl)
        val md5ChapterUrl = MD5Utils.md5Encode(chapterUrl)
        val md5Key = MD5Utils.md5Encode("danmaku")
        val file = File(FileUtils.getPath(bookData, md5BookUrl, md5ChapterUrl, "$md5Key.txt"))
        if (file.exists()) {
            return file
        }
        return null
    }

    fun putRssVariable(origin: String, link: String, key: String, value: String?) {
        val md5Origin = MD5Utils.md5Encode(origin)
        val md5Link = MD5Utils.md5Encode(link)
        val md5Key = MD5Utils.md5Encode(key)
        val filePath = FileUtils.getPath(rssData, md5Origin, md5Link, "$md5Key.txt")
        if (value == null) {
            FileUtils.delete(filePath)
        } else {
            val originFile = File(FileUtils.getPath(rssData, md5Origin, "origin.txt"))
            FileUtils.writeTextAtomic(originFile.absolutePath, origin)
            FileUtils.writeTextAtomic(
                File(FileUtils.getPath(rssData, md5Origin, md5Link, "origin.txt")).absolutePath,
                link
            )
            FileUtils.writeTextAtomic(filePath, value)
        }
    }

    fun getRssVariable(origin: String, link: String, key: String): String? {
        val md5Origin = MD5Utils.md5Encode(origin)
        val md5Link = MD5Utils.md5Encode(link)
        val md5Key = MD5Utils.md5Encode(key)
        val filePath = FileUtils.getPath(rssData, md5Origin, md5Link, "$md5Key.txt")
        val file = File(filePath)
        return runCatching { if (file.isFile) file.readText() else null }.getOrNull()
    }
}