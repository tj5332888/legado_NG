package me.ag2s.epublib.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class EpubBookResourceAndTocTest {

    @Test
    fun reAddingSameResourceKeepsIdAndDoesNotDuplicateSpine() {
        val book = EpubBook()
        val chapter = Resource("<p>hi</p>".toByteArray(Charsets.UTF_8), "Text/ch1.xhtml")
        book.addSection("第一章", chapter)
        val idAfterFirst = chapter.id
        assertNotNull(idAfterFirst)

        book.resources.add(chapter)
        assertEquals("重复 add 同一实例不应改掉自己的 id", idAfterFirst, chapter.id)
        assertSame(chapter, book.resources.getById(idAfterFirst))

        book.addSection("第一章（子目录再次引用）", chapter)
        assertEquals("同一 Resource 不应在书脊里重复插入", 1, book.spine.size())
        assertEquals("同一 Resource 在书脊中的位置应为第 0 项", 0, book.spine.getResourceIndex(chapter))
    }

    @Test
    fun reAddingResourceAfterSetIdCleansOldIdMapping() {
        val resources = Resources()
        val r = Resource("<p>hi</p>".toByteArray(Charsets.UTF_8), "Text/ch2.xhtml")
        resources.add(r)
        val oldId = r.id
        r.id = "customExplicitId"
        resources.add(r)
        assertEquals("customExplicitId", r.id)
        assertSame(r, resources.getById("customExplicitId"))
        assertNull("旧 id 映射不应残留", resources.getById(oldId))
        assertFalse(resources.containsId(oldId))
    }

    @Test
    fun dotAndPipeSeparatorsAreLiteralInAddSection() {
        val toc = TableOfContents()
        val res = Resource("<p>hi</p>".toByteArray(Charsets.UTF_8), "Text/a.xhtml")
        val leaf = toc.addSection(res, "卷一.第一章", ".")
        assertNotNull("分隔符为点号时必须按字面量切分而不是正则", leaf)
        assertEquals("第一章", leaf!!.title)
        assertSame(res, leaf.resource)
        assertEquals(1, toc.tocReferences.size)
        assertEquals("卷一", toc.tocReferences[0].title)
        assertEquals(2, toc.calculateDepth())

        val pipeLeaf = toc.addSection(res, "卷二|第二节", "|")
        assertNotNull(pipeLeaf)
        assertEquals("第二节", pipeLeaf!!.title)
    }

    @Test
    fun leadingTrailingSeparatorsIgnoredAndNegativeIntIndexReturnsNull() {
        val toc = TableOfContents()
        val res = Resource("<p>hi</p>".toByteArray(Charsets.UTF_8), "Text/b.xhtml")
        val leaf = toc.addSection(res, "/卷一/第一节/", "/")
        assertNotNull(leaf)
        assertEquals(1, toc.tocReferences.size)
        assertEquals("卷一", toc.tocReferences[0].title)
        assertEquals("第一节", leaf!!.title)

        assertNull(toc.addSection(res, intArrayOf(-1), "第", "节"))
        assertNull(toc.addSection(res, null as IntArray?, "第", "节"))
    }
}
