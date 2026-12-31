package io.legado.app.ui.code

import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE, application = io.legado.app.receiver.NetworkReceiverTestApp::class)
class CodeEditTextTransportTest {

    @Test
    fun smallTextGoesDirectlyIntoIntentExtras() {
        val intent = Intent()
        CodeEditTextTransport.putText(intent, "短规则文本")
        assertEquals("短规则文本", intent.getStringExtra("text"))
        assertNull(intent.getStringExtra("codeEditTransportKey"))
        assertEquals("短规则文本", CodeEditTextTransport.readText(intent))
    }

    @Test
    fun largeTextBypassesBinderExtrasAndIsCleanedUpAfterRead() {
        val bigText = "书源规则片段 const x = 1;\n".repeat(4000)
        assert(bigText.length > CodeEditTextTransport.VIA_INTENT_MAX_CHARS)
        val intent = Intent()
        CodeEditTextTransport.putText(intent, bigText)
        assertNull("大文本不能放进 Intent 的 text extra", intent.getStringExtra("text"))
        assertEquals(bigText, CodeEditTextTransport.readFromData(intent))
        assertNull("首次读取后内存缓存已清理，第二次读取返回 null 而非残留文本",
            CodeEditTextTransport.readFromData(intent))
    }

    @Test
    fun nullDataReturnsNull() {
        assertNull(CodeEditTextTransport.readFromData(null))
    }
}
