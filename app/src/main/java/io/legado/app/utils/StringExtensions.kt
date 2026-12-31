@file:Suppress("unused")

package io.legado.app.utils

import android.annotation.SuppressLint
import android.icu.text.Collator
import android.icu.util.ULocale
import android.net.Uri
import android.text.Editable
import cn.hutool.core.net.URLEncodeUtil
import io.legado.app.constant.AppPattern
import io.legado.app.constant.AppPattern.dataUriRegex
import java.io.File
import java.lang.Character.codePointCount
import java.lang.Character.offsetByCodePoints
import java.net.InetAddress
import java.util.Locale
import java.util.regex.Pattern
import androidx.core.net.toUri

fun String?.safeTrim() = if (this.isNullOrBlank()) null else this.trim()

fun String?.isContentScheme(): Boolean = this?.startsWith("content://") == true

fun String.toEditable(): Editable = Editable.Factory.getInstance().newEditable(this)

fun String.parseToUri(): Uri {
    return if (isUri()) this.toUri() else {
        Uri.fromFile(File(this))
    }
}

fun String?.isUri(): Boolean {
    this ?: return false
    return this.startsWith("file://", true) || isContentScheme()
}

fun String?.isAbsUrl() =
    this?.let {
        it.startsWith("http://", true) || it.startsWith("https://", true)
    } ?: false

fun String?.isDataUrl(): Boolean =
    this?.trimStart()?.startsWith("data:", ignoreCase = true) == true

/**
 * 解析 RFC 2397 data URL（支持大小写 data:、base64 内换行/空白、非 base64 百分号编码）。
 * 非 data URL、缺少逗号分隔符或 base64 非法时返回 null，绝不返回截断的半截字节。
 */
fun String?.decodeDataUrl(): ByteArray? {
    val s = this?.trim() ?: return null
    if (!s.startsWith("data:", ignoreCase = true)) return null
    val comma = s.indexOf(',')
    if (comma <= 5) return null
    val header = s.substring(5, comma)
    val payload = s.substring(comma + 1)
    return runCatching {
        if (header.split(';').any { it.trim().equals("base64", ignoreCase = true) }) {
            val clean = payload.filterNot { it.isWhitespace() }
            if (clean.isEmpty()) {
                ByteArray(0)
            } else {
                // android.util.Base64.DEFAULT 会静默跳过非法字符，先校验字符集避免脏数据解出半截字节
                require(BASE64_PAYLOAD_CHARS.matches(clean)) { "非法 base64 字符" }
                android.util.Base64.decode(clean, android.util.Base64.DEFAULT)
            }
        } else {
            decodePercentPayload(payload)
        }
    }.getOrNull()
}

private val BASE64_PAYLOAD_CHARS = Regex("^[A-Za-z0-9+/]*={0,2}$")

private fun decodePercentPayload(payload: String): ByteArray {
    val out = java.io.ByteArrayOutputStream(payload.length)
    var i = 0
    while (i < payload.length) {
        val c = payload[i]
        if (c == '%' && i + 2 < payload.length) {
            val hi = payload[i + 1].digitToIntOrNull(16)
            val lo = payload[i + 2].digitToIntOrNull(16)
            if (hi != null && lo != null) {
                out.write((hi shl 4) or lo)
                i += 3
                continue
            }
        }
        val codePoint = payload.codePointAt(i)
        if (codePoint < 0x80) {
            out.write(codePoint)
        } else {
            out.write(String(Character.toChars(codePoint)).toByteArray(Charsets.UTF_8))
        }
        i += Character.charCount(codePoint)
    }
    return out.toByteArray()
}

fun String?.isJson(): Boolean =
    this?.run {
        val str = this.trim()
        when {
            str.startsWith("{") && str.endsWith("}") -> true
            str.startsWith("[") && str.endsWith("]") -> true
            else -> false
        }
    } ?: false

fun String?.isJsonObject(): Boolean =
    this?.run {
        val str = this.trim()
        str.startsWith("{") && str.endsWith("}")
    } ?: false

fun String?.isJsonArray(): Boolean =
    this?.run {
        val str = this.trim()
        str.startsWith("[") && str.endsWith("]")
    } ?: false

fun String?.isXml(): Boolean =
    this?.run {
        val str = this.trim()
        str.startsWith("<") && str.endsWith(">")
    } ?: false

fun String?.isTrue(nullIsTrue: Boolean = false): Boolean {
    if (this.isNullOrBlank() || this == "null") {
        return nullIsTrue
    }
    return !this.trim().matches("(?i)^(?:false|no|not|0|0.0)$".toRegex())
}

fun String.isHex(): Boolean {
    // 每字节对应 2 个 hex 字符：空串与奇数长度都不是有效 hex 字节串。
    // 同时避免奇数长度的无填充 Base64 串（字符恰好全是 0-9a-fA-F）被 decrypt(String) 误判成 hex 解码。
    if (isEmpty() || length % 2 != 0) return false
    return all { c ->
        c in '0'..'9' || c in 'A'..'F' || c in 'a'..'f'
    }
}

fun String.splitNotBlank(vararg delimiter: String, limit: Int = 0): Array<String> = run {
    this.split(*delimiter, limit = limit).map { it.trim() }.filterNot { it.isBlank() }
        .toTypedArray()
}

fun String.splitNotBlank(regex: Regex, limit: Int = 0): Array<String> = run {
    this.split(regex, limit).map { it.trim() }.filterNot { it.isBlank() }.toTypedArray()
}

@SuppressLint("ObsoleteSdkInt")
fun String.cnCompare(other: String): Int {
    return if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.N) {
        Collator.getInstance(ULocale.SIMPLIFIED_CHINESE).compare(this, other)
    } else {
        java.text.Collator.getInstance(Locale.CHINA).compare(this, other)
    }
}

/**
 * 字符串所占内存大小
 */
fun String?.memorySize(): Int {
    this ?: return 0
    return 40 + 2 * length
}

/**
 * 是否中文
 */
fun String.isChinese(): Boolean {
    val p = Pattern.compile("[\u4e00-\u9fa5]")
    val m = p.matcher(this)
    return m.find()
}

/**
 * 将字符串拆分为单个字符,包含emoji
 */
fun CharSequence.toStringArray(): Array<String> {
    var codePointIndex = 0
    return try {
        Array(codePointCount(this, 0, length)) {
            val start = codePointIndex
            codePointIndex = offsetByCodePoints(this, start, 1)
            substring(start, codePointIndex)
        }
    } catch (e: Exception) {
        split("").toTypedArray()
    }
}

fun String.escapeRegex(): String {
    return replace(AppPattern.regexCharRegex, "\\\\$0")
}

fun String.encodeURI(): String = URLEncodeUtil.encodeQuery(this)

fun String.normalizeFileName(): String {
    return replace(AppPattern.fileNameRegex2, "_")
        .trim { it.isWhitespace() || it == '.' }
}

/**
 * 将ip字符串转为InetAddress
 */
fun String.parseIpsFromString(): List<InetAddress>? =
    split(",")
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .mapNotNull { it.runCatching { InetAddress.getByName(this) }.getOrNull() }
        .takeIf { it.isNotEmpty() }


fun String.quoteReplacementJs(): String {
    // 该函数唯一用途是把结果交给 Java Matcher.appendReplacement，Java 替换字符串对 '\' 和 '$' 都有特殊解释：
    // 只转义 '\' 不转义 '$' 会让 JS 返回的 "$5" 被当成第 5 个捕获组引用（不存在时报 IndexOutOfBoundsException）。
    return java.util.regex.Matcher.quoteReplacement(this)
}