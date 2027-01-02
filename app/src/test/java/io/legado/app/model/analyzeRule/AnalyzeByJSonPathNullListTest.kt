package io.legado.app.model.analyzeRule

import io.legado.app.receiver.NetworkReceiverTestApp
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE, application = NetworkReceiverTestApp::class)
class AnalyzeByJSonPathNullListTest {

    @Test
    fun nullElementsInJsonArrayDoNotTruncateLaterValuesOrRenderLiteralNull() {
        val parser = AnalyzeByJSonPath("""{"list":["甲",null,"丙",2],"single":"值","nil":null}""")

        assertEquals(listOf("甲", "丙", "2"), parser.getStringList("$.list"))
        assertEquals("甲\n丙\n2", parser.getString("$.list"))
        assertEquals("值", parser.getString("$.single"))
        assertEquals(listOf("值"), parser.getStringList("$.single"))
        assertEquals("", parser.getString("$.nil"))
        assertEquals(emptyList<String>(), parser.getStringList("$.nil"))
    }
}
