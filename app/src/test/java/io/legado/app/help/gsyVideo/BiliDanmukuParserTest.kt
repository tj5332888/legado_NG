package io.legado.app.help.gsyVideo

import master.flame.danmaku.danmaku.model.DanmakuTimer
import master.flame.danmaku.danmaku.model.android.DanmakuContext
import master.flame.danmaku.danmaku.parser.android.AndroidFileSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.xml.sax.helpers.AttributesImpl
import java.io.ByteArrayInputStream
import java.nio.charset.StandardCharsets

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE, application = io.legado.app.receiver.NetworkReceiverTestApp::class)
class BiliDanmukuParserTest {

    private fun newParser(): BiliDanmukuParser {
        val parser = BiliDanmukuParser()
        parser.setConfig(DanmakuContext.create())
        parser.setTimer(DanmakuTimer())
        val f = parser.javaClass.superclass.getDeclaredField("mDispDensity")
        f.isAccessible = true
        f.setFloat(parser, 2.0f)
        return parser
    }

    private fun parseXml(xml: String): List<Pair<String, Long>> {
        val parser = newParser()
        val stream = ByteArrayInputStream(xml.toByteArray(StandardCharsets.UTF_8))
        parser.load(AndroidFileSource(stream))
        val result = parser.parse()
        assertNotNull("XML 解析不应失败", result)
        return result!!.getCollection().map { it.text.toString() to it.time }
    }

    @Test
    fun malformedDanmakuNodesAreSkippedAndValidOnesSurvive() {
        val xml = """<?xml version="1.0" encoding="UTF-8"?>
            <i>
              <d>没有 p 属性</d>
              <d p="12">字段数不够</d>
              <d p="abc,1,25,16777215,1,0,h,1">数字是脏的</d>
              <d p="5.0,1,25,16777215,1422201084,0,hash1,4">正常弹幕A</d>
              <d p="7.5,1,25,16777215,1422201084,0,hash2,5">正常弹幕B</d>
            </i>"""
        val items = parseXml(xml)
        assertEquals("非法 <d> 节点应跳过而不是中断整份 XML 解析，有效弹幕应保留", 2, items.size)
        assertTrue(items.any { it.first == "正常弹幕A" && it.second == 5000L })
        assertTrue(items.any { it.first == "正常弹幕B" && it.second == 7500L })
    }

    @Test
    fun xmlEntitiesAreNotDoubleDecoded() {
        // 用户在弹幕里输入字面文本 "A &amp; B"，XML 中编码为 "A &amp;amp; B"，SAX 解码一次后应为 "A &amp; B"
        val xml = """<?xml version="1.0" encoding="UTF-8"?>
            <i>
              <d p="1.0,1,25,16777215,1,0,h,1">符号 A &amp;amp; B 与 C &amp; D</d>
            </i>"""
        val items = parseXml(xml)
        assertEquals(1, items.size)
        assertEquals("SAX 已解码一次，手动 decodeXmlString 会把 &amp; 再解成 & 造成二次转义错误", "符号 A &amp; B 与 C & D", items[0].first)
    }

    @Test
    fun multiChunkCharacterCallbacksAreConcatenatedInsteadOfOverwritten() {
        // 直接驱动 SAX handler 模拟 characters 被拆成 3 次回调（SAX 规范允许），文本必须拼接完整
        val parser = newParser()
        val handler = parser.XmlContentHandler()
        handler.startDocument()
        val attrs = AttributesImpl().apply {
            addAttribute("", "p", "p", "CDATA", "2.0,1,25,16777215,1,0,hash,99")
        }
        handler.startElement("", "d", "d", attrs)
        handler.characters("前半段".toCharArray(), 0, "前半段".length)
        handler.characters("中间&amp;段".toCharArray(), 0, "中间&amp;段".length)
        handler.characters("后半段".toCharArray(), 0, "后半段".length)
        handler.endElement("", "d", "d")
        handler.endDocument()

        val items = handler.result.getCollection().map { it.text.toString() }
        assertEquals(1, items.size)
        assertEquals("多次 characters 回调必须拼接完整文本，原实现每次 fillText 覆盖只剩最后一段", "前半段中间&amp;段后半段", items[0])
    }
}
