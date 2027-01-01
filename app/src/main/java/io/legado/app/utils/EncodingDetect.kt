package io.legado.app.utils

import io.legado.app.lib.icu4j.CharsetDetector
import org.jsoup.Jsoup
import java.io.File
import java.nio.charset.Charset

/**
 * 自动获取文件的编码
 * */
@Suppress("MemberVisibilityCanBePrivate", "unused")
object EncodingDetect {

    /**
     * 从 HTML 字符串的 meta 标签中提取声明的字符集名（兼容 <head> 带属性、<HEAD> 大写、无显式 head 片段），
     * 清洗掉 charset= 后可能带的分号/引号/空白，并校验字符集名是否被 JVM 支持，非法声明忽略返回 null。
     */
    internal fun extractHtmlDeclaredCharset(html: String): String? {
        return runCatching {
            val doc = Jsoup.parse(html)
            val metaTags = doc.getElementsByTag("meta")
            for (metaTag in metaTags) {
                var candidate = metaTag.attr("charset").trim()
                if (candidate.isEmpty()) {
                    val httpEquiv = metaTag.attr("http-equiv")
                    if (httpEquiv.equals("content-type", true)) {
                        val content = metaTag.attr("content")
                        val idx = content.indexOf("charset=", ignoreCase = true)
                        candidate = if (idx > -1) {
                            content.substring(idx + "charset=".length)
                        } else if (content.contains(';')) {
                            content.substringAfterLast(';')
                        } else {
                            ""
                        }
                    }
                }
                candidate = candidate.substringBefore(';').trim()
                    .removeSurrounding("\"").removeSurrounding("'").trim()
                if (candidate.isNotEmpty() && runCatching { Charset.isSupported(candidate) }.getOrDefault(false)) {
                    return candidate
                }
            }
            null
        }.getOrNull()
    }

    fun getHtmlEncode(bytes: ByteArray): String {
        val headGuess = extractHtmlDeclaredCharset(String(bytes, Charsets.UTF_8))
        if (!headGuess.isNullOrBlank()) return headGuess
        return getEncode(bytes)
    }

    fun getEncode(bytes: ByteArray): String {
        val match = CharsetDetector().setText(bytes).detect()
        return match?.name ?: "UTF-8"
    }

    /**
     * 得到文件的编码
     */
    fun getEncode(filePath: String): String {
        return getEncode(File(filePath))
    }

    /**
     * 得到文件的编码
     */
    fun getEncode(file: File): String {
        val tempByte = getFileBytes(file)
        if (tempByte.isEmpty()) {
            return "UTF-8"
        }
        return getEncode(tempByte)
    }

    private fun getFileBytes(file: File): ByteArray {
        val byteArray = ByteArray(8000)
        var pos = 0
        try {
            file.inputStream().buffered().use {
                while (pos < byteArray.size) {
                    val n = it.read(byteArray, pos, 1)
                    if (n == -1) {
                        break
                    }
                    if (byteArray[pos] < 0) {
                        pos++
                    }
                }
            }
        } catch (e: Exception) {
            System.err.println("Error: $e")
        }
        return byteArray.copyOf(pos)
    }
}