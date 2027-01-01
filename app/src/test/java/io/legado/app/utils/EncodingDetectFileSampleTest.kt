package io.legado.app.utils

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File
import java.nio.charset.Charset

class EncodingDetectFileSampleTest {

    private fun tempFile(name: String, bytes: ByteArray): File {
        val dir = File(System.getProperty("java.io.tmpdir"), "enc-detect-${System.nanoTime()}").apply { mkdirs() }
        val f = File(dir, name)
        f.writeBytes(bytes)
        f.deleteOnExit()
        dir.deleteOnExit()
        return f
    }

    @Test
    fun utf16LeAsciiHeavyWithoutBomDecodesBackToOriginalText() {
        val text = buildString {
            repeat(200) { append("Chapter ").append(it).append(": Hello world, this is an English plain text file.\r\n") }
        }
        val bytes = text.toByteArray(Charset.forName("UTF-16LE"))
        val file = tempFile("utf16le_ascii.txt", bytes)

        val byteArrayName = EncodingDetect.getEncode(bytes)
        val fileName = EncodingDetect.getEncode(file)
        assertEquals("byteArrayName=$byteArrayName 解码应还原原文", text, String(bytes, Charset.forName(byteArrayName)))
        assertEquals("按文件路径探测的编码($fileName)解码必须还原原文（参考字节数组探测=$byteArrayName）",
            text, String(bytes, Charset.forName(fileName)))
    }

    @Test
    fun gbkNaturalMixWithAsciiTrailBytesDecodesBackToOriginalText() {
        val prose = "春天的午后阳光照在城市的街道上人们匆匆走过咖啡馆里传来轻柔的音乐这个故事讲述了一个普通人在旅途中遇到的种种奇遇与感动"
        val trailAsciiChars = "丂丄丅丆丏丒丗丟丠両丣並丩丮丯丱丳丵丷丼乀乁乂乄乆乊乑乕乗乚乛乢乣乤乥乧乨乪乫乬"
        val sb = StringBuilder()
        repeat(60) { i ->
            sb.append(prose).append(i % 10).append("\r\n").append(trailAsciiChars)
        }
        val text = sb.toString()
        val bytes = text.toByteArray(Charset.forName("GBK"))
        val file = tempFile("gbk_mix.txt", bytes)

        val byteArrayName = EncodingDetect.getEncode(bytes)
        val fileName = EncodingDetect.getEncode(file)
        assertEquals("byteArrayName=$byteArrayName 解码应还原 GBK 原文", text, String(bytes, Charset.forName(byteArrayName)))
        assertEquals("GBK 文件按 getEncode(file)=$fileName 解码必须还原原文（含 ASCII 尾字节汉字与换行）",
            text, String(bytes, Charset.forName(fileName)))
    }

    @Test
    fun asciiOnlyFileGuard() {
        val text = "Hello world, this is chapter 1.\r\n".repeat(200)
        val bytes = text.toByteArray(Charsets.US_ASCII)
        val file = tempFile("ascii.txt", bytes)
        val fileName = EncodingDetect.getEncode(file)
        assertEquals(text, String(bytes, Charset.forName(fileName)))
    }
}
