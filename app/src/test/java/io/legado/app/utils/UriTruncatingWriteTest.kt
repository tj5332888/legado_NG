package io.legado.app.utils

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.pm.ProviderInfo
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver
import java.io.File
import java.io.FileNotFoundException
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = io.legado.app.ui.design.theme.InterfaceFontTestApplication::class)
class UriTruncatingWriteTest {

    class FakeDocProvider : ContentProvider() {
        var backingFile: File? = null
        var rejectWt: Boolean = false
        val modes = mutableListOf<String>()

        override fun onCreate(): Boolean = true

        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
            modes.add(mode)
            val file = backingFile ?: throw FileNotFoundException("no backing file")
            if (mode == "wt" && rejectWt) throw FileNotFoundException("wt unsupported")
            if ("t" in mode) {
                file.writeBytes(ByteArray(0))
            } else if (!file.exists()) {
                file.createNewFile()
            }
            return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_WRITE)
        }

        override fun query(u: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?) = null
        override fun getType(u: Uri): String? = "application/octet-stream"
        override fun insert(u: Uri, v: ContentValues?) = null
        override fun delete(u: Uri, s: String?, a: Array<out String>?) = 0
        override fun update(u: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0
    }

    private fun installProvider(context: Context, backing: File, rejectWt: Boolean = false): Pair<String, FakeDocProvider> {
        val authName = "io.legado.test.saf." + UUID.randomUUID().toString().replace("-", "")
        val provider = FakeDocProvider().apply { backingFile = backing; this.rejectWt = rejectWt }
        provider.attachInfo(context, ProviderInfo().apply { authority = authName })
        ShadowContentResolver.registerProviderInternal(authName, provider)
        return authName to provider
    }

    @Test
    fun contentWriteBytesAndOutputStreamTruncateLongerExistingFile() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val backing = File(context.cacheDir, "saf-trunc-${UUID.randomUUID()}.bin").apply {
            writeText("0123456789012345678901234567890123456789")
        }
        val (authName, provider) = installProvider(context, backing)
        val uri = Uri.parse("content://$authName/doc")
        try {
            assertTrue(uri.writeBytes(context, "新".toByteArray(Charsets.UTF_8)))
            assertEquals("writeBytes 覆盖较短内容后不得残留旧尾部", "新", backing.readText(Charsets.UTF_8))

            backing.writeText("ABCDEFGHIJKLMNOPQRSTUVWXYZ")
            uri.outputStream(context).getOrThrow().use { it.write("abc".toByteArray()) }
            assertEquals("outputStream 覆盖较短内容后不得残留旧尾部", "abc", backing.readText())
            assertTrue(provider.modes.any { it.contains("t") })
        } finally {
            backing.delete()
        }
    }

    @Test
    fun providerWithoutWtFallsBackAndFileUriCanCreateNewFile() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val backing = File(context.cacheDir, "saf-no-wt-${UUID.randomUUID()}.bin").apply { writeText("1234567890") }
        val (authName, _) = installProvider(context, backing, rejectWt = true)
        val uri = Uri.parse("content://$authName/doc")
        try {
            assertTrue(uri.writeBytes(context, "hi".toByteArray()))
            assertTrue(backing.length() >= 2L)
        } finally {
            backing.delete()
        }

        val target = File(context.cacheDir, "new-parent-${UUID.randomUUID()}/sub/new.txt")
        try {
            val fileUri = Uri.fromFile(target)
            fileUri.outputStream(context).getOrThrow().use { it.write("created".toByteArray()) }
            assertEquals("created", target.readText())
        } finally {
            target.parentFile?.parentFile?.deleteRecursively()
        }
    }
}
