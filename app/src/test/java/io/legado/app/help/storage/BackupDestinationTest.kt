package io.legado.app.help.storage

import androidx.documentfile.provider.FakeTreeDocumentFile
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE, application = io.legado.app.receiver.NetworkReceiverTestApp::class)
class BackupDestinationTest {

    private fun tempDir(): File =
        Files.createTempDirectory("backup-dest-test-").toFile().apply { deleteOnExit() }

    @Test
    fun localFileCopyAtomicallyReplacesOldBackupAndCleansTempFiles() = runBlocking<Unit> {
        val dir = tempDir()
        val oldZip = File(dir, "backup.zip").apply { writeText("OLD_BACKUP") }
        val newBytes = ByteArray(100_000) { (it % 251).toByte() }
        val source = File(dir, "staged-source.zip").apply { writeBytes(newBytes) }

        copyBackup(source, dir, "backup.zip")
        assertArrayEquals(newBytes, oldZip.readBytes())
        assertTrue(dir.listFiles()!!.none { it.name.endsWith(".part") })
        dir.deleteRecursively()
    }

    @Test
    fun failedLocalCopyKeepsPreviousBackupIntact() = runBlocking<Unit> {
        val dir = tempDir()
        val oldZip = File(dir, "backup.zip").apply { writeText("LAST_GOOD_BACKUP") }
        val brokenSource = File(dir, "empty-source.zip").apply { writeBytes(ByteArray(0)) }

        try {
            copyBackup(brokenSource, dir, "backup.zip")
            fail("空源备份应当校验失败")
        } catch (_: IllegalStateException) {
            // expected check failure
        }
        assertEquals("LAST_GOOD_BACKUP", oldZip.readText())
        assertTrue(dir.listFiles()!!.none { it.name.endsWith(".part") })
        dir.deleteRecursively()
    }

    @Test
    fun safCopyReplacesOnlyAfterSha256VerificationAndKeepsNoTempDocs() = runBlocking<Unit> {
        val tree = FakeTreeDocumentFile()
        val old = tree.createFile("application/zip", "backup.zip") as FakeTreeDocumentFile
        old.writeData("OLD_SAF_ZIP".toByteArray())
        val newBytes = ByteArray(80_000) { (it % 127).toByte() }
        val source = File(tempDir(), "src.zip").apply { writeBytes(newBytes) }

        copyBackup(
            source = source,
            directory = tree,
            fileName = "backup.zip",
            openOutput = { doc ->
                val fake = doc as FakeTreeDocumentFile
                object : ByteArrayOutputStream() {
                    override fun close() {
                        fake.writeData(toByteArray())
                        super.close()
                    }
                }
            },
            openInput = { doc -> ByteArrayInputStream((doc as FakeTreeDocumentFile).readData()) },
        )

        assertArrayEquals(newBytes, (tree.findFile("backup.zip") as FakeTreeDocumentFile).readData())
        assertEquals(listOf("backup.zip"), tree.allNames())
    }

    @Test
    fun safRenameFailureRollsBackPreviousBackupNameAndKeepsItRestorable() = runBlocking<Unit> {
        val tree = FakeTreeDocumentFile()
        val old = tree.createFile("application/zip", "backup.zip") as FakeTreeDocumentFile
        old.writeData("OLD_GOOD".toByteArray())
        tree.failOnceTargetRename = "backup.zip"
        val source = File(tempDir(), "src2.zip").apply { writeBytes("NEW_ZIP_BYTES".toByteArray()) }

        try {
            copyBackup(
                source = source,
                directory = tree,
                fileName = "backup.zip",
                openOutput = { doc ->
                    val fake = doc as FakeTreeDocumentFile
                    object : ByteArrayOutputStream() {
                        override fun close() {
                            fake.writeData(toByteArray())
                            super.close()
                        }
                    }
                },
                openInput = { doc -> ByteArrayInputStream((doc as FakeTreeDocumentFile).readData()) },
            )
            fail("新文档改名失败应当抛出异常并回滚")
        } catch (_: IllegalStateException) {
            // expected rollback path
        }
        assertEquals(listOf("backup.zip"), tree.allNames())
        assertEquals("OLD_GOOD", (tree.findFile("backup.zip") as FakeTreeDocumentFile).readData().decodeToString())
    }
}
