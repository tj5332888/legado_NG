package io.legado.app.utils

import java.io.InputStream
import java.util.*

fun InputStream?.isJson(): Boolean {
    this ?: return false
    this.use { input ->
        // O(1) 内存流式扫描首尾非空白字节：不依赖 available()/skip()，也不会把短读数组里的 0x00 带进来
        var firstNonWs = -1
        var lastNonWs = -1
        val firstThree = ByteArray(3)
        var headCount = 0

        fun feedByte(b: Int) {
            if (firstNonWs == -1 && !isJsonSpaceByte(b)) firstNonWs = b
            if (!isJsonSpaceByte(b)) lastNonWs = b
        }

        val chunk = ByteArray(4096)
        while (true) {
            val n = input.read(chunk)
            if (n <= 0) break
            for (i in 0 until n) {
                val b = chunk[i].toInt() and 0xFF
                if (headCount < 3) {
                    firstThree[headCount++] = b.toByte()
                    if (headCount == 3) {
                        val isBom = firstThree[0] == 0xEF.toByte() &&
                            firstThree[1] == 0xBB.toByte() && firstThree[2] == 0xBF.toByte()
                        if (!isBom) {
                            for (w in 0 until 3) feedByte(firstThree[w].toInt() and 0xFF)
                        }
                    }
                    continue
                }
                feedByte(b)
            }
        }
        if (headCount < 3) {
            // 整个流不足 3 字节（BOM 只可能是 3 字节全长才成立，不足 3 字节按普通内容处理）
            for (w in 0 until headCount) feedByte(firstThree[w].toInt() and 0xFF)
        }
        if (firstNonWs == -1 || lastNonWs == -1) return false
        return (firstNonWs == '{'.code && lastNonWs == '}'.code) ||
            (firstNonWs == '['.code && lastNonWs == ']'.code)
    }
}

private fun isJsonSpaceByte(b: Int): Boolean = b == 0x20 || b == 0x09 || b == 0x0A || b == 0x0D

fun InputStream?.contains(str: String): Boolean {
    this ?: return false
    this.use {
        val scanner = Scanner(it)
        return scanner.findWithinHorizon(str, 0) != null
    }
}
