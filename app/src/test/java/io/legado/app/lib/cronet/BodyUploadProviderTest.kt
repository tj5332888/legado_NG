package io.legado.app.lib.cronet

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import org.chromium.net.UploadDataSink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.nio.ByteBuffer

class BodyUploadProviderTest {

    private class RecordingSink : UploadDataSink() {
        val finalFlags = mutableListOf<Boolean>()
        var rewindSucceededCount = 0
        override fun onReadSucceeded(isFinalChunk: Boolean) { finalFlags.add(isFinalChunk) }
        override fun onReadError(exception: Exception) { throw AssertionError("unexpected onReadError", exception) }
        override fun onRewindSucceeded() { rewindSucceededCount++ }
        override fun onRewindError(exception: Exception) { throw AssertionError("unexpected onRewindError", exception) }
    }

    private fun drain(byteBuffer: ByteBuffer): String {
        byteBuffer.flip()
        val b = ByteArray(byteBuffer.remaining())
        byteBuffer.get(b)
        return String(b, Charsets.UTF_8)
    }

    @Test
    fun readSignalsFinalChunkOnlyWhenDrained() {
        val body = "abcdef".toRequestBody("text/plain".toMediaType())
        val provider = BodyUploadProvider(body)
        val sink = RecordingSink()

        val b1 = ByteBuffer.allocate(2)
        provider.read(sink, b1)
        assertEquals("ab", drain(b1))
        assertEquals(listOf(false), sink.finalFlags)

        val b2 = ByteBuffer.allocate(64)
        provider.read(sink, b2)
        assertEquals("cdef", drain(b2))
        assertEquals("读空缓冲区的最后一块必须传 isFinalChunk=true 给 Cronet 结束上传", listOf(false, true), sink.finalFlags)
    }

    @Test
    fun rewindReplayableBodySucceedsAndRestoresContent() {
        val body = "hello rewind".toRequestBody("text/plain".toMediaType())
        val provider = BodyUploadProvider(body)
        val sink = RecordingSink()

        val first = ByteBuffer.allocate(5)
        provider.read(sink, first)
        assertEquals("hello", drain(first))

        provider.rewind(sink)
        assertEquals(1, sink.rewindSucceededCount)
        val after = ByteBuffer.allocate(64)
        provider.read(sink, after)
        assertEquals("hello rewind", drain(after))
        assertEquals(true, sink.finalFlags.last())
    }

    @Test
    fun rewindOneShotBodyIsRejected() {
        val oneShot = object : RequestBody() {
            override fun contentType() = "text/plain".toMediaType()
            override fun isOneShot(): Boolean = true
            override fun writeTo(sink: BufferedSink) { sink.writeUtf8("once") }
        }
        val provider = BodyUploadProvider(oneShot)
        val sink = RecordingSink()
        try {
            provider.rewind(sink)
            fail("oneShot 不可重放请求体必须拒绝 rewind")
        } catch (_: IllegalStateException) {
            assertEquals(0, sink.rewindSucceededCount)
        }
    }
}
