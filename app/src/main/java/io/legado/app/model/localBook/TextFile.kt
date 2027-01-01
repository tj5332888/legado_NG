package io.legado.app.model.localBook

import androidx.annotation.Keep
import com.script.ScriptBindings
import com.script.rhino.RhinoScriptEngine
import io.legado.app.constant.AppLog
import io.legado.app.data.appDb
import io.legado.app.data.entities.Book
import io.legado.app.data.entities.BookChapter
import io.legado.app.data.entities.TxtTocRule
import io.legado.app.exception.EmptyFileException
import io.legado.app.help.DefaultData
import io.legado.app.help.book.isLocalModified
import io.legado.app.help.config.AppConfig
import io.legado.app.utils.EncodingDetect
import io.legado.app.utils.MD5Utils
import io.legado.app.utils.StringUtils
import io.legado.app.utils.Utf8BomUtils
import java.io.FileNotFoundException
import java.io.InputStream
import java.nio.charset.Charset
import java.util.regex.Matcher
import java.util.regex.Pattern
import java.util.regex.PatternSyntaxException
import kotlin.math.min

class TextFile(private var book: Book) {

    @Suppress("ConstPropertyName")
    companion object {
        private val padRegex = "^[\\n\\s]+".toRegex()
        const val spaceChars = "🫅🈳🏻"
        private var textFile: TextFile? = null

        @Synchronized
        private fun getTextFile(book: Book): TextFile {
            if (textFile == null || textFile?.book?.bookUrl != book.bookUrl || book.isLocalModified()) {
                textFile = TextFile(book)
                return textFile!!
            }
            textFile?.book = book
            return textFile!!
        }

        @Throws(FileNotFoundException::class)
        fun getChapterList(book: Book): ArrayList<BookChapter> {
            return getTextFile(book).getChapterList()
        }

        @Synchronized
        @Throws(FileNotFoundException::class)
        fun getContent(book: Book, bookChapter: BookChapter): String {
            return getTextFile(book).getContent(bookChapter)
        }

        fun clear() {
            textFile = null
        }

    }

    private val blank: Byte = 0x0a

    //默认从文件中获取数据的长度
    private val bufferSize = 512000

    //没有标题的时候，每个章节的最大长度
    private val maxLengthWithNoToc = 10 * 1024

    //使用正则划分目录，每个章节的最大允许长度
    private val maxLengthWithToc = 102400

    private var charset: Charset = concreteUtf16Charset(book.fileCharset())


    //选中更好的目录规则判断阈值
    private val overRuleCount = 2
    private val replaceBook = book.toReplaceBook()
    class MutableRef<String>(var value: String)
    private val lastVolumeTitle = MutableRef("")

    /**
     * 获取目录
     */
    @Throws(FileNotFoundException::class, SecurityException::class, EmptyFileException::class)
    fun getChapterList(): ArrayList<BookChapter> {
        val modified = book.isLocalModified()
        if (book.charset == null || book.tocUrl.isBlank() || modified) {
            LocalBook.getBookInputStream(book).use { bis ->
                val buffer = ByteArray(bufferSize)
                val length = bis.read(buffer)
                if (length == -1) throw EmptyFileException("Unexpected Empty Txt File")
                if (book.charset.isNullOrBlank() || modified) {
                    book.charset = EncodingDetect.getEncode(buffer.copyOf(length))
                }
                charset = concreteUtf16Charset(book.fileCharset())
                if (book.tocUrl.isBlank() || modified) {
                    val blockContent = String(buffer, 0, length, charset)
                    val tocRule = getTocRule(blockContent)
                    book.tocUrl = tocRule?.let { it.rule + spaceChars + it.replacement } ?: ""
                }
            }
        }
        charset = concreteUtf16Charset(charset)
        val (toc, wordCount) = analyze(book.tocUrl.split(spaceChars, limit = 2))
        book.wordCount = StringUtils.wordCountFormat(wordCount)
        toc.forEachIndexed { index, bookChapter ->
            bookChapter.index = index
            bookChapter.bookUrl = book.bookUrl
            bookChapter.url = MD5Utils.md5Encode16(book.originName + index + bookChapter.title)
        }
        getWordCount(toc, book)
        return toc
    }

