package io.legado.app.help

import android.util.Base64
import io.legado.app.receiver.NetworkReceiverTestApp
import io.legado.app.utils.EncoderUtils
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.nio.charset.StandardCharsets
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE, application = NetworkReceiverTestApp::class)
@Suppress("DEPRECATION")
class JsEncodeUtilsFixTest {

    private val utils = object : JsEncodeUtils {}

    @Test
    fun aesEncodeToStringRoundTripsWithBase64DecodeToString() {
        val text = "第一章：加解密测试🎉 abc 123"
        val key = "1234567890abcdef" // 16 字节
        val iv = "abcdef1234567890" // 16 字节
        // aesEncodeToString 原实现误调 decryptStr 导致加密接口拿明文去解密
        val enc = utils.aesEncodeToString(text, key, "AES/CBC/PKCS5Padding", iv)!!
        val dec = utils.aesBase64DecodeToString(enc, key, "AES/CBC/PKCS5Padding", iv)
        assertEquals(text, dec)
    }

    @Test
    fun aesEncodeArgsBase64StrMatchesIndependentJavaxCipherAndRoundTrips() {
        val rawKey = "K9f8D7s6A5b4C3x2".toByteArray(Charsets.UTF_8) // 16 bytes
        val rawIv = "0123456789abcdef".toByteArray(Charsets.UTF_8) // 16 bytes
        val keyB64 = Base64.encodeToString(rawKey, Base64.NO_WRAP)
        val ivB64 = Base64.encodeToString(rawIv, Base64.NO_WRAP)
        val text = "book source secret body 加密正文"

        val encB64 = utils.aesEncodeArgsBase64Str(text, keyB64, "CBC", "PKCS5Padding", ivB64)!!

        // 独立 Java 标准 Cipher 交叉验证：密钥和 IV 必须是 Base64 解码后的原始字节，而非 Base64 文本字符
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(rawKey, "AES"), IvParameterSpec(rawIv))
        val plain = String(cipher.doFinal(Base64.decode(encB64, Base64.NO_WRAP)), Charsets.UTF_8)
        assertEquals(text, plain)

        // 配套 aesDecodeArgsBase64Str 解密也能还原
        assertEquals(text, utils.aesDecodeArgsBase64Str(encB64, keyB64, "CBC", "PKCS5Padding", ivB64))

        // 反向：用独立 Cipher 加密，aesDecodeArgsBase64Str 能解开
        val encCipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        encCipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(rawKey, "AES"), IvParameterSpec(rawIv))
        val externalCipherB64 = Base64.encodeToString(encCipher.doFinal(text.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
        assertEquals(text, utils.aesDecodeArgsBase64Str(externalCipherB64, keyB64, "CBC", "PKCS5Padding", ivB64))
    }

    @Test
    fun tripleDESArgsBase64IvDecodesToEightBytesAndRoundTrips() {
        val rawKey = "0123456789abcdef01234567".toByteArray(Charsets.UTF_8) // 24 bytes
        val rawIv = "87654321".toByteArray(Charsets.UTF_8) // 8 bytes
        val keyB64 = Base64.encodeToString(rawKey, Base64.NO_WRAP)
        val ivB64 = Base64.encodeToString(rawIv, Base64.NO_WRAP) // 12 个字符带 == 或 =，原实现未解码 IV 导致长度 != 8 报错
        val text = "3des payload 测试"

        val encB64 = utils.tripleDESEncodeArgsBase64Str(text, keyB64, "CBC", "PKCS5Padding", ivB64)!!

        val cipher = Cipher.getInstance("DESede/CBC/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(rawKey, "DESede"), IvParameterSpec(rawIv))
        assertEquals(text, String(cipher.doFinal(Base64.decode(encB64, Base64.NO_WRAP)), Charsets.UTF_8))
        assertEquals(text, utils.tripleDESDecodeArgsBase64Str(encB64, keyB64, "CBC", "PKCS5Padding", ivB64))
    }

    @Test
    fun desEncodeToStringProducesDecryptableBase64NotLossyBinaryString() {
        val text = "DES legacy message 测试"
        val key = "12345678"
        val iv = "87654321"
        // 原实现返回 String(encrypt(data))：二进制密文直接按 UTF-8 转字符串造成不可逆字节损坏
        val enc = utils.desEncodeToString(text, key, "DES/CBC/PKCS5Padding", iv)!!
        assertEquals(text, utils.desBase64DecodeToString(enc, key, "DES/CBC/PKCS5Padding", iv))
    }

    @Test
    fun escapeMatchesEcmaScriptLegacyEscapeSpec() {
        // @ * _ + - . / 不转义；空格 %20；控制符补零两位；中文与 0x123 补四位大写 %uXXXX
        val input = "a b@c*+-./中\u0100\u0001"
        assertEquals("a%20b@c*+-./%u4E2D%u0100%01", EncoderUtils.escape(input))
        // 与标准 URL 解码器配合可正确还原所有非 %u 段（%uXXXX 交给 JS unescape 语义解析）
        val raw = "\u1234"
        assertEquals("%u1234", EncoderUtils.escape(raw))
    }
}
