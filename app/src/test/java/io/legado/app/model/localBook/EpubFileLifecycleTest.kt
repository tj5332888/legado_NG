package io.legado.app.model.localBook

import android.os.ParcelFileDescriptor
import io.legado.app.ui.design.theme.InterfaceFontTestApplication
import me.ag2s.epublib.util.zip.AndroidZipFile
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = InterfaceFontTestApplication::class)
class EpubFileLifecycleTest {

    private fun allocateUninitializedEpubFile(pfd: ParcelFileDescriptor, zip: AndroidZipFile): EpubFile {
        val unsafeField = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe")
        unsafeField.isAccessible = true
        val unsafe = unsafeField.get(null)
        val obj = unsafe.javaClass.getMethod("allocateInstance", Class::class.java).invoke(unsafe, EpubFile::class.java) as EpubFile
        EpubFile::class.java.getDeclaredField("fileDescriptor").apply { isAccessible = true; set(obj, pfd) }
        EpubFile::class.java.getDeclaredField("sourceArchive").apply { isAccessible = true; set(obj, zip) }
        return obj
    }

    @Test
    fun epubFileClearClosesPfdAndZipFieldsIdempotently() {
        val pipe1 = ParcelFileDescriptor.createPipe()
        val pipe2 = ParcelFileDescriptor.createPipe()
        val pfdToClose = pipe1[0]
        val pipe2End = pipe2[0]
        val fakeZip = AndroidZipFile(pipe2End, "dummy.zip")
        val ef = allocateUninitializedEpubFile(pfdToClose, fakeZip)

        val compField = EpubFile::class.java.getDeclaredField("eFile").apply { isAccessible = true }
        compField.set(null, ef)
        val fdField = EpubFile::class.java.getDeclaredField("fileDescriptor").apply { isAccessible = true }
        val zipField = EpubFile::class.java.getDeclaredField("sourceArchive").apply { isAccessible = true }

        assertTrue(pfdToClose.fileDescriptor.valid())
        assertTrue(pipe2End.fileDescriptor.valid())

        EpubFile.clear()

        assertNull(compField.get(null))
        assertNull(fdField.get(ef))
        assertNull(zipField.get(ef))
        assertFalse("clear() 后原 PFD 必须关闭", pfdToClose.fileDescriptor.valid())
        assertFalse("clear() 后 zip 内部 PFD 必须关闭", pipe2End.fileDescriptor.valid())
        EpubFile.clear()
        runCatching { pipe1[1].close() }
        runCatching { pipe2[1].close() }
    }
}
