package io.legado.app.lib.cronet

import androidx.annotation.Keep
import okhttp3.RequestBody
import okio.Buffer
import org.chromium.net.UploadDataProvider
import org.chromium.net.UploadDataSink
import java.io.IOException
import java.nio.ByteBuffer

@Keep
class BodyUploadProvider(private val body: RequestBody) : UploadDataProvider(), AutoCloseable {

    private val buffer = Buffer()

    @Volatile
    private var filled: Boolean = false

    init {
        fillBuffer()
    }

    private fun fillBuffer() {
        try {
            buffer.clear()
            filled = true
            body.writeTo(buffer)
            buffer.flush()
        } catch (e: IOException) {
            e.printStackTrace()
        }
    }

    @Throws(IOException::class)
    override fun getLength(): Long {
        return body.contentLength()
    }

    @Throws(IOException::class)
    override fun read(uploadDataSink: UploadDataSink, byteBuffer: ByteBuffer) {
        if (!filled) {
            fillBuffer()
        }
        check(byteBuffer.hasRemaining()) { "Cronet passed a buffer with no bytes remaining" }
        val read = buffer.read(byteBuffer)
        if (read < 0) {
            // 已读到末尾（空请求体或上一轮已读完）：必须告知 finalChunk=true 结束上传，不能回 false 无限空转
            uploadDataSink.onReadSucceeded(true)
            return
        }
        // 本次读取后缓冲区已耗尽则为最后一块（传 true），否则继续传 false 等待下一次 read 回调
        uploadDataSink.onReadSucceeded(buffer.exhausted())
    }

    @Throws(IOException::class)
    override fun rewind(uploadDataSink: UploadDataSink) {
        // OkHttp isOneShot()==true 表示只能发送一次不可重放，禁止 rewind；可重放请求体才允许重绕重发（原判断写反）
        check(!body.isOneShot()) { "Okhttp RequestBody is oneShot and cannot be rewound" }
        filled = false
        fillBuffer()
        uploadDataSink.onRewindSucceeded()
    }

    @Throws(IOException::class)
    override fun close() {
        buffer.close()
        super.close()
    }
}
