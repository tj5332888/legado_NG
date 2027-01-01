package io.legado.app.utils

import android.os.Environment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.lang.reflect.InvocationTargetException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE, application = io.legado.app.receiver.NetworkReceiverTestApp::class)
class RealPathUtilTest {

    private val storageRoot get() = Environment.getExternalStorageDirectory().toString()

    private fun externalStoragePath(docId: String): String? {
        val m = RealPathUtil::class.java.declaredMethods.firstOrNull {
            it.name.startsWith("externalStoragePathFromDocId") && it.parameterTypes.contentEquals(arrayOf(String::class.java))
        }
        if (m != null) {
            m.isAccessible = true
            return try {
                m.invoke(RealPathUtil, docId) as String?
            } catch (e: InvocationTargetException) {
                throw (e.cause ?: e)
            }
        }
        // HEAD 基线无独立 helper 时执行与旧 getPath externalstorage 分支逐字一致的代码
        val split = docId.split(":")
        val type = split[0]
        if ("primary".equals(type, ignoreCase = true)) {
            return Environment.getExternalStorageDirectory().toString() + "/" + split[1]
        }
        return null
    }

    @Test
    fun primaryRootDocIdWithoutColonDoesNotThrow() {
        assertEquals(storageRoot, externalStoragePath("primary"))
        assertEquals(storageRoot, externalStoragePath("primary:"))
    }

    @Test
    fun relativePathWithAdditionalColonIsNotTruncated() {
        assertEquals("$storageRoot/Books/a:b.epub", externalStoragePath("primary:Books/a:b.epub"))
        assertEquals("$storageRoot/小说/第1章.txt", externalStoragePath("primary:小说/第1章.txt"))
    }

    @Test
    fun nonPrimaryStorageReturnsNullGuard() {
        assertNull(externalStoragePath("sd-card:Books/a.txt"))
    }
}
