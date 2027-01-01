package me.ag2s.epublib.util

import me.ag2s.epublib.domain.MediaTypes
import me.ag2s.epublib.domain.Resource
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE, application = io.legado.app.receiver.NetworkReceiverTestApp::class)
class EpubDtdEntityResolverTest {

    private fun parse(xml: String): String = ResourceUtil.getAsDocument(
        Resource(xml.toByteArray(Charsets.UTF_8), "test.ncx").apply { setMediaType(MediaTypes.XHTML) }
    ).documentElement.tagName

    @Test
    fun relativeSystemDoctypeDoesNotCrashOrFetchLocalFile() {
        assertEquals("ncx", parse("<!DOCTYPE ncx SYSTEM \"ncx-2005-1.dtd\"><ncx><navMap/></ncx>"))
    }

    @Test
    fun standardHttpNcxPublicDoctypeParsesCleanlyOffline() {
        assertEquals(
            "ncx",
            parse("<!DOCTYPE ncx PUBLIC \"-//NISO//DTD ncx 2005-1//EN\" \"http://www.daisy.org/z3986/2005/ncx-2005-1.dtd\"><ncx><navMap/></ncx>"),
        )
    }

    @Test
    fun httpsExternalDoctypeDoesNotCrashAndInternalEntitiesStillWork() {
        assertEquals(
            "html",
            parse("<!DOCTYPE html SYSTEM \"https://www.w3.org/TR/xhtml1/DTD/xhtml1-strict.dtd\"><html/>"),
        )
        val doc = ResourceUtil.getAsDocument(
            Resource("<!DOCTYPE ncx [<!ENTITY chapter \"第一章\">]><ncx><title>&chapter;</title></ncx>".toByteArray(Charsets.UTF_8), "t.ncx")
                .apply { setMediaType(MediaTypes.XHTML) }
        )
        assertEquals("第一章", doc.getElementsByTagName("title").item(0).textContent)
    }
}