    fun getContent(chapter: BookChapter): String {
        val start = (chapter.start ?: 0L).coerceAtLeast(0L)
        val end = (chapter.end ?: start).coerceAtLeast(start)
        val count = (end - start).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        // 每次从流起始精确定位并读满 [start, end) 区间：原 8MB 缓存实现依赖单次 read/skip/available()，
        // 对缓冲流或 SAF/云盘流一次 read 未读满会留下大量 0 字节空洞，且边界相等时 copyInto 越界崩溃。
        val bytes = LocalBook.getBookInputStream(book).use { input ->
            readExactBytesAt(input, start, count)
        }
        return String(bytes, concreteUtf16Charset(charset))
            .replace(padRegex, "　　")
    }

    /**
     * 按规则解析目录
     */
    private fun analyze(rr: List<String>): Pair<ArrayList<BookChapter>, Int> {
        val pattern = rr[0].toPattern(Pattern.MULTILINE)
        val jsStr = rr.getOrNull(1)
        if (rr[0].isEmpty()) {
            return analyze()
        }
        lastVolumeTitle.value = ""
        val toc = arrayListOf<BookChapter>()
        var bookWordCount = 0
        LocalBook.getBookInputStream(book).use { bis ->
            var blockContent: String
            //加载章节
            var curOffset: Long = 0
            //读取的长度
            var length: Int
            var lastChapterWordCount = 0
            val buffer = ByteArray(bufferSize)
            val bomPrep = prepareCharsetBomPrefix(bis, buffer, charset)
            charset = bomPrep.third
            val prefixOffset = bomPrep.first
            val prefixLen = bomPrep.second
            curOffset = prefixOffset
            var bufferStart = prefixLen
            //获取文件中的数据到buffer，直到没有数据为止
            while (bis.read(
                    buffer, bufferStart, bufferSize - bufferStart
                ).also { length = it } > 0
            ) {
                var end = bufferStart + length
                if (end == bufferSize) {
                    if (isUtf16Charset(charset)) {
                        end = findUtf16AlignedBlockEnd(buffer, end, charset)
                    } else {
                        for (i in bufferStart + length - 1 downTo 0) {
                            if (buffer[i] == blank) {
                                end = i
                                break
                            }
                        }
                    }
                }
                //将数据转换成String, 不能超过length
                blockContent = String(buffer, 0, end, charset)
                buffer.copyInto(buffer, 0, end, bufferStart + length)
                bufferStart = bufferStart + length - end
                length = end
                //当前Block下使过的String的指针
                var seekPos = 0
                //进行正则匹配
                val matcher: Matcher = pattern.matcher(blockContent)
                //如果存在相应章节
                while (matcher.find()) { //获取匹配到的字符在字符串中的起始位置
                    val chapterStart = matcher.start()
                    //获取章节内容
                    val chapterContent = blockContent.substring(seekPos, chapterStart)
                    val chapterContentLength = chapterContent.length
                    val chapterLength = chapterContent.toByteArray(charset).size.toLong()
                    val titleLength = matcher.group().toByteArray(charset).size.toLong()
                    val lastStart = toc.lastOrNull()?.start ?: curOffset
                    if (book.getSplitLongChapter() && curOffset + chapterLength - lastStart > maxLengthWithToc) {
                        //章节字数太多进行拆分
                        val lastTitle = toc.lastOrNull()?.let {
                            it.end = it.start
                            it.isVolume = true
                            lastVolumeTitle.value = it.title
                            it.tag = null
                            it.title
                        }
                        val title = replacement(
                            matcher.group(),
                            jsStr,
                            toc,
                            lastTitle,
                            chapterContentLength
                        ).takeIf { it.isNotEmpty() } ?: continue
                        val (chapters, wordCount) = analyze(lastStart, curOffset + chapterLength)
                        lastTitle?.let {
                            chapters.forEachIndexed { index, bookChapter ->
                                bookChapter.title = "$lastTitle(${index + 1})"
                            }
                        }
                        toc.addAll(chapters)
                        bookWordCount += wordCount
                        //创建当前章节
                        val curChapter = BookChapter()
                        curChapter.title = title
                        curChapter.start = curOffset + chapterLength
                        curChapter.end = curChapter.start
                        toc.add(curChapter)
                        lastChapterWordCount = 0
                    } else if (seekPos == 0 && chapterStart != 0) {
                        /**
                         * 如果 seekPos == 0 && chapterStart != 0 表示当前block处前面有一段内容
                         * 第一种情况一定是序章 第二种情况是上一个章节的内容
                         */
                        if (toc.isEmpty()) { //如果当前没有章节，那么就是序章
                            //加入简介
                            if (chapterContent.isNotBlank()) {
                                val title = replacement("前言", jsStr, toc)
                                if (title.isNotEmpty()) {
                                    //如果js把"前言"处理成空了，那么就不要前言,并且前言内容会全部放到简介里面去
                                    val qyChapter = BookChapter()
                                    qyChapter.title = title
                                    qyChapter.start = curOffset
                                    qyChapter.end = curOffset + chapterLength
                                    qyChapter.wordCount =
                                        StringUtils.wordCountFormat(chapterContentLength)
                                    toc.add(qyChapter)
                                }
                                book.intro = if (chapterContentLength > 600 && title.isNotEmpty()) {
                                    chapterContent.take(600)
                                } else {
                                    chapterContent
                                }
                            }
                            val title = replacement(
                                matcher.group(),
                                jsStr,
                                toc
                            ).takeIf { it.isNotEmpty() } ?: continue
                            //创建当前章节
                            val curChapter = BookChapter()
                            curChapter.title = title
                            curChapter.start = curOffset + chapterLength + titleLength
                            curChapter.end = curChapter.start
                            toc.add(curChapter)
                        } else { //否则就block分割之后，上一个章节的剩余内容
                            //获取上一章节
                            val lastChapter = toc.last()
                            val title = replacement(
                                matcher.group(),
                                jsStr,
                                toc,
                                lastChapter.title,
                                chapterContentLength
                            ).takeIf { it.isNotEmpty() } ?: continue
                            if (chapterContent.isBlank()) {
                                lastChapter.isVolume = true
                                lastVolumeTitle.value = lastChapter.title
                            } else {
                                lastChapter.isVolume = false
                            }
                            //将当前段落添加上一章去
                            lastChapter.end = lastChapter.end!! + chapterLength
                            lastChapterWordCount += chapterContentLength
                            lastChapter.wordCount =
                                StringUtils.wordCountFormat(lastChapterWordCount)
                            //创建当前章节
                            val curChapter = BookChapter()
                            curChapter.title = title
                            curChapter.start = lastChapter.end!! + titleLength
                            curChapter.end = curChapter.start
                            toc.add(curChapter)
                        }
                        bookWordCount += chapterContentLength
                        lastChapterWordCount = 0
                    } else {
                        if (toc.isNotEmpty()) { //获取章节内容
                            //获取上一章节
                            val lastChapter = toc.last()
                            val title = replacement(
                                matcher.group(),
                                jsStr,
                                toc,
                                lastChapter.title,
                                chapterContentLength
                            ).takeIf { it.isNotEmpty() }
                                ?: continue
                            if (chapterContent.isBlank()) {
                                lastChapter.isVolume = true
                                lastVolumeTitle.value = lastChapter.title
                            } else {
                                lastChapter.isVolume = false
                            }
                            lastChapter.end =
                                lastChapter.start!! + chapterLength
                            lastChapter.wordCount =
                                StringUtils.wordCountFormat(chapterContentLength)
                            //创建当前章节
                            val curChapter = BookChapter()
                            curChapter.title = title
                            curChapter.start = lastChapter.end!! + titleLength
                            curChapter.end = curChapter.start
                            toc.add(curChapter)
                        } else { //如果章节不存在则创建章节
                            val title = replacement(matcher.group(), jsStr, toc).takeIf { it.isNotEmpty() }
                                ?: continue
                            val curChapter = BookChapter()
                            curChapter.title = title
                            curChapter.start = curOffset + titleLength
                            curChapter.end = curChapter.start
                            curChapter.wordCount =
                                StringUtils.wordCountFormat(chapterContentLength)
                            toc.add(curChapter)
                        }
                        bookWordCount += chapterContentLength
                        lastChapterWordCount = 0
                    }
                    //设置指针偏移
                    seekPos += chapterContentLength + matcher.group().length
                }
                val wordCount = blockContent.length - seekPos
                bookWordCount += wordCount
                lastChapterWordCount += wordCount
                //block的偏移点
                curOffset += length.toLong()
                //设置上一章的结尾
                toc.lastOrNull()?.let {
                    it.end = curOffset
                    it.wordCount = StringUtils.wordCountFormat(lastChapterWordCount)
                }
            }
            toc.lastOrNull()?.let { chapter ->
                //章节字数太多进行拆分
                if (book.getSplitLongChapter() && chapter.end!! - chapter.start!! > maxLengthWithToc) {
                    val end = chapter.end!!
                    chapter.end = chapter.start
                    chapter.isVolume = true
                    chapter.tag = null
                    val lastTitle = chapter.title
                    lastVolumeTitle.value = lastTitle
                    val (chapters, _) = analyze(
                        chapter.start!!, end
                    )
                    chapters.forEachIndexed { index, bookChapter ->
                        bookChapter.title = "$lastTitle(${index + 1})"
                    }
                    toc.addAll(chapters)
                }
            }
        }
        System.gc()
        System.runFinalization()
        return toc to bookWordCount
    }

