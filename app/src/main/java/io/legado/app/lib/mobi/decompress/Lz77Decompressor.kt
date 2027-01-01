package io.legado.app.lib.mobi.decompress

import androidx.core.util.Pools.SynchronizedPool

class Lz77Decompressor(private val textRecordSize: Int) : Decompressor {

    val pool = SynchronizedPool<ByteArray>(2)

    override fun decompress(data: ByteArray): ByteArray {
        val out = pool.acquire() ?: ByteArray(textRecordSize)
        try {
            var i = 0
            var o = 0
            while (i < data.size) {
                var c = data[i++].toInt() and 0x00FF
                if (c in 0x01..0x08) {
                    if (o >= out.size) break
                    var j = 0
                    while (j < c && i + j < data.size && o < out.size) {
                        out[o++] = data[i + j]
                        j++
                    }
                    i += c
                } else if (c <= 0x7f) {
                    if (o >= out.size) break
                    out[o++] = c.toByte()
                } else if (c >= 0xC0) {
                    // 空间不足两个字节时直接安全截断，不抛 ArrayIndexOutOfBoundsException
                    if (o + 2 > out.size) break
                    out[o++] = ' '.code.toByte()
                    out[o++] = (c xor 0x80).toByte()
                } else {
                    if (i < data.size) {
                        c = c shl 8 or (data[i++].toInt() and 0xFF)
                        val length = (c and 0x0007) + 3
                        val location = (c shr 3) and 0x7FF

                        if (location in 1..o) {
                            for (j in 0 until length) {
                                if (o >= out.size) break
                                val idx = o - location
                                out[o++] = out[idx]
                            }
                        }
                    }
                }
            }

            return out.copyOf(o)
        } finally {
            // 确保正常返回与异常/截断路径都回收池化缓冲（原代码仅在 result.also 中回收）
            pool.release(out)
        }
    }

}
