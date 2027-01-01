package me.ag2s.epublib.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import java.util.Locale

class GuideAndMediaTypesTest {

    @Test
    fun determineMediaTypeStripsQueryFragmentAndHandlesNull() {
        assertSame(MediaTypes.PNG, MediaTypes.determineMediaType("https://example.com/a/cover.png?w=200&h=100#top"))
        assertSame(MediaTypes.XHTML, MediaTypes.determineMediaType("Text/chapter.xhtml#sec1"))
        assertNull(MediaTypes.determineMediaType(null))
        // 未知扩展名保留 UNKNOWN 回退，避免 PackageDocumentWriter 跳过漏打包
        assertSame(MediaTypes.UNKNOWN, MediaTypes.determineMediaType("files/data.customext"))
    }

    @Test
    fun getMediaTypeByNameIsCaseInsensitiveAndTrims() {
        assertSame(MediaTypes.JPG, MediaTypes.getMediaTypeByName("IMAGE/JPEG"))
        assertSame(MediaTypes.XHTML, MediaTypes.getMediaTypeByName(" Application/XHTML+XML "))
        assertSame(MediaTypes.XHTML, MediaTypes.getMediaTypeByName("application/xhtml+xml"))
        assertNull(MediaTypes.getMediaTypeByName(null))
    }

    @Test
    fun guideCoverLookupReflectsDirectListMutationsAndCaseAndNullTypes() {
        val guide = Guide()
        val coverRes = Resource("<html/>".toByteArray(), "Text/cover.xhtml")
        val otherRes = Resource("<html/>".toByteArray(), "Text/other.xhtml")
        val nullType = GuideReference(otherRes, null as String?, "无类型")
        guide.references.add(nullType)
        val coverRef = GuideReference(coverRes, "cover", "封面")
        coverRef.type = "COVER"
        guide.references.add(coverRef)
        assertSame("外部直接改 references 列表后封面也必须被找到", coverRes, guide.coverPage)

        // 在封面之前再插入一个非封面项使原索引偏移：实时查找应仍返回正确封面
        guide.references.add(0, GuideReference(otherRes, "title-page", "扉页"))
        assertSame(coverRes, guide.coverPage)

        // 纯小写 setter 写入的类型同样大小写不敏感匹配
        guide.references.clear()
        guide.references.add(GuideReference(coverRes, "COVER", "封面").apply { type = "Cover" })
        assertSame(coverRes, guide.coverPage)
    }

    @Test
    fun guideTypeAndMediaTypeAreLocaleAndNullSafe() {
        val prev = Locale.getDefault()
        try {
            Locale.setDefault(Locale("tr", "TR"))
            val ref = GuideReference(null, "INDEX", "索引")
            assertEquals("index", ref.type)
        } finally {
            Locale.setDefault(prev)
        }
        val mNullA = MediaType(null, ".a")
        val mNullB = MediaType(null, ".b")
        val mNamed = MediaType("text/x", ".x")
        assertEquals(mNullA, mNullB)
        assertEquals(mNullA.hashCode(), mNullB.hashCode())
        assertFalse(mNullA.equals(mNamed))
        assertFalse(mNamed.equals(mNullA))
    }
}
