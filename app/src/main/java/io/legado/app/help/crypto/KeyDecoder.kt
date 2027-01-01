package io.legado.app.help.crypto

import cn.hutool.core.codec.Base64
import cn.hutool.core.util.HexUtil
import io.legado.app.utils.isHex

/**
 * 解析书源传入的非对称密钥：支持 PEM（含 BEGIN/END 头）、纯 Base64/Base64Url 文本、
 * 十六进制 DER 字符串，以及已解码的原始 DER 字节数组。
 */
internal object KeyDecoder {

    fun fromString(key: String): ByteArray {
        val trimmed = key.trim()
        require(trimmed.isNotEmpty()) { "密钥不能为空" }
        val body = if (trimmed.contains("-----BEGIN")) {
            trimmed.lineSequence()
                .map { it.trim() }
                .filter { it.isNotEmpty() && !it.startsWith("-----") }
                .joinToString("")
        } else {
            trimmed.filterNot { it.isWhitespace() }
        }
        require(body.isNotEmpty()) { "密钥内容为空" }
        // isHex() 已保证非空且偶数长度；十六进制 DER 串按 hex 解码
        if (body.isHex()) {
            return HexUtil.decodeHex(body)
        }
        return Base64.decode(body.replace('-', '+').replace('_', '/'))
    }

    fun fromBytes(key: ByteArray): ByteArray {
        // 若传入字节数组内容本身是可打印的 PEM/Base64 文本，按文本解码而不是直接当 DER 二进制喂给 KeyFactory
        val isPrintableText = key.isNotEmpty() && key.all {
            val b = it.toInt() and 0xFF
            b == 9 || b == 10 || b == 13 || b in 32..126
        }
        if (isPrintableText) {
            val text = String(key, Charsets.US_ASCII)
            if (text.contains("-----BEGIN") || text.trim().length >= 32) {
                return fromString(text)
            }
        }
        return key
    }
}
