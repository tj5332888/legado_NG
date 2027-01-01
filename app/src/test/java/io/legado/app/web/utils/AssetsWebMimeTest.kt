package io.legado.app.web.utils

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE, application = io.legado.app.receiver.NetworkReceiverTestApp::class)
class AssetsWebMimeTest {

    private fun mime(path: String): String {
        val web = AssetsWeb("web")
        val m = web.javaClass.declaredMethods.first { it.name == "getMimeType" }
        m.isAccessible = true
        return m.invoke(web, path) as String
    }

    @Test
    fun extensionlessPathsDoNotThrowAndIgnoreDotInDirectoryName() {
        assertEquals("text/html", mime("web/index"))
        assertEquals("text/html", mime("web/LICENSE"))
        assertEquals("text/html", mime("web/fonts.v1/LICENSE"))
        assertEquals("text/html", mime("web/"))
    }

    @Test
    fun imagesAndFontsHaveProperMimeTypesInsteadOfHtml() {
        assertEquals("image/png", mime("web/uploadBook/img/logo.png"))
        assertEquals("image/jpeg", mime("web/a.jpg"))
        assertEquals("image/jpeg", mime("web/a.jpeg"))
        assertEquals("image/svg+xml", mime("web/icon.svg"))
        assertEquals("font/woff", mime("web/help/css/fonts/f.woff"))
        assertEquals("font/woff2", mime("web/fonts/f.woff2"))
        assertEquals("font/ttf", mime("web/fonts/f.ttf"))
    }

    @Test
    fun existingHtmlJsCssIcoMimeGuardUnchanged() {
        assertEquals("text/html", mime("web/index.html"))
        assertEquals("text/html", mime("web/page.HTM"))
        assertEquals("text/javascript", mime("web/assets/js/md5.js"))
        assertEquals("text/css", mime("web/assets/css/main.css"))
        assertEquals("image/x-icon", mime("web/favicon.ico"))
    }
}
