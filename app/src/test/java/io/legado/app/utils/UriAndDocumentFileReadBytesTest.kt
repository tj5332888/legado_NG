package io.legado.app.utils

import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import io.legado.app.ui.design.theme.InterfaceFontTestApplication
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import androidx.test.core.app.ApplicationProvider
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowContentResolver
import java.io.InputStream
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.min

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = InterfaceFontTestApplication::class)
class UriAndDocumentFileReadBytesTest {

    private val context: android.content.Context
        get() = ApplicationProvider.getApplicationContext()

    /** 模拟云盘 SAF 流：available() 只返回 0 或极小的字节数，且每次 read 最多只给 maxChunk 字节 */
    private class CloudStyleInputStream(
        private val data: ByteArray,
        private val reportedAvailable: Int,
        private val maxChunk: Int,
        private val closeCounter: AtomicInteger
    ) : InputStream() {
        private var pos = 0
        override fun available(): Int = reportedAvailable
        override fun read(): Int = if (pos >= data.size) -1 else data[pos++].toInt() and 0xFF
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (len == 0) return 0
            if (pos >= data.size) return -1
            val n = min(minOf(len, maxChunk), data.size - pos)
            System.arraycopy(data, pos, b, off, n)
            pos += n
            return n
        }
        override fun close() {
            closeCounter.incrementAndGet()
        }
    }

    private fun registerCloudStream(
        uri: Uri,
        data: ByteArray,
        reportedAvailable: Int,
        opened: AtomicInteger,
        closed: AtomicInteger
    ) {
        val shadow = Shadow.extract<ShadowContentResolver>(context.contentResolver)
        shadow.registerInputStreamSupplier(uri) {
            opened.incrementAndGet()
            CloudStyleInputStream(data, reportedAvailable, maxChunk = 7, closeCounter = closed)
        }
    }

    @Test
    fun uriReadBytesAndReadTextDoNotTruncateOnMisleadingAvailableOrShortReads() {
        val data = ByteArray(20000) { (it % 250 + 1).toByte() }
        val opened = AtomicInteger(0)
        val closed = AtomicInteger(0)

        // available 返回 0（云流常见）
        val uriZero = Uri.parse("content://cloud.provider.test/file/zero")
        registerCloudStream(uriZero, data, reportedAvailable = 0, opened = opened, closed = closed)
        val outZero = uriZero.readBytes(context)
        assertArrayEquals("available()=0 时必须仍然完整读满全部字节", data, outZero)

        // available 只返回 32（短读又只给 7 字节，旧代码会得到 32 字节且后面 25 字节是 0）
        val uriSmall = Uri.parse("content://cloud.provider.test/file/small")
        registerCloudStream(uriSmall, data, reportedAvailable = 32, opened = opened, closed = closed)
        val outSmall = uriSmall.readBytes(context)
        assertArrayEquals(data, outSmall)

        // 中文文本 + readText 显式 UTF-8 完整解码
        val text = "阅读样式与高亮规则包配置正文🙂".repeat(500)
        val uriText = Uri.parse("content://cloud.provider.test/file/text")
        registerCloudStream(uriText, text.toByteArray(Charsets.UTF_8), reportedAvailable = 0, opened = opened, closed = closed)
        assertEquals(text, uriText.readText(context))

        assertEquals("每次打开的流都必须被关闭", opened.get(), closed.get())
    }

    @Test
    fun documentFileReadBytesAndReadTextDoNotTruncateAndCloseStreams() {
        val data = ByteArray(12000) { (it * 3 % 250 + 1).toByte() }
        val uri = Uri.parse("content://cloud.provider.test/file/doc")
        val opened = AtomicInteger(0)
        val closed = AtomicInteger(0)
        registerCloudStream(uri, data, reportedAvailable = 0, opened = opened, closed = closed)

        val doc = DocumentFile.fromSingleUri(context, uri)!!
        val bytes = doc.readBytes(context)
        assertArrayEquals(data, bytes)

        val textUri = Uri.parse("content://cloud.provider.test/file/doctext")
        val text = "旧备份 JSON 配置内容完整恢复".repeat(300)
        registerCloudStream(textUri, text.toByteArray(Charsets.UTF_8), reportedAvailable = 16, opened = opened, closed = closed)
        val docText = DocumentFile.fromSingleUri(context, textUri)!!
        assertEquals(text, docText.readText(context))

        assertEquals("所有打开的流都应关闭（旧代码正常路径 close 也过，但内容断言先失败）", opened.get(), closed.get())
    }
}
