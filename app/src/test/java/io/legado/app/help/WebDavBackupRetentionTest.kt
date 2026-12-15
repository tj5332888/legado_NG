package io.legado.app.help

import io.legado.app.help.AppWebDav.BackupEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * WebDAV 旧备份清理策略的单元测试。
 * 只测纯函数 backupsToDelete，不依赖网络、不需要 WebDAV 账号。
 */
class WebDavBackupRetentionTest {

    private fun entry(name: String, time: Long) = BackupEntry(name, time)

    @Test
    fun keepCountZeroNeverDeletesAnything() {
        // 默认 0：不清理，用户已有备份一个都不能动。
        val backups = listOf(
            entry("backup_1.zip", 100L),
            entry("backup_2.zip", 200L),
            entry("backup_3.zip", 300L),
        )
        assertTrue(AppWebDav.backupsToDelete(backups, 0).isEmpty())
        assertTrue(AppWebDav.backupsToDelete(backups, -5).isEmpty())
    }

    @Test
    fun keepsTheNewestAndDeletesTheOldest() {
        val oldest = entry("backup_1.zip", 100L)
        val middle = entry("backup_2.zip", 200L)
        val newest = entry("backup_3.zip", 300L)
        // 故意乱序输入，确保按 lastModify 而非传入顺序判断。
        val toDelete = AppWebDav.backupsToDelete(listOf(middle, oldest, newest), 2)
        assertEquals(listOf(oldest), toDelete)
    }

    @Test
    fun deletesNothingWhenWithinLimit() {
        val backups = listOf(
            entry("backup_1.zip", 100L),
            entry("backup_2.zip", 200L),
        )
        assertTrue(AppWebDav.backupsToDelete(backups, 2).isEmpty())
        assertTrue(AppWebDav.backupsToDelete(backups, 5).isEmpty())
    }

    @Test
    fun deletesAllButNewestWhenKeepOne() {
        val backups = (1..4).map { entry("backup_$it.zip", it.toLong() * 100) }
        val toDelete = AppWebDav.backupsToDelete(backups, 1)
        assertEquals(3, toDelete.size)
        assertTrue(toDelete.none { it.name == "backup_4.zip" })
    }
}
