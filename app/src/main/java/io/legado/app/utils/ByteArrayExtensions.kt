package io.legado.app.utils


/**
 * Search the data byte array for the first occurrence
 * of the byte array pattern (KMP 算法).
 */
fun ByteArray.indexOf(pattern: ByteArray, start: Int = 0, stop: Int = size): Int {
    val data = this
    // 空 pattern 按 Kotlin 标准语义返回起始位置；越界或无效区间直接返回 -1 防止 pattern[0]/data[i] 越界
    if (pattern.isEmpty()) return start.coerceIn(0, size)
    if (start < 0 || stop > size || start >= stop || pattern.size > size) return -1
    val failure: IntArray = computeFailure(pattern)

    var j = 0

    for (i in start until stop) {
        while (j > 0 && pattern[j] != data[i]) {
            j = failure[j - 1]
        }
        if (pattern[j] == data[i]) {
            j++
        }
        if (j == pattern.size) {
            return i - pattern.size + 1
        }
    }
    return -1
}

/**
 * Computes the failure function using a boot-strapping process,
 * where the pattern is matched against itself.
 */
private fun computeFailure(pattern: ByteArray): IntArray {
    val failure = IntArray(pattern.size)
    var j = 0
    for (i in 1 until pattern.size) {
        while (j > 0 && pattern[j] != pattern[i]) {
            j = failure[j - 1]
        }
        if (pattern[j] == pattern[i]) {
            j++
        }
        failure[i] = j
    }
    return failure
}