    /**
     * 无规则拆分目录
     */
    private fun analyze(
        fileStart: Long = 0L, fileEnd: Long = Long.MAX_VALUE
    ): Pair<ArrayList<BookChapter>, Int> {
        val toc = arrayListOf<BookChapter>()
        var bookWordCount = 0
        LocalBook.getBookInputStream(book).use { bis ->
            //block的个数
            var blockPos = 0
            //加载章节
            var curOffset: Long = 0
            var chapterPos = 0
            //读取的长度
            var length = 0
            var lastChapterWordCount = 0
            val buffer = ByteArray(bufferSize)
            var bufferStart = 3
            if (fileStart == 0L) {
                val bomPrep = prepareCharsetBomPrefix(bis, buffer, charset)
                charset = bomPrep.third
                val prefixOffset = bomPrep.first
                val prefixLen = bomPrep.second
                curOffset = prefixOffset
                bufferStart = prefixLen
            } else {
                // 循环精确跳过 fileStart 字节（InputStream.skip 可能短跳或返回 0），按实际到达位置记账
                curOffset = skipInputBytesFully(bis, fileStart)
                bufferStart = 0
            }
            //获取文件中的数据到buffer，直到没有数据为止
            while (
                fileEnd - curOffset - bufferStart > 0 &&
                bis.read(
                    buffer,
                    bufferStart,
                    min((bufferSize - bufferStart).toLong(), fileEnd - curOffset - bufferStart).toInt()
                ).also { length = it } > 0
            ) {
                blockPos++
                //章节在buffer的偏移量
                var chapterOffset = 0
                //当前剩余可分配的长度
                length += bufferStart
                var strLength = length
                //分章的位置
                chapterPos = 0
                while (strLength > 0) {
                    chapterPos++
                    //是否长度超过一章
                    if (strLength > maxLengthWithNoToc) { //在buffer中一章的终止点
                        var end = length
                        //寻找换行符作为终止点
                        if (isUtf16Charset(charset)) {
                            end = findUtf16NewlineInRange(buffer, chapterOffset, chapterOffset + maxLengthWithNoToc, length, charset)
                        } else {
                            for (i in chapterOffset + maxLengthWithNoToc until length) {
                                if (buffer[i] == blank) {
                                    end = i
                                    break
                                }
                            }
                        }
                        val content = String(buffer, chapterOffset, end - chapterOffset, charset)
                        bookWordCount += content.length
                        lastChapterWordCount = content.length
                        val chapter = BookChapter()
                        chapter.title = "第${blockPos}章($chapterPos)"
                        chapter.start = toc.lastOrNull()?.end ?: curOffset
                        chapter.end = chapter.start!! + end - chapterOffset
                        chapter.wordCount = StringUtils.wordCountFormat(content.length)
                        toc.add(chapter)
                        //减去已经被分配的长度
                        strLength -= (end - chapterOffset)
                        //设置偏移的位置
                        chapterOffset = end
                    } else {
                        buffer.copyInto(buffer, 0, length - strLength, length)
                        length -= strLength
                        bufferStart = strLength
                        strLength = 0
                    }
                }
                //block的偏移点
                curOffset += length.toLong()
            }
            //设置结尾章节
            val content = String(buffer, 0, bufferStart, charset)
            bookWordCount += content.length
            if (bufferStart > 100 || toc.isEmpty()) {
                val chapter = BookChapter()
                chapter.title = "第${blockPos}章(${chapterPos})"
                chapter.start = toc.lastOrNull()?.end ?: curOffset
                chapter.end = chapter.start!! + bufferStart
                chapter.wordCount = StringUtils.wordCountFormat(content.length)
                toc.add(chapter)
            } else {
                val wordCount = lastChapterWordCount + content.length
                toc.lastOrNull()?.let {
                    it.end = it.end!! + bufferStart
                    it.wordCount = StringUtils.wordCountFormat(wordCount)
                }
            }
        }
        return toc to bookWordCount
    }

