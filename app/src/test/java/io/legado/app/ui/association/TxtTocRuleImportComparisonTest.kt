package io.legado.app.ui.association

import io.legado.app.data.entities.TxtTocRule
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TxtTocRuleImportComparisonTest {

    private val base = TxtTocRule(
        id = 100L, name = "默认目录", rule = "第.+章",
        replacement = "", example = null, serialNumber = 1, enable = true,
    )

    @Test
    fun sameIdWithChangedRuleIsTreatedAsUpdateNotIdentical() {
        val changed = base.copy(rule = "第[一二三四]章")
        // equals 只比 id 仍相等（保留原行为给列表选中用），但导入比较必须识别内容不同
        assertTrue(changed == base)
        assertFalse(changed.hasSameImportContent(base))
        assertFalse(changed.copy(enable = false).hasSameImportContent(base))
        assertFalse(changed.copy(replacement = "x").hasSameImportContent(base))
        assertFalse(changed.copy(name = "新名字").hasSameImportContent(base))
        assertFalse(changed.copy(serialNumber = 5).hasSameImportContent(base))
        assertFalse(changed.copy(example = "例").hasSameImportContent(base))
    }

    @Test
    fun identicalFieldsAndNullBehavior() {
        assertTrue(base.hasSameImportContent(base.copy()))
        assertFalse(base.hasSameImportContent(null))
        assertFalse(base.hasSameImportContent(base.copy(id = 999L)))
    }
}
