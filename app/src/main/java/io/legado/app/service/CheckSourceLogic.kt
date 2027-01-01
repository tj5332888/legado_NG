package io.legado.app.service

import io.legado.app.data.entities.BookChapter
import io.legado.app.exception.TocEmptyException
import java.net.URI

/**
 * 书源校验域名可达性探测的主机与端口解析：
 * 未显式指定端口时 https 走 443、其它协议走 80（原实现对 https 也回退 80，导致仅开放 443 的源误判域名失效）。
 */
internal fun resolveSourceProbeEndpoint(rawUrl: String): Pair<String, Int>? {
    val cleaned = rawUrl.substringBefore("#").trim()
    if (cleaned.isEmpty()) return null
    val uri = runCatching { URI(cleaned) }.getOrNull() ?: return null
    val host = uri.host?.takeIf { it.isNotBlank() } ?: return null
    val port = uri.port.takeIf { it > 0 } ?: if (uri.scheme.equals("https", ignoreCase = true)) 443 else 80
    return host to port
}

/**
 * 从章节目录中挑出用于校验的章节（过滤卷名页、最多取前两章），空目录抛 [TocEmptyException]。
 * 原实现目录为空时直接 `toc.first()` 抛 NoSuchElementException，被归类成「网站失效」而非「目录失效」。
 */
internal fun pickCheckChapters(rawToc: List<BookChapter>): List<BookChapter> {
    val toc = rawToc.asSequence()
        .filter { !(it.isVolume && it.url.startsWith(it.title)) }
        .take(2)
        .toList()
    if (toc.isEmpty()) throw TocEmptyException("章节列表为空")
    return toc
}
