package io.legado.app.utils

@Suppress("unused")
object Utf8BomUtils {
    private val UTF8_BOM_BYTES = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())

    fun removeUTF8BOM(xmlText: String): String {
        // 字符串层的 BOM 表现为开头的 U+FEFF 字符，直接移除该前缀即可（原按 UTF-8 字节再切字节多走一次转换）
        return xmlText.removePrefix("﻿")
    }

    fun removeUTF8BOM(bytes: ByteArray): ByteArray {
        // 原条件写 bytes.size > 3，恰好 3 字节纯 BOM 数组时漏判；改为 >= 3
        if (hasBom(bytes)) {
            return bytes.copyOfRange(3, bytes.size)
        }
        return bytes
    }

    fun hasBom(bytes: ByteArray): Boolean {
        return bytes.size >= 3
                && bytes[0] == UTF8_BOM_BYTES[0]
                && bytes[1] == UTF8_BOM_BYTES[1]
                && bytes[2] == UTF8_BOM_BYTES[2]
    }
}
