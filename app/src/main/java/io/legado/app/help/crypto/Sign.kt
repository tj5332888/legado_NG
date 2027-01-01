package io.legado.app.help.crypto

import androidx.annotation.Keep
import cn.hutool.crypto.KeyUtil
import cn.hutool.crypto.asymmetric.Sign as HutoolSign

@Keep
@Suppress("unused")
class Sign(algorithm: String): HutoolSign(algorithm) {

    fun setPrivateKey(key: ByteArray): Sign {
        setPrivateKey(KeyUtil.generatePrivateKey(algorithm, KeyDecoder.fromBytes(key)))
        return this
    }

    fun setPrivateKey(key: String): Sign = setPrivateKey(KeyDecoder.fromString(key))

    fun setPublicKey(key: ByteArray): Sign {
        setPublicKey(KeyUtil.generatePublicKey(algorithm, KeyDecoder.fromBytes(key)))
        return this
    }

    fun setPublicKey(key: String): Sign = setPublicKey(KeyDecoder.fromString(key))

}

