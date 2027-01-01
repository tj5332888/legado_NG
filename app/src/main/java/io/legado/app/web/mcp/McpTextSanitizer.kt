package io.legado.app.web.mcp

/**
 * Removes non-text payloads that are useful to the reader UI but waste model context.
 * The original cached chapter is never modified.
 */
internal object McpTextSanitizer {

    // 标签匹配须跳过引号字符串内部的内容：原 `[^>]*` 遇到 alt="3 > 2" 这类含 '>' 的属性值会提前截断，
    // 只把半截标签替换成 alt 文本，残留 ' 2">' 之类的 HTML 尾巴混进正文。
    private val imageTagBody = """(?:[^>"']|"[^"]*"|'[^']*')*"""
    private val embeddedImageTag = Regex("""(?is)<img\b${imageTagBody}data:image/$imageTagBody>""")
    private val imageTag = Regex("""(?is)<img\b$imageTagBody>""")
    // alt 属性名前必须是空白或串首：原 \b 在 `data-alt="..."` 的 '-' 后也会匹配，把 data-alt 值误当 alt
    private val altAttribute = Regex("""(?is)(?:^|\s)alt\s*=\s*(["'])(.*?)\1""")

    fun forModel(content: String): String {
        val withoutEmbeddedImages = embeddedImageTag.replace(content) { match ->
            imageAlt(match.value).orEmpty()
        }
        return imageTag.replace(withoutEmbeddedImages) { match ->
            imageAlt(match.value) ?: "[图片]"
        }
    }

    private fun imageAlt(tag: String): String? {
        return altAttribute.find(tag)
            ?.groupValues
            ?.getOrNull(2)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.take(200)
    }
}

internal fun mcpInclusiveChapterEnd(start: Int, chapterCount: Int): Int {
    return start.coerceAtLeast(0) + chapterCount.coerceAtLeast(1) - 1
}
