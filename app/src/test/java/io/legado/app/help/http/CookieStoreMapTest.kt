package io.legado.app.help.http

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class CookieStoreMapTest {

    @Test
    fun emptyValuedCookieIsKeptInMap() {
        val map = CookieStore.cookieToMap("token=abc; cleared=; third=x")
        assertEquals(mapOf("token" to "abc", "cleared" to "", "third" to "x"), map)

        val trailing = CookieStore.cookieToMap("a=1; b=2; empty=;")
        assertEquals(3, trailing.size)
        assertEquals("", trailing["empty"])
    }

    @Test
    fun valuesContainingEqualsAndWhitespaceAreHandled() {
        val map = CookieStore.cookieToMap(" base64 = aGVsbG8= ; empty = ; ; badpair ; =noval ")
        assertEquals("aGVsbG8=", map["base64"])
        assertEquals("", map["empty"])
        assertFalse(map.containsKey("badpair"))
        assertFalse(map.containsKey(""))

        val blank = CookieStore.cookieToMap("   ")
        assertEquals(0, blank.size)
    }
}
