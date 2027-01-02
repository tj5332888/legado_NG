package io.legado.app.web.mcp

/**
 * Removes non-text payloads that are useful to the reader UI but waste model context.
 * The original cached chapter is never modified.
 */
internal object McpTextSanitizer {

    // 标签匹配须跳过引号字符串内部的内容：原 `[^>]*` 遇到 alt="3 > 2" 这类含 '>' 的属性值会提前截断，
    // 只把半截标签替换成 alt 文本，残留 ' 2">' 之类的 HTML 尾巴混进正文。
    private val imageTagBody = """(?:[^>"']|"[^"]*"|'[^']*')*"""
    private val imageTag = Regex("""(?is)<img\b$imageTagBody>""")
    // alt/src 属性名前必须是空白或串首：\b 在 `data-alt`/`data-src` 的 '-' 后也会误匹配
    private val altAttribute = Regex("""(?is)(?:^|\s)alt\s*=\s*(["'])(.*?)\1""")
    private val srcAttribute = Regex("""(?is)(?:^|\s)src\s*=\s*(["'])(.*?)\1""")

    fun forModel(content: String): String {
        // 单趟处理 <img>：data:image 负载写在 src 属性引号内，原先跨标签正则无法匹配引号内的 data:image，
        // 导致无 alt 的内嵌大图落入普通图分支输出 [图片] 占位符。直接在标签内判 src 属性最准确且无需二次扫描 base64。
        return imageTag.replace(content) { match ->
            val tag = match.value
            val alt = imageAlt(tag)
            val isEmbedded = srcAttribute.find(tag)?.groupValues?.getOrNull(2)
                ?.trimStart()?.startsWith("data:image/", ignoreCase = true) == true
            if (isEmbedded) alt.orEmpty() else (alt ?: "[图片]")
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
