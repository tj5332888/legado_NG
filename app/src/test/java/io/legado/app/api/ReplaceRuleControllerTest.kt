package io.legado.app.api

import io.legado.app.api.controller.ReplaceRuleController
import io.legado.app.data.appDb
import io.legado.app.data.entities.ReplaceRule
import io.legado.app.ui.design.theme.InterfaceFontTestApplication
import io.legado.app.utils.GSON
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = InterfaceFontTestApplication::class)
class ReplaceRuleControllerTest {

    @Test
    fun saveAndDeleteReturnSuccessTrueWhenSucceedingAndErrorOnBadPayload() {
        val rule = ReplaceRule(
            id = 987_654_321L,
            name = "接口测试净化规则",
            pattern = "不存在的测试词",
            replacement = "",
            scope = "test:controller",
        )
        val json = GSON.toJson(rule)
        try {
            val saveResult = ReplaceRuleController.saveRule(json)
            assertTrue("保存成功应返回 isSuccess=true（原 bug 恒为 false）: $saveResult", saveResult.isSuccess)
            assertEquals("", saveResult.errorMsg)

            val delResult = ReplaceRuleController.delete(json)
            assertTrue(delResult.isSuccess)
            assertEquals("", delResult.errorMsg)

            assertFalse(ReplaceRuleController.saveRule("not-json").isSuccess)
            assertFalse(ReplaceRuleController.delete("not-json").isSuccess)
        } finally {
            appDb.replaceRuleDao.delete(rule)
        }
    }
}