    /**
     * 获取合适的目录规则
     */
    private fun getTocRule(content: String): TxtTocRule? {
        val rules = getTocRules() //.reversed() 改动num >= maxNum条件，不需要再反转
        var maxNum = -1
        var mTocRule: TxtTocRule? = null
        for (tocRule in rules) {
            val pattern = try {
                tocRule.rule.toPattern(Pattern.MULTILINE)
            } catch (e: PatternSyntaxException) {
                AppLog.put("TXT目录规则正则语法错误:${tocRule.name}\n$e", e)
                continue
            }
            val matcher = pattern.matcher(content)
            var start = 0
            var csNum = 0
            var numE = 0
            var lastTitle: String? = null
            while (matcher.find()) {
                val contentLength = matcher.start() - start
                if (start == 0 || contentLength > 1000) {
                    val title = replacement(matcher.group(), tocRule.replacement, csNum, lastTitle, contentLength)
                    if (title.isNotEmpty()) {
                        lastTitle = title
                        csNum++
                    }
                    start = matcher.end()
                } else if (contentLength < 100) {
                    numE++ //这种不足100字的一般被识别为卷，即错误识别，正常章节数小于卷3倍的不选
                }
            }
            if (csNum >= numE * 3 && (csNum > maxNum + overRuleCount)) { //后面的规则匹配数量没超过最大值2个，那么依旧用前面那个
                maxNum = csNum
                mTocRule = tocRule
                if (maxNum > 70) {
                    break
                } //能获取60个章节，说明这个规则能基本匹配，并且排在前面，所以不考虑后面的规则
            }
        }
        return mTocRule
    }

