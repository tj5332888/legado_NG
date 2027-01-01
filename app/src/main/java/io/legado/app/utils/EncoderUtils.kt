package io.legado.app.utils

import android.util.Base64

/**
 * 编码工具 escape base64
 */
@Suppress("unused")
object EncoderUtils {

    fun escape(src: String): String {
        // 对齐 ECMAScript 传统 escape()：A-Z a-z 0-9 以及 @ * _ + - . / 不转义，
        // 0x00-0xFF 输出大写两位 %XX，其余输出四位补零大写 %uXXXX（原实现未补零会输出非法的 %u123）
        val tmp = StringBuilder()
        for (char in src) {
            val charCode = char.code
            if (charCode in 48..57 || charCode in 65..90 || charCode in 97..122 ||
                char == '@' || char == '*' || char == '_' || char == '+' || char == '-' || char == '.' || char == '/'
            ) {
                tmp.append(char)
                continue
            }

            val hex = charCode.toString(16).uppercase()
            when {
                charCode < 16 -> tmp.append("%0").append(hex)
                charCode < 256 -> tmp.append('%').append(hex)
                else -> tmp.append("%u").append(hex.padStart(4, '0'))
            }
        }
        return tmp.toString()
    }

    @JvmOverloads
    fun base64Decode(str: String, flags: Int = Base64.DEFAULT): String {
        val bytes = Base64.decode(str, flags)
        return String(bytes, Charsets.UTF_8)
    }

    @JvmOverloads
    fun base64Encode(str: String, flags: Int = Base64.NO_WRAP): String? {
        return Base64.encodeToString(str.toByteArray(Charsets.UTF_8), flags)
    }

    @JvmOverloads
    fun base64Encode(bytes: ByteArray, flags: Int = Base64.NO_WRAP): String {
        return Base64.encodeToString(bytes, flags)
    }
    
    @JvmOverloads
    fun base64DecodeToByteArray(str: String, flags: Int = Base64.DEFAULT): ByteArray {
        return Base64.decode(str, flags)
    }

}
