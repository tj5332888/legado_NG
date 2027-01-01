package io.legado.app.model.localBook

import android.net.Uri
import android.util.Base64
import androidx.test.core.app.ApplicationProvider
import io.legado.app.exception.NoStackTraceException
import io.legado.app.help.config.AppConfig
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE, application = io.legado.app.receiver.NetworkReceiverTestApp::class)
class LocalBookDataUrlImportTest {

    private inline fun <T> withBookDir(block: (File) -> T): T {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val dir = File(ctx.cacheDir, "lb-data-url-" + System.nanoTime()).apply { mkdirs() }
        val old = AppConfig.defaultBookTreeUri
        AppConfig.defaultBookTreeUri = Uri.fromFile(dir).toString()
        try {
            return block(dir)
        } finally {
            AppConfig.defaultBookTreeUri = old
            dir.deleteRecursively()
        }
    }

    @Test
    fun nonBase64PercentEncodedDataUrlSavesDecodedUtf8Bytes() = withBookDir {
        val payload = StringBuilder()
        for (b in "第一章+100%".toByteArray(Charsets.UTF_8)) {
            val v = b.toInt() and 0xFF
            if (v in 48..57 || v in 65..90 || v in 97..122) payload.append(v.toChar())
            else payload.append(String.format("%%%02X", v))
        }
        val uri = runBlocking {
            LocalBook.saveBookFile("data:text/plain;charset=utf-8,$payload", "chapter-test.txt")
        }
        val out = File(uri.path!!)
        assertTrue(out.isFile)
        assertArrayEquals("第一章+100%".toByteArray(Charsets.UTF_8), out.readBytes())
    }

    @Test
    fun base64DataUrlStillSavesDecodedBytesGuard() = withBookDir {
        val b64 = Base64.encodeToString("hello base64 正文".toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        val uri = runBlocking {
            LocalBook.saveBookFile("data:text/plain;base64,$b64", "base64-test.txt")
        }
        assertArrayEquals("hello base64 正文".toByteArray(Charsets.UTF_8), File(uri.path!!).readBytes())
    }

    @Test
    fun malformedDataUrlThrowsNoStackTraceException() = withBookDir {
        val err = runCatching {
            runBlocking { LocalBook.saveBookFile("data:,", "bad-test.txt") }
        }.exceptionOrNull()
        assertTrue("should throw NoStackTraceException: $err", err is NoStackTraceException)
    }
}
