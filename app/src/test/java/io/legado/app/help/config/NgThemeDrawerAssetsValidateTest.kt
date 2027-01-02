package io.legado.app.help.config

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = io.legado.app.ui.design.theme.InterfaceFontTestApplication::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NgThemeDrawerAssetsValidateTest {

    private fun context(): Context = ApplicationProvider.getApplicationContext()

    private fun makePng(name: String): File {
        val file = File(context().cacheDir, "$name-${UUID.randomUUID()}.png")
        val bitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        try {
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        } finally {
            bitmap.recycle()
        }
        return file
    }

    @Test
    fun validateImageReleasesFileSoDraftCanBeRenamedImmediately() {
        val source = makePng("draft-ok")
        val target = File(context().filesDir, "moved-${UUID.randomUUID()}.png")
        try {
            NgThemeDrawerAssets.validateImage(source)
            assertTrue("校验后源文件仍可立即重命名移动", source.renameTo(target))
            assertTrue(target.isFile)
        } finally {
            source.delete()
            target.delete()
        }
    }

    @Test
    fun invalidImageRejectedByCopyDraftIsDeletedWithoutOrphanDraft() {
        val invalid = File(context().cacheDir, "bad-${UUID.randomUUID()}.png").apply { writeText("not an image") }
        val draftDir = File(context().cacheDir, "ng_drawer_image_drafts")
        val before = draftDir.listFiles().orEmpty().map { it.name }.toSet()
        try {
            val failed = runCatching {
                runBlocking { NgThemeDrawerAssets.copyDraft(context(), Uri.fromFile(invalid)) }
            }.isFailure
            assertTrue("无效图片草稿必须被拒绝", failed)
            val after = draftDir.listFiles().orEmpty().map { it.name }.toSet()
            assertEquals("拒绝后不得在草稿目录残留孤儿文件", before, after)

            try {
                NgThemeDrawerAssets.validateImage(invalid)
                fail("validateImage 应拒绝非图片字节")
            } catch (_: IllegalArgumentException) {
            }
            assertTrue("校验失败的图片在异常返回后必须可立即删除", invalid.delete())
        } finally {
            invalid.delete()
        }
    }
}
