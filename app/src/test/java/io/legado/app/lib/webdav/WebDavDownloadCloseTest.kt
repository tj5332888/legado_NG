package io.legado.app.lib.webdav

import io.legado.app.ui.design.theme.InterfaceFontTestApplication
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import okio.Buffer
import okio.BufferedSource
import okio.buffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.lazy

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = InterfaceFontTestApplication::class)
class WebDavDownloadCloseTest {

    private class CloseTrackingBody(
        private val payload: ByteArray
    ) : ResponseBody() {
        val closedFlag = AtomicBoolean(false)
        private val bufferSource: BufferedSource = Buffer().write(payload).buffer()
        override fun contentType() = "application/octet-stream".toMediaType()
        override fun contentLength(): Long = payload.size.toLong()
        override fun source(): BufferedSource = bufferSource
        override fun close() {
            closedFlag.set(true)
            super.close()
        }
    }

    private fun injectClient(dav: WebDav, client: OkHttpClient) {
        val field = dav.javaClass.declaredFields.firstOrNull { it.name.startsWith("webDavClient") }
            ?: throw AssertionError("webDavClient delegate field not found")
        field.isAccessible = true
        field.set(dav, lazyOf(client))
    }

    private fun clientReturning(code: Int, message: String, body: CloseTrackingBody): OkHttpClient {
        return OkHttpClient.Builder()
            .addInterceptor { chain: Interceptor.Chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(code)
                    .message(message)
                    .body(body)
                    .build()
            }
            .build()
    }

    @Test
    fun failedHttpStatusClosesResponseBodyInsteadOfLeakingConnection() {
        val errBody = CloseTrackingBody("error page body".toByteArray())
        val client = clientReturning(404, "Not Found", errBody)
        val dav = WebDav("https://example.com/dav/missing.bin", Authorization("u", "p"))
        injectClient(dav, client)

        assertThrows(WebDavException::class.java) {
            runBlocking { dav.downloadInputStream() }
        }
        assertTrue("HTTP 非成功状态 checkResult 抛错时 Response body 必须关闭", errBody.closedFlag.get())
    }

    @Test
    fun successfulDownloadStillReadsFullBytesAndClosesStream() {
        val bytes = ByteArray(5000) { (it % 200 + 1).toByte() }
        val okBody = CloseTrackingBody(bytes)
        val client = clientReturning(200, "OK", okBody)
        val dav = WebDav("https://example.com/dav/ok.bin", Authorization("u", "p"))
        injectClient(dav, client)

        val downloaded = runBlocking { dav.download() }
        assertArrayEquals(bytes, downloaded)
    }
}
