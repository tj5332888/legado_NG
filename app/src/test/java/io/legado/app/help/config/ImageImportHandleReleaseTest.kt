package io.legado.app.help.config

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import io.legado.app.help.ai.AiImageAssets
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import splitties.init.injectAsAppCtx
import java.io.File
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = io.legado.app.ui.design.theme.InterfaceFontTestApplication::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ImageImportHandleReleaseTest {

    private fun context(): Context = ApplicationProvider.getApplicationContext()

    private fun png(name: String): File {
        context().injectAsAppCtx()
        val file = File(context().cacheDir, "$name-${UUID.randomUUID()}.png")
        val b = Bitmap.createBitmap(16, 10, Bitmap.Config.ARGB_8888)
        b.eraseColor(Color.CYAN)
        try {
            file.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        } finally {
            b.recycle()
        }
        return file
    }

    @Test
    fun headerImageInstallMovesTemporaryAndLeavesNoOrphanTemp() {
        val context = context()
        context.injectAsAppCtx()
        val src = png("header-src")
        fun tempFiles() = context.cacheDir.listFiles().orEmpty()
            .filter { it.name.startsWith(".header-import-") }.map { it.name }.toSet()
        val before = tempFiles()
        try {
            val installed = runBlocking { ReadHeaderImageStore.install(context, Uri.fromFile(src)) }
            assertEquals(16, installed.width)
            assertEquals(10, installed.height)
            assertTrue(File(installed.path).isFile)
            assertEquals("页眉图片安装后不得残留临时文件", before, tempFiles())
            File(installed.path).delete()
        } finally {
            src.delete()
        }
    }

    @Test
    fun headerInspectReleasesFileHandleForImmediateDelete() {
        context().injectAsAppCtx()
        val src = png("header-inspect")
        try {
            val info = ReadHeaderImageStore.inspect(src)
            assertEquals(16, info.width)
            assertEquals(10, info.height)
            assertTrue("inspect 返回后文件必须可立即删除", src.delete())
        } finally {
            src.delete()
        }
    }

    @Test
    fun rejectedAiImageImportDoesNotLeaveOrphanAssetFile() {
        val context = context()
        context.injectAsAppCtx()
        val dir = File(context.filesDir, "ai-image-assets")
        fun names() = dir.listFiles().orEmpty().map { it.name }.toSet()
        val bad = File(context.cacheDir, "ai-bad-${UUID.randomUUID()}.png").apply { writeText("not a real image") }
        val before = names()
        try {
            val failed = runCatching {
                runBlocking { AiImageAssets.importExistingResult(bad) }
            }.isFailure
            assertTrue("无效 AI 图片附件必须被拒绝", failed)
            assertEquals("被拒绝的 AI 图片暂存文件必须被删除，不留孤儿文件", before, names())
        } finally {
            bad.delete()
        }
    }
}
