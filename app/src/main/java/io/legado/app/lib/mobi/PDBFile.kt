package io.legado.app.lib.mobi

import android.os.ParcelFileDescriptor
import io.legado.app.lib.mobi.utils.readString
import io.legado.app.lib.mobi.utils.readUInt16
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel

class PDBFile(private val pfd: ParcelFileDescriptor) {
    private val inputStream: FileInputStream = FileInputStream(pfd.fileDescriptor)
    private val fc: FileChannel = inputStream.channel
    private var closed = false
    private val offsets: IntArray
    val name: String
    val type: String
    val creator: String
    val recordCount: Int

    init {
        val header = ByteArray(79)
        val headerRead = readChannelBytes(fc, header, 0L)
        if (headerRead < 78) {
            close()
            throw java.io.EOFException("PDB header too short: $headerRead bytes")
        }
        val hb = ByteBuffer.wrap(header)
        name = hb.readString(0, 32).trimEnd('\u0000')
        type = hb.readString(60, 4)
        creator = hb.readString(64, 4)
        recordCount = hb.readUInt16(76)

        val tableSize = recordCount * 8
        val table = ByteArray(tableSize)
        readChannelBytes(fc, table, 78L)
        offsets = decodeRecordOffsets(recordCount, table)
    }

    fun getRecordData(index: Int): ByteBuffer {
        if (index !in 0..<recordCount) {
            throw IndexOutOfBoundsException("Record index out of bounds")
        }
        val fileSize = fc.size()
        val start = offsets[index].toLong()
        val end = if (index + 1 < offsets.size) offsets[index + 1].toLong() else fileSize
        val len = (minOf(end, fileSize) - start).coerceAtLeast(0L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        val bytes = ByteArray(len)
        val total = if (len > 0 && start >= 0L && start < fileSize) readChannelBytes(fc, bytes, start) else 0
        // ByteBuffer.wrap 保证 position=0、limit=实际有效字节数，兼容绝对偏移与相对位置两种读取方式
        return ByteBuffer.wrap(if (total == bytes.size) bytes else bytes.copyOf(total)).order(ByteOrder.BIG_ENDIAN)
    }

    fun close() {
        if (closed) return
        closed = true
        runCatching { fc.close() }
        runCatching { inputStream.close() }
        runCatching { pfd.close() }
    }
}

/**
 * 从 FileChannel 指定位置循环读取直到填满 dest 或到达 EOF，返回实际读到的字节数（避免单次 read 短读）。
 */
internal fun readChannelBytes(channel: FileChannel, dest: ByteArray, position: Long): Int {
    val buffer = ByteBuffer.wrap(dest)
    var total = 0
    while (buffer.hasRemaining()) {
        val n = channel.read(buffer, position + total)
        if (n <= 0) break
        total += n
    }
    return total
}

/** 按 PalmDB 大端 uint32 记录偏移表解析偏移数组，纯字节处理不依赖 ByteBuffer position 状态 */
internal fun decodeRecordOffsets(recordCount: Int, tableBytes: ByteArray): IntArray {
    require(recordCount >= 0 && tableBytes.size >= recordCount * 8) { "Record offset table too small" }
    return IntArray(recordCount) { i ->
        val p = i * 8
        ((tableBytes[p].toInt() and 0xFF) shl 24) or
            ((tableBytes[p + 1].toInt() and 0xFF) shl 16) or
            ((tableBytes[p + 2].toInt() and 0xFF) shl 8) or
            (tableBytes[p + 3].toInt() and 0xFF)
    }
}
