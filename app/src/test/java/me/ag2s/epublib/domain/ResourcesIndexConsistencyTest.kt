package me.ag2s.epublib.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ResourcesIndexConsistencyTest {

    private fun resource(id: String?, href: String) =
        Resource(id, "<html>$href</html>".toByteArray(), href, MediaTypes.XHTML)

    @Test
    fun removeClearsBothHrefAndIdIndexesAndFreesIdForReuse() {
        val resources = Resources()
        val r = resource("chapter1", "OEBPS/ch1.xhtml")
        resources.add(r)
        assertEquals(r, resources.getById("chapter1"))
        assertEquals(r, resources.getByHref("OEBPS/ch1.xhtml"))

        val removed = resources.remove("OEBPS/ch1.xhtml")
        assertEquals(r, removed)
        assertEquals(0, resources.size())
        assertNull(resources.getByHref("OEBPS/ch1.xhtml"))
        assertNull("remove(href) 后 getById 不能再返回已删除资源", resources.getById("chapter1"))
        assertFalse("remove(href) 后 containsId 应为 false", resources.containsId("chapter1"))

        // 释放后的 id 可以不加改名地复用
        val reused = resource("chapter1", "OEBPS/ch1-new.xhtml")
        resources.add(reused)
        assertEquals("chapter1", reused.id)
        assertEquals(reused, resources.getById("chapter1"))
    }

    @Test
    fun overwriteSameHrefRemovesOldIdFromIdIndex() {
        val resources = Resources()
        val oldRes = resource("old-id", "OEBPS/ch1.xhtml")
        resources.add(oldRes)
        assertEquals(1, resources.size())

        val newRes = resource("new-id", "OEBPS/ch1.xhtml")
        resources.add(newRes)
        assertEquals(1, resources.size())
        assertEquals(newRes, resources.getByHref("OEBPS/ch1.xhtml"))
        assertEquals(newRes, resources.getById("new-id"))
        assertNull("覆盖同 href 后旧 id 索引必须同步移除", resources.getById("old-id"))
        assertFalse(resources.containsId("old-id"))

        // 同 href 且不指定 id 时，派生 id 也不应被旧资源占着导致改名
        val derived1 = resource(null, "OEBPS/ch2.xhtml")
        val derived2 = resource(null, "OEBPS/ch2.xhtml")
        resources.add(derived1)
        resources.add(derived2)
        assertEquals("ch2", derived2.id)
        assertEquals(derived2, resources.getById("ch2"))
    }
}
