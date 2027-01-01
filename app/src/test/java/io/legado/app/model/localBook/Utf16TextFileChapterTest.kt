package io.legado.app.model.localBook

import io.legado.app.constant.BookType
import io.legado.app.data.entities.Book
import io.legado.app.ui.design.theme.InterfaceFontTestApplication
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.charset.Charset

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = InterfaceFontTestApplication::class)
class Utf16TextFileChapterTest {

    private fun buildAndRead(charsetName: String, fileCharset: String, bom: ByteArray): List<String> {
        val enc = Charset.forName(charsetName)
        val ch1Body = buildString {
            val line = "上面的故事正在继续发生，人物沿着街道向前走，情节平稳地向前推进着。\n"
            var approx = 0
            while (approx < 530000) { append(line); approx += line.toByteArray(enc).size }
        }
        val ch2Body = "本章正文内容，关键转折在这里发生，一切都很清晰可读。\n"
        val sb = StringBuilder()
        sb.append("第一章 序章\n").append(ch1Body).append("第二章 转折\n").append(ch2Body)
        val bodyBytes = sb.toString().toByteArray(enc)
        val all = bom + bodyBytes

        val dir = File(System.getProperty("java.io.tmpdir"), "utf16-ch-" + System.nanoTime()).apply { mkdirs() }
        val f = File(dir, "book.txt")
        f.writeBytes(all)
        try {
            val book = Book(bookUrl = f.absolutePath, origin = "loc_book", name = fileCharset + bom.size, author = "a").apply {
                type = type or BookType.local
                charset = fileCharset
                tocUrl = "^第[一二三四五六七八九十]+章.*$"
                latestChapterTime = Long.MAX_VALUE
                setSplitLongChapter(false)
            }
            TextFile.clear()
            val chapters = TextFile.getChapterList(book)
            return chapters.map { TextFile.getContent(book, it) }
        } finally {
            TextFile.clear()
            dir.deleteRecursively()
        }
    }

    @Test
    fun utf16BeWithBomLargeTxtSplitsChaptersWithoutMojibake() {
        val contents = buildAndRead("UTF-16BE", "UTF-16BE", byteArrayOf(0xFE.toByte(), 0xFF.toByte()))
        assertTrue("UTF-16BE 带 BOM 大 TXT 必须识别出目录章节，实际=${contents.size}", contents.isNotEmpty())
        assertFalse("所有章节解码均不应出现替换符 U+FFFD", contents.any { it.contains('\uFFFD') })
        assertTrue("第二章正文必须完整读回，实际末章预览=${contents.lastOrNull()?.take(60)}",
            contents.any { it.contains("关键转折在这里发生，一切都很清晰可读") })
        assertTrue("第二章标题所在章节内容不应混成乱码（含汉字‘本章正文内容’）",
            contents.any { it.contains("本章正文内容，关键转折在这里发生") })
    }

    @Test
    fun utf16BeWithoutBomLargeTxtSecondBlockParityPreserved() {
        val contents = buildAndRead("UTF-16BE", "UTF-16BE", byteArrayOf())
        assertFalse("512KB 块边界切分后后续块不能出现 U+FFFD 乱码", contents.any { it.contains('\uFFFD') })
        assertTrue("跨 512KB 块边界后的第二章正文必须完整可读，末章预览=${contents.lastOrNull()?.take(60)}",
            contents.lastOrNull()?.contains("本章正文内容，关键转折在这里发生，一切都很清晰可读。") == true)
    }

    @Test
    fun utf16LeGenericCharsetNameOffsetsDoNotDrift() {
        // charset 传通用名 "UTF-16"（Java 下 toByteArray 每次加 BOM 的雷区），BOM 为 FF FE
        val contents = buildAndRead("UTF-16LE", "UTF-16", byteArrayOf(0xFF.toByte(), 0xFE.toByte()))
        assertTrue(contents.isNotEmpty())
        assertTrue("通用名 UTF-16 + BOM 的第二章正文必须按准确字节偏移读回",
            contents.any { it.contains("本章正文内容，关键转折在这里发生") })
        assertFalse(contents.any { it.contains('\uFFFD') })
    }

    @Test
    fun utf8BomLargeTxtGuard() {
        val contents = buildAndRead("UTF-8", "UTF-8", byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()))
        assertTrue(contents.isNotEmpty())
        assertTrue(contents.any { it.contains("本章正文内容，关键转折在这里发生") })
    }
}
