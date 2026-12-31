package io.legado.app.ui.book.read.page.entities

/**
 * 根据页面相对偏移 position 找到所属显示行的下标（行起点为非递减序列）。
 * 找不到（越界或行数为空）返回 -1。
 */
internal fun findReadAloudLineIndex(
    lineCount: Int,
    contentLength: Int,
    position: Int,
    lineStart: (Int) -> Int,
): Int {
    if (lineCount <= 0 || position < 0 || position >= contentLength) return -1
    for (index in 0 until lineCount) {
        val start = lineStart(index)
        val end = if (index + 1 < lineCount) lineStart(index + 1) else contentLength
        if (position >= start && position < end) return index
    }
    return -1
}
