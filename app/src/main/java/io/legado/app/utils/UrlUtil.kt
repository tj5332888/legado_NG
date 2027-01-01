package io.legado.app.utils

import io.legado.app.BuildConfig
import io.legado.app.constant.AppLog
import io.legado.app.constant.AppPattern.semicolonRegex
import io.legado.app.help.config.AppConfig
import io.legado.app.model.analyzeRule.AnalyzeUrl
import io.legado.app.model.analyzeRule.CustomUrl
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder

object UrlUtil {

    // 有时候文件名在query里，截取path会截到其他内容
    // https://www.example.com/download.php?filename=文件.txt
    // https://www.example.com/txt/文件.txt?token=123456
    private val unExpectFileSuffixs = arrayOf(
        "php", "html"
    )

    fun replaceReservedChar(text: String): String {
        return text.replace("%", "%25")
            .replace(" ", "%20")
            .replace("\"", "%22")
            .replace("#", "%23")
            .replace("&", "%26")
            .replace("(", "%28")
            .replace(")", "%29")
            .replace("+", "%2B")
            .replace(",", "%2C")
            .replace("/", "%2F")
            .replace(":", "%3A")
            .replace(";", "%3B")
            .replace("<", "%3C")
            .replace("=", "%3D")
            .replace(">", "%3E")
            .replace("?", "%3F")
            .replace("@", "%40")
            .replace("\\", "%5C")
            .replace("|", "%7C")
    }


    /* 阅读定义的url,{urlOption} */
    fun getFileName(analyzeUrl: AnalyzeUrl): String? {
        return getFileName(analyzeUrl.url, analyzeUrl.headerMap)
    }

    /**
     * 根据网络url获取文件信息 文件名
     */
    @Suppress("MemberVisibilityCanBePrivate")
    fun getFileName(fileUrl: String, headerMap: Map<String, String>? = null): String? {
        return kotlin.runCatching {
            val url = URL(fileUrl)
            var fileName: String? = getFileNameFromPath(url)
            if (fileName == null) {
                fileName = getFileNameFromResponseHeader(url, headerMap)
            }
            fileName
        }.getOrNull()
    }

