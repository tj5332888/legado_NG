package io.legado.app.utils

import io.legado.app.data.appDb
import io.legado.app.data.entities.DictRule
import io.legado.app.help.readFolderTextContents
import io.legado.app.ui.design.theme.InterfaceFontTestApplication
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = InterfaceFontTestApplication::class)
class FolderTextAndDictRenameTest {

    @Test
    fun readFolderTextContentsHandlesMissingAndEmptyAndSkipsSubdirs() {
        val root = kotlin.io.path.createTempDirectory("folder-text-test-").toFile()
        try {
            // 1. 不存在的路径：返回空串不崩
            assertEquals("", readFolderTextContents(File(root, "not-exist")))

            // 2. 空文件夹：原先 contents.length==0 走 deleteCharAt(-1) 必崩 StringIndexOutOfBoundsException
            val emptyDir = File(root, "empty").apply { mkdirs() }
            assertEquals("", readFolderTextContents(emptyDir))

            // 3. 含子目录 + 多个 txt：跳过子目录并按文件名排序稳定拼接，无末尾多余换行
            val mixedDir = File(root, "mixed").apply { mkdirs() }
            File(mixedDir, "subdir").mkdir()
            File(mixedDir, "b.txt").writeText("beta-content", Charsets.UTF_8)
            File(mixedDir, "a.txt").writeText("alpha-content", Charsets.UTF_8)
            assertEquals("alpha-content\nbeta-content", readFolderTextContents(mixedDir))
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun dictRuleDaoReplaceAtomicallyRenamesPrimaryKeyWithoutLeftoverRow() {
        val tag = System.nanoTime().toString().takeLast(8)
        val oldName = "字典改名旧$tag"
        val newName = "字典改名新$tag"
        val oldRule = DictRule(name = oldName, urlRule = "https://old.example/{{key}}", showRule = "旧展示", sortNumber = 12)
        try {
            appDb.dictRuleDao.insert(oldRule)
            val savedOld = appDb.dictRuleDao.getByName(oldName)!!
            val renamed = oldRule.copy(name = newName, urlRule = "https://new.example/{{key}}")

            appDb.dictRuleDao.replaceAtomically(savedOld, renamed)

            assertNull("改名后旧主键行必须删除", appDb.dictRuleDao.getByName(oldName))
            val stored = appDb.dictRuleDao.getByName(newName)!!
            assertEquals("https://new.example/{{key}}", stored.urlRule)
            assertEquals("旧展示", stored.showRule) // 未变字段保留
            assertEquals(12, stored.sortNumber)

            // 同名字段更新也只更新一行
            appDb.dictRuleDao.replaceAtomically(stored, stored.copy(showRule = "新展示"))
            assertEquals("新展示", appDb.dictRuleDao.getByName(newName)?.showRule)
            assertEquals(1, appDb.dictRuleDao.all.count { it.name == newName })
        } finally {
            listOf(oldName, newName).forEach { n ->
                appDb.dictRuleDao.getByName(n)?.let { appDb.dictRuleDao.delete(it) }
            }
        }
    }
}
