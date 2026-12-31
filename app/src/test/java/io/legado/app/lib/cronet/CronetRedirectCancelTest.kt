package io.legado.app.lib.cronet

import io.legado.app.help.http.okHttpClient
import io.legado.app.receiver.NetworkReceiverTestApp
import okhttp3.Request
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.chromium.net.UrlRequest
import org.chromium.net.UrlResponseInfo
import java.io.IOException
import java.nio.ByteBuffer
import java.util.AbstractMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE, application = NetworkReceiverTestApp::class)
class CronetRedirectCancelTest {

    private class FakeHop : UrlRequest() {
        var started = false
        var cancelled = false
        var doneWhenQueried = false

        override fun start() {
            started = true
        }

        override fun cancel() {
            cancelled = true
        }

        override fun isDone(): Boolean = doneWhenQueried

        override fun followRedirect() {}

        override fun read(byteBuffer: ByteBuffer?) {}

        override fun getStatus(statusListener: StatusListener?) {}
    }

    private class RedirectInfo(
        private val targetUrl: String,
        private val location: String,
    ) : UrlResponseInfo() {
        override fun getUrl(): String = targetUrl
        override fun getUrlChain(): List<String> = listOf(targetUrl)
        override fun getHttpStatusCode(): Int = 302
        override fun getHttpStatusText(): String = "Found"
        override fun getAllHeadersAsList(): MutableList<Map.Entry<String, String>> =
            mutableListOf(AbstractMap.SimpleEntry("Location", location))
        override fun getAllHeaders(): MutableMap<String, MutableList<String>> =
            hashMapOf("Location" to arrayListOf(location))
        override fun wasCached(): Boolean = false
        override fun getNegotiatedProtocol(): String = "http/1.1"
        override fun getProxyServer(): String = ""
        override fun getReceivedByteCount(): Long = 0L
    }

    private class TrackingCallback(
        request: Request,
        call: okhttp3.Call,
        private val nextHops: ArrayDeque<FakeHop>,
    ) : AbsCallBack(request, call, 1000) {
        val errors = mutableListOf<IOException>()

        override fun waitForDone(urlRequest: UrlRequest): okhttp3.Response = throw UnsupportedOperationException()
        override fun onError(error: IOException) { errors.add(error) }
        override fun onSuccess(response: okhttp3.Response) {}

        override fun createUrlRequest(nextRequest: Request): UrlRequest? {
            return if (nextHops.isEmpty()) null else nextHops.removeFirst()
        }
    }

    private fun newOkCall(url: String): okhttp3.Call {
        return okHttpClient.newBuilder().build().newCall(Request.Builder().url(url).build())
    }

    @Test
    fun cancelDuringRedirectCancelsActiveHopInsteadOfOldHop() {
        val req = Request.Builder().url("https://example.com/start").build()
        val hop1 = FakeHop()
        val hop2 = FakeHop()
        val cb = TrackingCallback(req, newOkCall(req.url.toString()), ArrayDeque(listOf(hop2)))

        cb.startTrackedRequest(hop1)
        assertTrue(hop1.started)

        cb.onRedirectReceived(hop1, RedirectInfo(req.url.toString(), "https://example.com/hop2"), "https://example.com/hop2")
        assertTrue(hop1.cancelled)
        cb.onCanceled(hop1, null)
        assertTrue("重定向后的第二跳应被启动", hop2.started)

        cb.cancelActiveRequest()
        assertTrue("取消请求必须取消当前活跃的第二跳而不是已结束的第一跳", hop2.cancelled)
    }

    @Test
    fun newCallBackTimeoutCancelsInFlightCronetRequest() {
        val req = Request.Builder().url("https://example.com/slow").build()
        val call = okHttpClient.newBuilder().build().newCall(req).apply {
            timeout().timeout(80, TimeUnit.MILLISECONDS)
        }
        val hop = FakeHop()
        val cb = NewCallBack(req, call, 1000)
        var thrown: Throwable? = null
        val t = Thread {
            try {
                cb.waitForDone(hop)
            } catch (e: Throwable) {
                thrown = e
            }
        }
        t.isDaemon = true
        t.start()
        var waited = 0
        while (t.isAlive && waited < 5000) {
            Thread.sleep(50)
            org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(50))
            waited += 50
        }
        t.join(500)
        assertTrue("子线程应在超时后及时结束，不应永久阻塞", !t.isAlive)
        assertTrue("超时后必须主动取消 Cronet 原生请求以释放连接（实际异常: $thrown）", hop.cancelled)
        assertTrue(thrown is TimeoutException)
    }

    @Test
    fun oldCallBackDoesNotTreatCancelledRedirectHopAsFinishedAndReturnDummyResponse() {
        val req = Request.Builder().url("https://example.com/redir-slow").build()
        val call = okHttpClient.newBuilder().build().newCall(req).apply {
            timeout().timeout(80, TimeUnit.MILLISECONDS)
        }
        // 模拟重定向后的场景：第一跳已取消（isDone=true），后续跳仍在阻塞。
        val hop0Cancelled = FakeHop().apply { doneWhenQueried = true }
        val cb = OldCallback(req, call, 1000)
        var thrown: Throwable? = null
        val t = Thread {
            try {
                cb.waitForDone(hop0Cancelled)
            } catch (e: Throwable) {
                thrown = e
            }
        }
        t.isDaemon = true
        t.start()
        var waited = 0
        while (t.isAlive && waited < 5000) {
            Thread.sleep(50)
            org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(50))
            waited += 50
        }
        t.join(500)
        assertTrue("子线程应在超时后结束，不应返回占位响应或永久阻塞", !t.isAlive)
        assertTrue("超时应当抛出 IOException（实际: $thrown）", thrown is IOException)
        assertTrue(hop0Cancelled.cancelled)
    }
}
