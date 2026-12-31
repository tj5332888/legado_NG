package io.legado.app.help

import androidx.annotation.Keep
import io.legado.app.utils.GSON
import io.legado.app.utils.fromJsonObject
import org.jsoup.Connection

/**
 * 网络访问 GET/HEAD/POST 的 JSON 字符串请求头重载（`java.get/post/head(url, headerJson)`）。
 *
 * 单独放在子接口而不直接放进 [JsExtensions]：WebView 扩展体系已有同名的 WebView 版
 * `get/post(url, header, timeout)` 返回 String，避免改变 WebView 内两参数调用的分派。
 */
@Keep
@Suppress("unused")
interface JsHttpExtensions : JsExtensions {
    fun get(urlStr: String, header: String?): Connection.Response {
        return get(urlStr, parseJsHttpHeaderMap(header))
    }

    fun head(urlStr: String, header: String?): Connection.Response {
        return head(urlStr, parseJsHttpHeaderMap(header))
    }

    fun post(urlStr: String, body: String, header: String?): Connection.Response {
        return post(urlStr, body, parseJsHttpHeaderMap(header))
    }
}

internal fun parseJsHttpHeaderMap(header: String?): Map<String, String> {
    if (header.isNullOrBlank()) return emptyMap()
    return GSON.fromJsonObject<Map<String, String>>(header).getOrNull() ?: emptyMap()
}
