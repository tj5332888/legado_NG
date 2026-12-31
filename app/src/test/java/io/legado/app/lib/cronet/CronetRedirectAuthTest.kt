package io.legado.app.lib.cronet

import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CronetRedirectAuthTest {

    private fun redirect(originUrl: String, location: String): Request {
        val origin = Request.Builder()
            .url(originUrl)
            .header("Authorization", "Basic dXNlcjpwYXNz")
            .header("X-Custom", "keep-me")
            .build()
        val response = Response.Builder()
            .request(origin)
            .protocol(Protocol.HTTP_1_1)
            .code(302)
            .message("Found")
            .build()
        return AbsCallBack.buildRedirectRequest(response, "GET", location)
    }

    @Test
    fun crossHostRedirectStripsAuthorizationButKeepsOtherHeaders() {
        val next = redirect("https://dav.example.com/a", "https://cdn.other.com/file.zip?sig=1")
        assertNull(next.header("Authorization"))
        assertEquals("keep-me", next.header("X-Custom"))
        assertEquals("https://cdn.other.com/file.zip?sig=1", next.url.toString())
    }

    @Test
    fun sameHostDifferentPortOrSchemeStripsAuthorization() {
        assertNull(redirect("http://dav.local:8080/a", "http://dav.local:8081/b").header("Authorization"))
        assertNull(redirect("https://dav.local/a", "http://dav.local/b").header("Authorization"))
    }

    @Test
    fun sameOriginRedirectKeepsAuthorization() {
        val next = redirect("https://dav.example.com/a/b", "https://dav.example.com/c")
        assertEquals("Basic dXNlcjpwYXNz", next.header("Authorization"))
    }
}
