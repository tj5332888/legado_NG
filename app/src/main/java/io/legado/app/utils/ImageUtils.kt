package io.legado.app.utils

import io.legado.app.constant.AppLog
import io.legado.app.data.entities.BaseSource
import io.legado.app.data.entities.Book
import io.legado.app.data.entities.BookSource
import io.legado.app.data.entities.RssSource
import java.io.ByteArrayInputStream
import java.io.InputStream

/**
 * 加密图片解密工具
 */
object ImageUtils {

    /**
     * @param isCover 根据这个执行书源中不同的解密规则
     * @return 解密失败返回Null 解密规则为空不处理
     */
    fun decode(
        src: String, bytes: ByteArray, isCover: Boolean,
        source: BaseSource?, book: Book? = null
    ): ByteArray? {
        // data URL 常是书源脚本自行下载并解密后 base64 内联的成品图片，再跑解密规则会二次解密损坏图片。
        if (src.startsWith("data:", ignoreCase = true) && isImageBytes(bytes)) return bytes
        val ruleJs = getRuleJs(source, isCover)
        if (ruleJs.isNullOrBlank()) return bytes
        val decoded = kotlin.runCatching {
            source?.evalJS(ruleJs) {
                put("book", book)
                put("result", bytes)
                put("src", src)
            } as ByteArray
        }.onFailure {
            AppLog.putDebug("${src}解密错误", it)
        }.getOrNull()
        return selectDecodedImageBytes(bytes, decoded)
    }

    fun decode(
        src: String, inputStream: InputStream, isCover: Boolean,
        source: BaseSource?, book: Book? = null
    ): InputStream? {
        val original = inputStream.readBytes()
        if (src.startsWith("data:", ignoreCase = true) && isImageBytes(original)) {
            return ByteArrayInputStream(original)
        }
        val ruleJs = getRuleJs(source, isCover)
        if (ruleJs.isNullOrBlank()) return ByteArrayInputStream(original)
        val decoded = kotlin.runCatching {
            source?.evalJS(ruleJs) {
                put("book", book)
                put("result", ByteArrayInputStream(original))
                put("src", src)
            } as ByteArray
        }.onFailure {
            AppLog.putDebug("${src}解密错误", it)
        }.getOrNull()
        return selectDecodedImageBytes(original, decoded)?.let { ByteArrayInputStream(it) }
    }

    /** 解密结果为空或解出来不是图片但原始字节本身是图片时，回退原始字节。 */
    internal fun selectDecodedImageBytes(original: ByteArray, decoded: ByteArray?): ByteArray? {
        if (decoded == null) return if (isImageBytes(original)) original else null
        if (!isImageBytes(decoded) && isImageBytes(original)) return original
        return decoded
    }

    /** 只按文件头魔数判断是否为常见成品图片格式（不解码像素）。 */
    internal fun isImageBytes(bytes: ByteArray): Boolean {
        if (bytes.size < 4) return false
        fun at(index: Int) = bytes[index].toInt() and 0xFF
        // JPEG
        if (at(0) == 0xFF && at(1) == 0xD8 && at(2) == 0xFF) return true
        // PNG
        if (at(0) == 0x89 && at(1) == 0x50 && at(2) == 0x4E && at(3) == 0x47) return true
        // GIF87a / GIF89a
        if (at(0) == 'G'.code && at(1) == 'I'.code && at(2) == 'F'.code && at(3) == '8'.code) return true
        // BMP
        if (at(0) == 'B'.code && at(1) == 'M'.code) return true
        if (bytes.size >= 12) {
            // WebP: RIFF....WEBP
            if (at(0) == 'R'.code && at(1) == 'I'.code && at(2) == 'F'.code && at(3) == 'F'.code &&
                at(8) == 'W'.code && at(9) == 'E'.code && at(10) == 'B'.code && at(11) == 'P'.code
            ) return true
            // HEIF / AVIF: ftyp box
            if (at(4) == 'f'.code && at(5) == 't'.code && at(6) == 'y'.code && at(7) == 'p'.code) return true
        }
        return false
    }

    fun skipDecode(source: BaseSource?, isCover: Boolean): Boolean {
        return getRuleJs(source, isCover).isNullOrBlank()
    }

    private fun getRuleJs(
        source: BaseSource?, isCover: Boolean
    ): String? {
        return when (source) {
            is BookSource ->
                if (isCover) source.coverDecodeJs
                else source.getContentRule().imageDecode

            is RssSource -> source.coverDecodeJs
            else -> null
        }
    }

}