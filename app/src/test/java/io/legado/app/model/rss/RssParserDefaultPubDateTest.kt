package io.legado.app.model.rss

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE, application = io.legado.app.receiver.NetworkReceiverTestApp::class)
class RssParserDefaultPubDateTest {

    @Test
    fun itemsEndingWithPubDateAreAllCollectedWithoutDroppingOrMerging() {
        val xml = """<?xml version="1.0" encoding="UTF-8"?>
<rss version="2.0">
  <channel>
    <title>测试订阅</title>
    <item>
      <title>第一篇</title>
      <link>https://example.com/a/1</link>
      <pubDate>Tue, 30 Dec 2025 10:00:00 GMT</pubDate>
    </item>
    <item>
      <title>第二篇</title>
      <link>https://example.com/a/2</link>
      <pubDate>Wed, 31 Dec 2025 11:30:00 GMT</pubDate>
    </item>
    <item>
      <title>第三篇</title>
      <link>https://example.com/a/3</link>
      <pubDate>Thu, 01 Jan 2026 12:00:00 GMT</pubDate>
    </item>
  </channel>
</rss>"""
        val (list, _) = RssParserDefault.parseXML("默认分类", xml, "https://example.com/rss")
        assertEquals("pubDate 为 item 最后子标签时不能漏加或合并文章", 3, list.size)
        assertEquals(listOf("第一篇", "第二篇", "第三篇"), list.map { it.title })
        assertEquals(
            listOf("https://example.com/a/1", "https://example.com/a/2", "https://example.com/a/3"),
            list.map { it.link }
        )
        assertEquals("Tue, 30 Dec 2025 10:00:00 GMT", list[0].pubDate)
        assertEquals("Wed, 31 Dec 2025 11:30:00 GMT", list[1].pubDate)
        assertEquals("Thu, 01 Jan 2026 12:00:00 GMT", list[2].pubDate)
        assertEquals("默认分类", list[0].sort)
        assertEquals("https://example.com/rss", list[0].origin)
    }

    @Test
    fun descriptionSingleQuotedImgSrcIsExtractedAsThumbnail() {
        val xml = """<?xml version="1.0"?>
<rss><channel>
  <item>
    <title>带图文章</title>
    <link>https://example.com/p</link>
    <description><![CDATA[<p>正文</p><img src='https://cdn.example.com/pic.jpg'/>]]></description>
  </item>
</channel></rss>"""
        val (list, _) = RssParserDefault.parseXML("图测试", xml, "https://example.com/rss")
        assertEquals(1, list.size)
        assertNotNull(list[0].image)
        assertEquals("https://cdn.example.com/pic.jpg", list[0].image)
    }
}
