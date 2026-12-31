package io.legado.app.model

import com.google.gson.JsonSyntaxException
import io.legado.app.data.entities.BookSource
import io.legado.app.data.entities.ReplaceRule
import io.legado.app.receiver.NetworkReceiverTestApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.nio.charset.StandardCharsets

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE, application = NetworkReceiverTestApp::class)
class RuleUpdateParserTest {

    private fun streamOf(s: String) = ByteArrayInputStream(s.toByteArray(StandardCharsets.UTF_8))

    @Test
    fun parsesArrayWithBomAndWhitespace() {
        val json = "\uFEFF  [ {\"name\":\"规则A\",\"pattern\":\"p1\",\"replacement\":\"r1\"}, {\"name\":\"规则B\",\"pattern\":\"p2\"}] "
        val list = readRuleSubscriptionItems(streamOf(json), ReplaceRule::class.java)
        assertEquals(2, list.size)
        assertEquals("规则A", list[0].name)
        assertEquals("p2", list[1].pattern)
    }

    @Test
    fun parsesSingleObjectAsSingleItemList() {
        val json = """{"bookSourceUrl":"https://example.com/source","bookSourceName":"单条源"}"""
        val list = readRuleSubscriptionItems(streamOf(json), BookSource::class.java)
        assertEquals(1, list.size)
        assertEquals("https://example.com/source", list[0].bookSourceUrl)
    }

    @Test
    fun rejectsNullElementsGarbageAndTrailingJunk() {
        assertThrows(JsonSyntaxException::class.java) {
            readRuleSubscriptionItems(streamOf("""[{"name":"a","pattern":"p"}, null]"""), ReplaceRule::class.java)
        }
        assertThrows(JsonSyntaxException::class.java) {
            readRuleSubscriptionItems(streamOf("不是 JSON"), ReplaceRule::class.java)
        }
        assertThrows(JsonSyntaxException::class.java) {
            readRuleSubscriptionItems(streamOf(""), ReplaceRule::class.java)
        }
        assertThrows(JsonSyntaxException::class.java) {
            readRuleSubscriptionItems(streamOf("""{"name":"a","pattern":"p"} {}"""), ReplaceRule::class.java)
        }
    }
}