    @Keep
    @Suppress("unused")
    class JsExtensions(val lastVolumeTitle: MutableRef<String>, val toc: ArrayList<BookChapter>? = null) {
        fun putVolume(title: String) {
            lastVolumeTitle.value = title
            if (toc != null) {
                val start = toc.lastOrNull()?.end ?: 0
                toc.add(BookChapter(title = title, isVolume = true, start = start, end = start))
            }
        }
    }

    /**
     * 净化标题
     */
    private fun replacement(
        content: String,
        jsStr: String?,
        toc: ArrayList<BookChapter>,
        prevTitle: String? = null,
        prevLength: Int = -1
    ): String {
        if (jsStr.isNullOrBlank()) {
            return content
        }
        return evalJs(content, jsStr, toc.size + 1, prevTitle, prevLength, toc)
    }

    private fun replacement(
        content: String,
        jsStr: String?,
        index: Int,
        prevTitle: String? = null,
        prevLength: Int = -1
    ): String {
        if (jsStr.isNullOrBlank()) {
            return content
        }
        return evalJs(content, jsStr, index + 1, prevTitle, prevLength)
    }

    private fun evalJs(content: String, jsStr: String, index: Int, prevTitle: String?, prevLength: Int = -1, toc: ArrayList<BookChapter>? = null):String {
        return RhinoScriptEngine.run {
            val bindings = ScriptBindings()
            bindings["result"] = content
            bindings["book"] = replaceBook
            bindings["index"] = index
            bindings["prevTitle"] = prevTitle
            bindings["prevLength"] = prevLength
            bindings["lastVolumeTitle"] = lastVolumeTitle.value
            bindings["java"] = JsExtensions(lastVolumeTitle, toc)
            eval(jsStr, bindings)
        }.toString()
    }


