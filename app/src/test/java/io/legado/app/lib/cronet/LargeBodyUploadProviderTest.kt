package io.legado.app.lib.cronet

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import org.chromium.net.UploadDataSink
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class LargeBodyUploadProviderTest {

    private class RecordingSink : UploadDataSink() {
        val finalFlags = mutableListOf<Boolean>()
        var rewindSucceededCount = 0
        override fun onReadSucceeded(isFinalChunk: Boolean) { finalFlags.add(isFinalChunk) }
        override fun onReadError(exception: Exception) { throw AssertionError("unexpected onReadError: ${exception.message}", exception) }
        override fun onRewindSucceeded() { rewindSucceededCount++ }
        override fun onRewindError(exception: Exception) { throw AssertionError("unexpected onRewindError", exception) }
    }

    private fun newExecutor(): ExecutorService = Executors.newCachedThreadPool { r ->
        Thread(r, "large-body-test").apply { isDaemon = true }
    }

    private fun readAll(provider: LargeBodyUploadProvider, sink: RecordingSink): ByteArray {
        val out = ByteArrayOutputStream()
        var rounds = 0
        while (rounds++ < 200) {
            val buf = ByteBuffer.allocate(16_384)
            provider.read(sink, buf)
            buf.flip()
            val chunk = ByteArray(buf.remaining())
            buf.get(chunk)
            out.write(chunk, 0, chunk.size)
            if (sink.finalFlags.lastOrNull() == true) return out.toByteArray()
        }
        fail("读取 200 轮后仍未收到 isFinalChunk=true（Cronet 会永远收不到上传完成信号）")
        return ByteArray(0)
    }

    @Test(timeout = 15000L)
    fun completeSmallBodyMarksFinalChunkTrue() {
        val exec = newExecutor()
        try {
            val payload = ByteArray(4096) { (it % 97).toByte() }
            val provider = LargeBodyUploadProvider(payload.toRequestBody("application/octet-stream".toMediaType()), exec)
            val sink = RecordingSink()
            val buf = ByteBuffer.allocate(8192)
            provider.read(sink, buf)
            buf.flip()
            val got = ByteArray(buf.remaining())
            buf.get(got)
            assertArrayEquals(payload, got)
            assertEquals("缓冲区一次读完即应传 isFinalChunk=true", listOf(true), sink.finalFlags)
            // provider.use 提前 close 不应影响后续未完成的读（这里已完成）
            provider.close()
        } finally {
            exec.shutdownNow()
        }
    }

    @Test(timeout = 15000L)
    fun bodyLargerThanPipeBufferStreamsCompletelyWithFinalFlag() {
        val exec = newExecutor()
        try {
            val payload = ByteArray(100_000) { (it % 251).toByte() } // 远大于 32KB Pipe 缓冲
            val provider = LargeBodyUploadProvider(payload.toRequestBody("application/octet-stream".toMediaType()), exec)
            val sink = RecordingSink()
            // 模拟 CronetHelper 提前 provider.close() 的真实调用契约：在读取前 close 也必须照常完成上传
            provider.close()
            val out = readAll(provider, sink)
            assertArrayEquals(payload, out)
            assertEquals(true, sink.finalFlags.last())
        } finally {
            exec.shutdownNow()
        }
    }

    @Test(timeout = 15000L)
    fun rewindReplayableBodyInvokesCallbackAndReplaysFullBody() {
        val exec = newExecutor()
        try {
            val payload = ByteArray(50_000) { (it % 239).toByte() }
            val provider = LargeBodyUploadProvider(payload.toRequestBody("application/octet-stream".toMediaType()), exec)
            val sink = RecordingSink()
            val first = ByteBuffer.allocate(8_192)
            provider.read(sink, first)
            provider.rewind(sink)
            assertEquals("rewind 后必须回调 onRewindSucceeded 否则 Cronet 一直等回调", 1, sink.rewindSucceededCount)
            sink.finalFlags.clear()
            val out = readAll(provider, sink)
            assertArrayEquals(payload, out)
        } finally {
            exec.shutdownNow()
        }
    }

    @Test(timeout = 15000L)
    fun rewindOneShotBodyRejected() {
        val exec = newExecutor()
        try {
            val oneShot = object : RequestBody() {
                override fun contentType() = "application/octet-stream".toMediaType()
                override fun isOneShot() = true
                override fun writeTo(sink: BufferedSink) { sink.write(ByteArray(40_000)) }
            }
            val provider = LargeBodyUploadProvider(oneShot, exec)
            val sink = RecordingSink()
            try {
                provider.rewind(sink)
                fail("oneShot 请求体禁止 rewind")
            } catch (_: IllegalStateException) {
                assertEquals(0, sink.rewindSucceededCount)
            }
        } finally {
            exec.shutdownNow()
        }
    }
}
