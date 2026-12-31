package io.legado.app.utils

import android.content.Context
import android.content.ContextWrapper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import splitties.init.appCtx
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE, application = io.legado.app.receiver.NetworkReceiverTestApp::class)
class PreferencesDirRestoreTest {

    private fun unwrapContextImpl(context: Context): Any {
        var c = context
        while (c is ContextWrapper) {
            val next = c.baseContext
            if (next === c) break
            c = next
        }
        return c
    }

    private fun mPreferencesDirField(impl: Any): java.lang.reflect.Field {
        return impl.javaClass.getDeclaredField("mPreferencesDir").apply { isAccessible = true }
    }

    @Test
    fun customDirPreferencesRestoreFieldAndKeepFilesSeparate() {
        val impl = unwrapContextImpl(appCtx)
        val field = mPreferencesDirField(impl)
        val beforeFieldValue = field.get(impl)
        val customDir = File(appCtx.cacheDir, "custom-prefs-${System.nanoTime()}")
        assertTrue(customDir.mkdirs())

        val customPrefs = appCtx.getSharedPreferences(customDir.absolutePath, "videoConfig")
        assertNotNull(customPrefs)
        customPrefs!!.edit().putString("autoPlay", "custom-value").commit()

        assertEquals(beforeFieldValue, field.get(impl))

        // 返回的 SharedPreferences 实例本身仍指向自定义目录
        assertEquals("custom-value", customPrefs.getString("autoPlay", null))
        assertTrue(File(customDir, "videoConfig.xml").exists())

        // 之后首次加载另一个全新偏好文件时，绝不能落进 customDir
        val freshName = "fresh-after-custom-${System.nanoTime()}"
        appCtx.getSharedPreferences(freshName, Context.MODE_PRIVATE).edit().putInt("k", 1).commit()
        assertFalse("新偏好文件错误写入了自定义目录", File(customDir, "$freshName.xml").exists())

        customDir.deleteRecursively()
    }

    @Test
    fun directContextImplReceiverAlsoWorksAndRestores() {
        val impl = unwrapContextImpl(appCtx)
        val field = mPreferencesDirField(impl)
        val beforeFieldValue = field.get(impl)
        val customDir = File(appCtx.cacheDir, "direct-impl-${System.nanoTime()}")
        customDir.mkdirs()

        val sp = (impl as Context).getSharedPreferences(customDir.absolutePath, "directPref")
        assertNotNull(sp)
        sp!!.edit().putString("k", "v").commit()
        assertEquals("v", sp.getString("k", null))
        assertEquals(beforeFieldValue, field.get(impl))

        val freshName = "fresh-direct-${System.nanoTime()}"
        (impl as Context).getSharedPreferences(freshName, Context.MODE_PRIVATE)
            .edit().putInt("k", 1).commit()
        assertFalse(File(customDir, "$freshName.xml").exists())
        customDir.deleteRecursively()
    }
}
