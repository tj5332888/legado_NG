package io.legado.app.utils

import androidx.annotation.Keep
import java.net.URL
import java.net.URLDecoder

@Keep
@Suppress("MemberVisibilityCanBePrivate")
class JsURL(url: String, baseUrl: String? = null) {

    val searchParams: Map<String, String>?
    val host: String
    val origin: String
    val pathname: String

    init {
        val mUrl = if (!baseUrl.isNullOrEmpty()) {
            val base = URL(baseUrl)
            URL(base, url)
        } else {
            URL(url)
        }
        host = mUrl.host
        origin = if (mUrl.port > 0) {
            "${mUrl.protocol}://$host:${mUrl.port}"
        } else {
            "${mUrl.protocol}://$host"
        }
        pathname = mUrl.path
        val query = mUrl.query
        searchParams = query?.let { _ ->
            val map = hashMapOf<String, String>()
            query.split("&").forEach { param ->
                if (param.isEmpty()) return@forEach
                val x = param.split("=", limit = 2)
                // 键名与值都安全解码；裸 flag 参数（无 =）按 URLSearchParams 语义值为 ""；
                // 遇到非法百分号转义（如未编码的 100%）回退原字符串，不让单个参数把整个 URL 解析搞崩
                val key = runCatching { URLDecoder.decode(x[0], "utf-8") }.getOrDefault(x[0])
                val value = if (x.size == 2) {
                    runCatching { URLDecoder.decode(x[1], "utf-8") }.getOrDefault(x[1])
                } else {
                    ""
                }
                if (key.isNotEmpty()) map[key] = value
            }
            map
        }
    }


}