package io.legado.app.help.crypto

import cn.hutool.core.codec.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.KeyPairGenerator
import java.util.Base64 as JavaBase64

/** 纯 JVM 测试：验证 AsymmetricCrypto 和 Sign 的 String/ByteArray 密钥解码 */
class AsymmetricKeyDecoderTest {

    private val keyPair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
    private val pubB64 = Base64.encode(keyPair.public.encoded)
    private val privB64 = Base64.encode(keyPair.private.encoded)

    private fun pem(label: String, b64: String): String {
        val lines = b64.chunked(64).joinToString("\n")
        return "-----BEGIN $label-----\n$lines\n-----END $label-----\n"
    }

    @Test
    fun rsaEncryptDecryptWithBase64PemAndHexAndUrlSafeKeys() {
        val message = "字体章节加密内容 12345".toByteArray(Charsets.UTF_8)
        val pubPem = pem("PUBLIC KEY", pubB64)
        val privPem = pem("PRIVATE KEY", privB64)

        // 1. 标准 PEM 文本（原实现 key.encodeToByteArray() 直接把 PEM 文本字节当 DER 二进制必抛 InvalidKeySpecException）
        val encCipher = AsymmetricCrypto("RSA").setPublicKey(pubPem).encrypt(message, true)
        val decPlain = AsymmetricCrypto("RSA").setPrivateKey(privPem).decrypt(encCipher, false)
        assertEquals(String(message, Charsets.UTF_8), String(decPlain, Charsets.UTF_8))

        // 2. 无 PEM 头的纯 Base64 单行文本
        val c2 = AsymmetricCrypto("RSA").setPublicKey(pubB64).encrypt(message, true)
        assertEquals(String(message, Charsets.UTF_8), String(AsymmetricCrypto("RSA").setPrivateKey(privB64).decrypt(c2, false)))

        // 3. Hex 编码的 DER 密钥字符串
        val hexPub = cn.hutool.core.util.HexUtil.encodeHexStr(keyPair.public.encoded)
        val hexPriv = cn.hutool.core.util.HexUtil.encodeHexStr(keyPair.private.encoded)
        val c3 = AsymmetricCrypto("RSA").setPublicKey(hexPub).encrypt(message, true)
        assertEquals(String(message, Charsets.UTF_8), String(AsymmetricCrypto("RSA").setPrivateKey(hexPriv).decrypt(c3, false)))

        // 4. URL-safe Base64（无 +/，用 -_）与空白换行混排
        val urlSafePub = pubB64.replace('+', '-').replace('/', '_')
        val c4 = AsymmetricCrypto("RSA").setPublicKey(urlSafePub).encrypt(message, true)
        assertEquals(String(message, Charsets.UTF_8), String(AsymmetricCrypto("RSA").setPrivateKey(privB64).decrypt(c4, false)))

        // 5. 传入的是 PEM 文本的 ByteArray（而非原始 DER ByteArray）
        val c5 = AsymmetricCrypto("RSA").setPublicKey(pubPem.toByteArray(Charsets.UTF_8)).encrypt(message, true)
        assertEquals(String(message, Charsets.UTF_8), String(AsymmetricCrypto("RSA").setPrivateKey(privPem.toByteArray(Charsets.UTF_8)).decrypt(c5, false)))
    }

    @Test
    fun rsaRawDerByteArrayStillWorksUnchanged() {
        val message = "raw der test".toByteArray()
        val c = AsymmetricCrypto("RSA").setPublicKey(keyPair.public.encoded).encrypt(message, true)
        val d = AsymmetricCrypto("RSA").setPrivateKey(keyPair.private.encoded).decrypt(c, false)
        assertTrue(message.contentEquals(d))
    }

    @Test
    fun signSignAndVerifyAcceptPemStringKeys() {
        val data = "book source sign payload".toByteArray(Charsets.UTF_8)
        val privPem = pem("PRIVATE KEY", privB64)
        val pubPem = pem("PUBLIC KEY", pubB64)

        val sig = Sign("SHA256withRSA").setPrivateKey(privPem).sign(data)
        val ok = Sign("SHA256withRSA").setPublicKey(pubPem).verify(data, sig)
        assertTrue("SHA256withRSA 验签应通过", ok)
    }
}