    @Suppress("MemberVisibilityCanBePrivate")
    private fun getFileNameFromResponseHeader(
        url: URL,
        headerMap: Map<String, String>? = null
    ): String? {
        // HEAD方式获取链接响应头信息；finally 中确保断开 HttpURLConnection 避免连接泄漏
        val conn: HttpURLConnection = url.openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "HEAD"
            // 下载链接可能还需要header才能成功访问
            headerMap?.forEach { (key, value) ->
                conn.setRequestProperty(key, value)
            }
            // 禁止重定向 否则获取不到响应头返回的Location
            conn.instanceFollowRedirects = false
            conn.connect()

            if (AppConfig.recordLog || BuildConfig.DEBUG) {
                val headers = conn.headerFields
                val headersString = buildString {
                    headers.forEach { (key, value) ->
                        value.forEach {
                            append(key)
                            append(": ")
                            append(it)
                            append("\n")
                        }
                    }
                }
                AppLog.put("$url response header:\n$headersString")
            }

            val raw: String? = conn.getHeaderField("Content-Disposition")
            val redirectUrl: String? = conn.getHeaderField("Location")

            if (raw != null) {
                parseContentDispositionFilename(raw)?.let { return it }
            }
            if (redirectUrl != null) {
                // 用 URL(url, redirectUrl) 解析相对 Location，不对整段 URL 跑 URLDecoder（避免把 + 变空格或解开 %2F）
                val newUrl = runCatching { URL(url, redirectUrl.trim()) }.getOrNull()
                if (newUrl != null) return getFileNameFromPath(newUrl)
            }
            AppLog.put("Cannot obtain URL file name, enable recordLog for response header")
            return null
        } finally {
            runCatching { conn.disconnect() }
        }
    }

    private fun getFileNameFromPath(fileUrl: URL): String? {
        val path = fileUrl.path ?: return null
        val suffix = getSuffix(path, "")
        return if (
            suffix != "" && !unExpectFileSuffixs.contains(suffix)
        ) {
            // URL 路径里的文件名段需做百分号解码（路径中的 + 是字面加号而非空格，不能用 URLDecoder 直接转）
            decodePercentBytes(path.substringAfterLast("/"), Charsets.UTF_8)
                .trim()
                .takeIf { it.isNotBlank() && it != "." && it != ".." }
        } else {
            AppLog.put("getFileNameFromPath: Unexpected file suffix: $suffix")
            null
        }
    }

    /**
     * 解码下载文件名（guessFileName 常返回带百分号编码的路径尾段）：
     * 使用 URLEncodeUtil.decode 保留路径字面 '+' 且容忍裸 '%'，避免 URLDecoder 在非法 '%' 上抛
     * IllegalArgumentException 使下载回调崩溃，或把文件名中的 '+' 变成空格。
     */
    @JvmStatic
    fun decodeDownloadFileName(fileName: String): String =
        me.ag2s.epublib.util.URLEncodeUtil.decode(fileName)

    /** 安全解析 data: 图片数据 URI（支持 base64 与非 base64 百分号编码负载），非法时返回 null 不抛越界异常。 */
    @JvmStatic
    fun decodeDataImageBytes(data: String): ByteArray? = data.decodeDataUrl()

    private val fileSuffixRegex = Regex("^[a-z\\d]+$", RegexOption.IGNORE_CASE)

    /* 获取合法的文件后缀 */
    fun getSuffix(str: String, default: String? = null): String {
        // 必须先剥离查询串与 fragment 再取最后路径段——否则 `?next=/a.zip`、`#frag/b.png`
        // 中 query/fragment 里的 '/' 与 '.' 会被误当作文件后缀
        val suffix = CustomUrl(str).getUrl()
            .substringBefore("?")
            .substringBefore("#")
            .substringAfterLast("/")
            .substringAfterLast(".", "")
        //检查截取的后缀字符是否合法 [a-zA-Z0-9]
        return if (suffix.length > 5 || !suffix.matches(fileSuffixRegex)) {
            if (default == null) {
                AppLog.put("Cannot find legal suffix:\n target: $str\n suffix: $suffix")
            }
            default ?: "ext"
        } else {
            suffix
        }
    }


    /**
     * 按 RFC 5987 / RFC 6266 解析 Content-Disposition 的文件名：
     * - 引号内分号不作为参数分隔符；
     * - 优先使用 filename*=charset'lang'... 解码后的 UTF-8 名称，缺失或解析失败回退 filename=；
     * - 剥离任何目录路径分量，防止服务端返回 ../ 路径穿越文件名。
     */
    internal fun parseContentDispositionFilename(raw: String): String? {
        var starName: String? = null
        var plainName: String? = null

        for (param in splitHeaderParams(raw)) {
            val eq = param.indexOf('=')
            if (eq <= 0) continue
            val key = param.substring(0, eq).trim().lowercase()
            if (key != "filename" && key != "filename*") continue
            val value = unquoteHeaderValue(param.substring(eq + 1).trim())
            if (key == "filename*") {
                val q1 = value.indexOf('\'')
                val q2 = if (q1 >= 0) value.indexOf('\'', q1 + 1) else -1
                if (q1 > 0 && q2 > q1) { // q2 == q1 + 1 时语言标签为空（如 UTF-8''...），同样合法
                    val charsetName = value.substring(0, q1).trim()
                    val charset = runCatching { java.nio.charset.Charset.forName(charsetName) }
                        .getOrDefault(Charsets.UTF_8)
                    val decoded = decodePercentBytes(value.substring(q2 + 1), charset).trim()
                    if (decoded.isNotBlank()) starName = decoded
                }
            } else {
                val trimmed = value.trim()
                if (trimmed.isNotBlank()) plainName = decodePercentBytes(trimmed, Charsets.UTF_8).trim()
            }
        }

        val chosen = (starName ?: plainName) ?: return null
        val clean = chosen.replace('\\', '/').substringAfterLast('/').trim()
        return clean.takeIf { it.isNotBlank() && it != "." && it != ".." }
    }

    private fun splitHeaderParams(header: String): List<String> {
        val parts = ArrayList<String>()
        val sb = StringBuilder()
        var inQuotes = false
        var escaped = false
        for (ch in header) {
            when {
                escaped -> { sb.append(ch); escaped = false }
                ch == '\\' && inQuotes -> { sb.append(ch); escaped = true }
                ch == '"' -> { sb.append(ch); inQuotes = !inQuotes }
                ch == ';' && !inQuotes -> { parts.add(sb.toString()); sb.setLength(0) }
                else -> sb.append(ch)
            }
        }
        if (sb.isNotEmpty()) parts.add(sb.toString())
        return parts
    }

    private fun unquoteHeaderValue(v: String): String {
        if (v.length >= 2 && v.startsWith('"') && v.endsWith('"')) {
            val inner = v.substring(1, v.length - 1)
            return inner.replace("\\\"", "\"").replace("\\\\", "\\")
        }
        return v
    }

    internal fun decodePercentBytes(text: String, charset: java.nio.charset.Charset): String {
        if (!text.contains('%')) return text
        val out = java.io.ByteArrayOutputStream(text.length)
        val bytes = text.toByteArray(Charsets.UTF_8)
        var i = 0
        while (i < bytes.size) {
            val b = bytes[i].toInt() and 0xFF
            if (b == '%'.code && i + 2 < bytes.size) {
                val hi = Character.digit(bytes[i + 1].toInt().toChar(), 16)
                val lo = Character.digit(bytes[i + 2].toInt().toChar(), 16)
                if (hi >= 0 && lo >= 0) {
                    out.write((hi shl 4) or lo)
                    i += 3
                    continue
                }
            }
            out.write(b)
            i++
        }
        return String(out.toByteArray(), charset)
    }
}
