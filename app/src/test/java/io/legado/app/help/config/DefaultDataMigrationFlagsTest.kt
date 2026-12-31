package io.legado.app.help.config

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import splitties.init.appCtx

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE, application = io.legado.app.receiver.NetworkReceiverTestApp::class)
class DefaultDataMigrationFlagsTest {

    @Test
    fun needUpGettersDoNotConsumeFlagsBeforeImportSucceeds() {
        val prefs = appCtx.getSharedPreferences("local", Context.MODE_PRIVATE)
        val oldToc = prefs.getInt("txtTocRuleVersion", -1)
        val oldDict = prefs.getInt("needUpDictRule", -1)
        try {
            prefs.edit().putInt("txtTocRuleVersion", 0).putInt("needUpDictRule", 0).commit()

            // 多次读取判断仍保持待迁移状态，且磁盘值不被悄悄改写
            repeat(3) {
                assertTrue(LocalConfig.needUpTxtTocRule)
                assertTrue(LocalConfig.needUpDictRule)
            }
            assertEquals(0, prefs.getInt("txtTocRuleVersion", -1))
            assertEquals(0, prefs.getInt("needUpDictRule", -1))

            LocalConfig.markTxtTocRulesUpdated()
            assertFalse(LocalConfig.needUpTxtTocRule)
            assertTrue(LocalConfig.needUpDictRule)
            assertEquals(3, prefs.getInt("txtTocRuleVersion", -1))

            LocalConfig.markDictRulesUpdated()
            assertFalse(LocalConfig.needUpDictRule)
            assertEquals(2, prefs.getInt("needUpDictRule", -1))
        } finally {
            prefs.edit().putInt("txtTocRuleVersion", oldToc).putInt("needUpDictRule", oldDict).commit()
        }
    }
}
