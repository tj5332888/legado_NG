package io.legado.app.help.http

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import okio.Buffer
import okio.Timeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE, application = io.legado.app.receiver.NetworkReceiverTestApp::class)
class OkHttpUtilsResourceTest {

    private class TrackingBody(payload: String = "body") : ResponseBody() {
        val closedFlag = java.util.concurrent.atomic.AtomicBoolean(false)
        private val buffer = Buffer().writeUtf8(payload)
        override fun contentType() = "text/plain".toMediaType()
        override fun contentLength() = buffer.size
        override fun source() = buffer
        override fun close() {
            closedFlag.set(true)
            super.close()
        }
    }

    private fun fakeResponse(req: Request, code: Int, body: TrackingBody): Response {
        return Response.Builder()
            .request(req)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message(if (code in 200..299) "OK" else "Error")
            .body(body)
            .build()
    }

    @Test
    fun interimRetryFailuresAreClosedAndLastResponseReturnedOpen() = runBlocking {
        val bodies = mutableListOf<TrackingBody>()
        val count = AtomicInteger(0)
        val client = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val idx = count.getAndIncrement()
                val b = TrackingBody("attempt-$idx").also { bodies.add(it) }
                // 前两次返回 503 触发重试，第三次 200 成功
                fakeResponse(chain.request(), if (idx < 2) 503 else 200, b)
            })
            .build()

        val result = client.newCallResponse(retry = 2) { url("https://example.com/data") }
        assertEquals(200, result.code)
        assertEquals(3, count.get())
        assertTrue("第一次失败响应在重试前必须关闭，不能泄漏", bodies[0].closedFlag.get())
        assertTrue("第二次失败响应在重试前必须关闭，不能泄漏", bodies[1].closedFlag.get())
        assertFalse("成功响应应交调用方所有（不应提前关闭）", bodies[2].closedFlag.get())
        result.close()
    }

    @Test
    fun allAttemptsFailClosesEarlierFailuresAndReturnsLastOpen() = runBlocking {
        val bodies = mutableListOf<TrackingBody>()
        val client = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val b = TrackingBody("fail-${bodies.size}").also { bodies.add(it) }
                fakeResponse(chain.request(), 404, b)
            })
            .build()

        val result = client.newCallResponse(retry = 1) { url("https://example.com/missing") }
        assertEquals(404, result.code)
        assertEquals(2, bodies.size)
        assertTrue("重试 1 次共 2 次尝试，第一次失败响应必须关闭", bodies[0].closedFlag.get())
        assertFalse("最后一次失败响应按契约返回给调用方自行关闭", bodies[1].closedFlag.get())
        result.close()
        assertTrue(bodies[1].closedFlag.get())

        // retry 传负数也不应空循环后 NPE，应按 retry=0 执行一次
        val negBodies = mutableListOf<TrackingBody>()
        val negClient = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val b = TrackingBody("neg").also { negBodies.add(it) }
                fakeResponse(chain.request(), 500, b)
            })
            .build()
        val negRes = negClient.newCallResponse(retry = -5) { url("https://example.com/neg") }
        assertEquals(500, negRes.code)
        assertEquals(1, negBodies.size)
        negRes.close()
    }

    /**
     * 模拟 OkHttp 取消竞态：协程取消触发 Call.cancel()，而在 cancel() 回调里恰好有一条响应已经到达（迟到响应）。
     */
    @Test
    fun lateResponseDeliveredDuringCancellationIsClosed() = runBlocking {
        val lateBody = TrackingBody("late-response")
        val realDelegate = OkHttpClient().newCall(Request.Builder().url("https://example.com/late").build())
        val fakeCall = object : Call by realDelegate {
            override fun cancel() {
                // 模拟底层 socket 缓冲区里刚好到达的响应在 cancel 过程中被投递
                cb?.onResponse(this, fakeResponse(request(), 200, lateBody))
            }
            private var cb: Callback? = null
            override fun enqueue(responseCallback: Callback) { cb = responseCallback }
        }

        val job = async(start = CoroutineStart.UNDISPATCHED) {
            fakeCall.await()
        }
        job.cancelAndJoin()
        assertTrue("协程取消期间迟到的 Response 必须被 onCancellation 关闭，不能静默丢弃", lateBody.closedFlag.get())
    }
}