            /**
     * 获取启用的目录规则
     */
    private fun getTocRules(): List<TxtTocRule> {
        var rules = appDb.txtTocRuleDao.enabled
        if (appDb.txtTocRuleDao.count == 0) {
            rules = DefaultData.txtTocRules.apply {
                appDb.txtTocRuleDao.insert(*this.toTypedArray())
            }.filter {
                it.enable
            }
        }
        return rules
    }

    private fun getWordCount(list: ArrayList<BookChapter>, book: Book) {
        if (!AppConfig.tocCountWords) {
            return
        }
        val chapterList = appDb.bookChapterDao.getChapterList(book.bookUrl)
        if (chapterList.isNotEmpty()) {
            val map = chapterList.associateBy({ it.getFileName() }, { it.wordCount })
            for (bookChapter in list) {
                val wordCount = map[bookChapter.getFileName()]
                if (wordCount != null) {
                    bookChapter.wordCount = wordCount
                }
            }
        }
    }

}

/**
 * 从 InputStream 起始位置精确定位跳过 [start] 字节并读取最多 [count] 字节。
 * - skip 可能短跳或返回 0，循环推进直到位置足够或 EOF；
 * - read 可能短读，循环直到读满 count 或 EOF，绝不返回填充了空字节（0x00）的假数据；
 * - 文件在 [start, start+count) 中途结束时只返回实际读到的字节。
 */
internal fun readExactBytesAt(input: InputStream, start: Long, count: Int): ByteArray {
    if (count <= 0 || start < 0L) return ByteArray(0)
    var skippedTotal = 0L
    while (skippedTotal < start) {
        val skipped = input.skip(start - skippedTotal)
        if (skipped > 0L) {
            skippedTotal += skipped
        } else {
            val one = input.read()
            if (one < 0) return ByteArray(0) // 流在到达 start 之前已结束
            skippedTotal++
        }
    }
    val buffer = ByteArray(count)
    var offset = 0
    while (offset < count) {
        val read = input.read(buffer, offset, count - offset)
        if (read <= 0) break
        offset += read
    }
    return if (offset == count) buffer else buffer.copyOf(offset)
}

/**
 * 精确读取流起始最多 3 字节检测 UTF-8 BOM，返回 Pair(文件字节起始偏移, buffer 内预置有效字节数)。
 * - 有 BOM：流已消费 3 字节 BOM，返回 3L to 0，后续从 buffer[0] 继续读即为 BOM 后正文；
 * - 无 BOM：把实际读到的 prefix 字节放回 buffer[0..size)，返回 0L to prefix.size，保持字节无缝拼接；
 * - 用 readExactBytesAt 循环读满 3 字节，杜绝单次 read 短读导致 BOM 漏判并留下 0 字节空洞。
 */
internal fun prepareTextFileBomPrefix(input: InputStream, buffer: ByteArray): Pair<Long, Int> {
    val prefix = readExactBytesAt(input, 0, minOf(3, buffer.size))
    return if (prefix.size == 3 && Utf8BomUtils.hasBom(prefix)) {
        3L to 0
    } else {
        if (prefix.isNotEmpty()) prefix.copyInto(buffer, 0)
        0L to prefix.size
    }
}

/**
 * 循环跳过最多 [bytes] 字节直到跳满或流结束，返回实际跳过的字节数（skip 返回 0 时单字节读兜底）。
 */
internal fun skipInputBytesFully(input: InputStream, bytes: Long): Long {
    if (bytes <= 0L) return 0L
    var skippedTotal = 0L
    while (skippedTotal < bytes) {
        val skipped = input.skip(bytes - skippedTotal)
        if (skipped > 0L) {
            skippedTotal += skipped
        } else {
            val one = input.read()
            if (one < 0) break
            skippedTotal++
        }
    }
    return skippedTotal
}

private val utf16LeExplicitCharset: Charset = Charset.forName("UTF-16LE")
private val utf16BeExplicitCharset: Charset = Charset.forName("UTF-16BE")

internal fun isUtf16Charset(cs: Charset): Boolean {
    val n = cs.name()
    return n.equals("UTF-16LE", ignoreCase = true) ||
        n.equals("UTF-16BE", ignoreCase = true) ||
        n.equals("UTF-16", ignoreCase = true)
}

