package io.legado.app.lib.webdav

import org.w3c.dom.Element
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import org.xml.sax.helpers.DefaultHandler
import java.io.StringReader
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import javax.xml.parsers.DocumentBuilderFactory

internal data class WebDavParsedEntry(
    val href: String,
    val displayName: String?,
    val contentType: String,
    val resourceType: String,
    val size: Long,
    val lastModify: Long,
    val etag: String?,
)

private const val WEBDAV_NS = "DAV:"
private val DAV_OK_STATUS = Regex("""HTTP/\d+(?:\.\d+)?\s+200(?:\s.*)?""")
private val DAV_RFC1123 = DateTimeFormatter.RFC_1123_DATE_TIME

/**
 * 用命名空间感知的 DOM 解析 WebDAV 207 Multi-Status 响应：
 * - 按每个节点自身的 namespaceURI == "DAV:" 与 localName 匹配，允许默认命名空间、多个前缀混用，
 *   且局部把前缀重绑到非 DAV 命名空间时不会被误认为 DAV 元素（Jsoup findNS 只比前缀字符串做不到这一点）；
 * - 只读取状态为 200 的 propstat 属性组，目标返回 404/403 时不把失败属性组当成有效条目；
 * - 跳过缺 href 的响应而不是用 `[0]` 抛 IndexOutOfBoundsException 中断整个列表；
 * - 禁止 DTD 与外部实体，防 XXE 读取本地文件。
 */
internal fun parseWebDavEntries(xml: String): List<WebDavParsedEntry> {
    if (xml.isBlank() || "<!DOCTYPE" in xml) return emptyList()
    val document = try {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            isExpandEntityReferences = false
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        }
        val builder = factory.newDocumentBuilder()
        builder.setEntityResolver { _, _ -> throw SAXException("WebDAV response must not reference external entities") }
        builder.setErrorHandler(DefaultHandler())
        builder.parse(InputSource(StringReader(xml.removePrefix("\uFEFF"))))
    } catch (_: Exception) {
        return emptyList()
    } ?: return emptyList()

    val root = document.documentElement ?: return emptyList()
    if (root.namespaceURI != WEBDAV_NS || root.localName != "multistatus") return emptyList()

    val result = ArrayList<WebDavParsedEntry>()
    for (response in root.davChildren("response")) {
        val href = response.davChildren("href").firstOrNull()?.textContent?.trim()
        if (href.isNullOrEmpty()) continue
        val props = response.davChildren("propstat")
            .filter { group ->
                val status = group.davChildren("status").firstOrNull()?.textContent?.trim()
                status != null && DAV_OK_STATUS.matches(status)
            }
            .flatMap { it.davChildren("prop") }
            .toList()
        if (props.isEmpty()) continue

        fun propText(name: String): String? = props.firstNotNullOfOrNull { prop ->
            prop.davChildren(name).firstOrNull()?.textContent?.trim()?.takeIf { it.isNotEmpty() }
        }

        val isCollection = props.any { prop ->
            prop.davChildren("resourcetype").any { rt -> rt.davChildren("collection").any() }
        }
        val size = propText("getcontentlength")?.toLongOrNull() ?: 0L
        val lastModify = propText("getlastmodified")?.let {
            runCatching { ZonedDateTime.parse(it, DAV_RFC1123).toInstant().toEpochMilli() }.getOrNull()
        } ?: 0L

        result.add(
            WebDavParsedEntry(
                href = href,
                displayName = propText("displayname"),
                contentType = propText("getcontenttype").orEmpty(),
                resourceType = if (isCollection) "<collection/>" else "",
                size = size,
                lastModify = lastModify,
                etag = propText("getetag")
            )
        )
    }
    return result
}

private fun Element.davChildren(name: String): Sequence<Element> =
    generateSequence(firstChild) { it.nextSibling }
        .filterIsInstance<Element>()
        .filter { it.namespaceURI == WEBDAV_NS && it.localName == name }
