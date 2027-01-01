package io.legado.app.utils

import android.webkit.CookieManager
import io.legado.app.utils.NetworkUtils.getBaseUrl
import io.legado.app.utils.NetworkUtils.getDomain
import io.legado.app.utils.NetworkUtils.getSubDomain

/**
 * 清除指定 URL 所属域名的 WebView Cookie。
 * 原实现取裸域名（如 "example.com"，无 http(s):// scheme）传给 WebView 的 getCookie/setCookie，
 * 而 WebView CookieManager 要求带 scheme 的完整 URL，传裸域名解析失败导致几乎清不到任何 Cookie。
 */
fun CookieManager.removeCookie(url: String) {
    val cm = this
    val expiredAt = "Expires=Thu, 01 Jan 1970 00:00:00 GMT"
    for ((targetUrl, domainAttr) in cookieRemovalTargets(url)) {
        val cookieGlob = runCatching { cm.getCookie(targetUrl) }.getOrNull() ?: continue
        cookieGlob.splitNotBlank(";").forEach { pair ->
            val cookieName = pair.substringBefore("=").trim()
            if (cookieName.isNotEmpty()) {
                val domainPart = if (domainAttr.isEmpty()) "" else "; Domain=$domainAttr"
                runCatching {
                    cm.setCookie(targetUrl, "$cookieName=$domainPart; Path=/; $expiredAt")
                }
            }
        }
    }
    runCatching { cm.flush() }
}

/**
 * 计算清除 Cookie 要尝试的 (完整 URL, Domain 属性值) 组合：
 * 覆盖原始 URL 的 host 与主域（eTLD+1），每个目标同时尝试不带 Domain（匹配 host-only cookie）与带 Domain（匹配域作用域 cookie），
 * 并且裸域名输入会补齐 https:// 与 http:// 两种 scheme。
 */
internal fun cookieRemovalTargets(rawUrl: String): List<Pair<String, String>> {
    val out = LinkedHashSet<Pair<String, String>>()
    val base = getBaseUrl(rawUrl)
    if (base != null) {
        val host = getDomain(base)
        if (host.isNotBlank()) {
            out.add(base to "")
        }
    } else {
        val bareHost = rawUrl.trim().substringBefore('/')
        if (bareHost.isNotEmpty() && !bareHost.contains(' ') && !bareHost.contains(':')) {
            out.add("https://$bareHost" to "")
            out.add("http://$bareHost" to "")
        }
    }
    // 原始主机本身也补 Domain 属性变体（覆盖 Domain=.sub.example.com 的 cookie，且不依赖公共后缀表资源）
    val hostOnly = if (base != null) getDomain(base) else ""
    if (hostOnly.isNotBlank() && !hostOnly.contains(' ') && !hostOnly.contains(':') && !hostOnly.contains('/')) {
        out.add("https://$hostOnly" to hostOnly)
        out.add("http://$hostOnly" to hostOnly)
    }
    val sub = runCatching { getSubDomain(rawUrl) }.getOrDefault("").trim()
    // getSubDomain 异常兜底时可能返回带 scheme 的 URL，必须同时排除 ':' 和 '/' 防止拼出 "https://https://..." 畸形地址
    if (sub.isNotBlank() && !sub.contains(' ') && !sub.contains('/') && !sub.contains(':')) {
        out.add("https://$sub" to "")
        out.add("http://$sub" to "")
        out.add("https://$sub" to sub)
        out.add("http://$sub" to sub)
        if (base != null) {
            out.add(base to sub)
        }
    }
    return out.toList()
}