/**
 * 显式 UTF-16LE/BE 编码器的 toByteArray 不会加 BOM，而通用名 "UTF-16" 每次 toByteArray 都会写入 2 字节 BOM，
 * 会让 TextFile 按字符转字节长度累加章节偏移时每段多算 2 字节导致章节错位。这里统一转显式端序编码。
 */
internal fun concreteUtf16Charset(cs: Charset): Charset {
    if (!cs.name().equals("UTF-16", ignoreCase = true)) return cs
    return utf16BeExplicitCharset
}

/**
 * 按字符集剥离文件开头 BOM（UTF-8 沿用原 3 字节逻辑；UTF-16LE/BE/UTF-16 按 2 字节 BOM 剥离并返回实际端序）。
 * 无匹配 BOM 时已预读的 prefix 字节原样放回 buffer 起始处，流与 buffer 无缝衔接。
 * 返回 Triple(章节起始字节偏移基准, buffer 内预置有效字节数, 解析后的具体 charset)。
 */
internal fun prepareCharsetBomPrefix(input: InputStream, buffer: ByteArray, charset: Charset): Triple<Long, Int, Charset> {
    if (!isUtf16Charset(charset)) {
        val (off, bs) = prepareTextFileBomPrefix(input, buffer)
        return Triple(off, bs, charset)
    }
    val prefix = readExactBytesAt(input, 0, minOf(3, buffer.size))
    if (prefix.size >= 2 && prefix[0] == 0xFE.toByte() && prefix[1] == 0xFF.toByte()) {
        for (i in 2 until prefix.size) buffer[i - 2] = prefix[i]
        return Triple(2L, prefix.size - 2, utf16BeExplicitCharset)
    }
    if (prefix.size >= 2 && prefix[0] == 0xFF.toByte() && prefix[1] == 0xFE.toByte()) {
        for (i in 2 until prefix.size) buffer[i - 2] = prefix[i]
        return Triple(2L, prefix.size - 2, utf16LeExplicitCharset)
    }
    if (prefix.isNotEmpty()) prefix.copyInto(buffer, 0)
    return Triple(0L, prefix.size, concreteUtf16Charset(charset))
}

/**
 * UTF-16 块满时找最后一个完整换行码元对（相对 buffer[0] 的偶数边界）的起点作为切点，
 * 使切点落在码元对边界且下一块从完整换行符开始，绝不切在奇数下标或汉字低字节 0x0A 上导致整块字节奇偶翻转。
 */
internal fun findUtf16AlignedBlockEnd(buffer: ByteArray, limit: Int, charset: Charset): Int {
    val cs = concreteUtf16Charset(charset)
    val le = cs.name().equals("UTF-16LE", ignoreCase = true)
    val maxStart = minOf(limit, buffer.size) - 2
    var i = if (maxStart % 2 == 0) maxStart else maxStart - 1
    while (i >= 2) {
        val b0 = buffer[i].toInt() and 0xFF
        val b1 = buffer[i + 1].toInt() and 0xFF
        if ((le && b0 == 0x0A && b1 == 0x00) || (!le && b0 == 0x00 && b1 == 0x0A)) {
            return i
        }
        i -= 2
    }
    return (minOf(limit, buffer.size) / 2) * 2
}

/** UTF-16 无规则兜底分章的换行区间查找（返回对齐码元对边界，且保证相对 chapterOffset 至少前进 2 字节不空转）。 */
internal fun findUtf16NewlineInRange(buffer: ByteArray, chapterOffset: Int, from: Int, limit: Int, charset: Charset): Int {
    val cs = concreteUtf16Charset(charset)
    val le = cs.name().equals("UTF-16LE", ignoreCase = true)
    val start = maxOf(chapterOffset, if (from % 2 == 0) from else from + 1)
    val endLimit = minOf(limit, buffer.size)
    var i = start
    while (i + 1 < endLimit) {
        val b0 = buffer[i].toInt() and 0xFF
        val b1 = buffer[i + 1].toInt() and 0xFF
        if ((le && b0 == 0x0A && b1 == 0x00) || (!le && b0 == 0x00 && b1 == 0x0A)) {
            if (i > chapterOffset) return i
        }
        i += 2
    }
    val fallback = (endLimit / 2) * 2
    return if (fallback > chapterOffset) fallback else minOf(endLimit, chapterOffset + 2)
}
