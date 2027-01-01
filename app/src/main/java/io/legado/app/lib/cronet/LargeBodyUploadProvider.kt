package io.legado.app.lib.cronet

import androidx.annotation.Keep
import okhttp3.RequestBody
import okio.BufferedSource
import okio.Pipe
import okio.buffer
import org.chromium.net.UploadDataProvider
import org.chromium.net.UploadDataSink
import java.io.IOException
import java.nio.ByteBuffer
import java.util.concurrent.ExecutorService
import java.util.concurrent.Future

/**
 * 用于上传大型文件：后台线程把请求体写入 Pipe，Cronet 在 read 中按块读取。
 * @property body 请求体
 * @property executorService 后台写入执行器（调用方所有，本类不关闭它）
 */
@Keep
class LargeBodyUploadProvider(
    private val body: RequestBody,
    private val executorService: ExecutorService
) : UploadDataProvider(), AutoCloseable {
    private val lock = Any()
    private var pipe = Pipe(BUFFER_SIZE.toLong())
    private var source: BufferedSource = pipe.source.buffer()
    private var producerFuture: Future<*>? = null

    @Volatile
    private var generation: Long = 0L

    @Volatile
    private var producerFinished: Boolean = false

    @Volatile
    private var producerError: IOException? = null

    @Volatile
    private var uploadCompleted: Boolean = false

    override fun getLength(): Long {
        return body.contentLength()
    }

    private fun ensureStarted() {
        synchronized(lock) {
            if (producerFuture == null) startProducerLocked()
        }
    }

    private fun startProducerLocked() {
        val currentPipe = pipe
        val gen = generation
        producerFuture = executorService.submit {
            val writeSink = currentPipe.sink.buffer()
            var failed = false
            try {
                body.writeTo(writeSink)
                writeSink.flush()
            } catch (e: Exception) {
                failed = true
                // 仅当仍是当前代次（非 rewind 替换掉的旧任务）时记录错误，避免旧任务污染新上传
                if (gen == generation) {
                    producerError = e as? IOException ?: IOException(e)
                }
            } finally {
                runCatching {
                    if (failed) currentPipe.cancel() else writeSink.close()
                }
                if (gen == generation) {
                    producerFinished = true
                }
            }
        }
    }

    override fun read(uploadDataSink: UploadDataSink, byteBuffer: ByteBuffer) {
        ensureStarted()
        check(byteBuffer.hasRemaining()) { "Cronet passed a buffer with no bytes remaining" }
        try {
            val read = source.read(byteBuffer)
            if (read < 0) {
                val err = producerError
                if (err != null) {
                    uploadDataSink.onReadError(err)
                } else {
                    uploadCompleted = true
                    uploadDataSink.onReadSucceeded(true)
                }
                return
            }
            // 用 Okio 标准 EOF 判定（检查内部缓冲与上游管道 EOF），避免手写内部缓冲计数漏算上游残留字节
            val done = source.exhausted()
            if (done) uploadCompleted = true
            uploadDataSink.onReadSucceeded(done)
        } catch (e: IOException) {
            uploadDataSink.onReadError(producerError ?: e)
        }
    }

    override fun rewind(uploadDataSink: UploadDataSink) {
        // isOneShot=true 表示请求体只能写一次不可重放，必须拒绝；可重放体重建全新管道后必须回调 onRewindSucceeded
        check(!body.isOneShot()) { "Okhttp RequestBody is OneShot" }
        synchronized(lock) {
            producerFuture?.cancel(true)
            runCatching { pipe.cancel() }
            runCatching { source.close() }
            generation++
            producerError = null
            producerFinished = false
            uploadCompleted = false
            pipe = Pipe(BUFFER_SIZE.toLong())
            source = pipe.source.buffer()
            startProducerLocked()
        }
        uploadDataSink.onRewindSucceeded()
    }

    override fun close() {
        // 注意调用方 CronetHelper 用 provider.use { setUploadDataProvider(it, ...) } 包完即 close：
        // 上传尚未完成时绝不能取消/关闭管道，否则会把在途上传直接切断。只在全部读完后清理。
        if (uploadCompleted) {
            runCatching { source.close() }
            runCatching { pipe.cancel() }
        }
    }
}
