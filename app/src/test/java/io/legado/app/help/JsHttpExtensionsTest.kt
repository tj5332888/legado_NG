package io.legado.app.help

import io.legado.app.data.entities.BaseSource
import io.legado.app.model.analyzeRule.AnalyzeRule
import io.legado.app.model.analyzeRule.AnalyzeUrl
import io.legado.app.help.webView.WebJsExtensions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.invoke.MethodHandles
import java.lang.invoke.MethodType
import java.lang.reflect.InvocationHandler
import java.lang.reflect.Method
import java.lang.reflect.Proxy

class JsHttpExtensionsTest {

    private class CaptureHeaders(val headers: Map<String, String>) : RuntimeException()

    private val defaultHandler = InvocationHandler { proxy, method, args ->
        val mapIndex = method.parameterTypes.indexOfFirst { it == Map::class.java }
        if (mapIndex >= 0) {
            @Suppress("UNCHECKED_CAST")
            throw CaptureHeaders((args?.getOrNull(mapIndex) as? Map<String, String>) ?: emptyMap())
        }
        if (method.declaringClass == JsHttpExtensions::class.java) {
            val lookup = MethodHandles.privateLookupIn(method.declaringClass, MethodHandles.lookup())
            val handle = lookup.findSpecial(
                method.declaringClass,
                method.name,
                MethodType.methodType(method.returnType, method.parameterTypes.toList()),
                method.declaringClass,
            ).bindTo(proxy)
            handle.invokeWithArguments(*(args ?: emptyArray()))
        } else {
            throw UnsupportedOperationException("unexpected method ${method.name}")
        }
    }

    private val proxySource = Proxy.newProxyInstance(
        JsHttpExtensions::class.java.classLoader,
        arrayOf(JsHttpExtensions::class.java),
        defaultHandler,
    ) as JsHttpExtensions

    private fun capture(block: () -> Unit): Map<String, String> {
        return try {
            block()
            throw AssertionError("expected CaptureHeaders")
        } catch (e: CaptureHeaders) {
            e.headers
        }
    }

    @Test
    fun jsonHeaderStringIsParsedForGetHeadAndPost() {
        val headerJson = """{"User-Agent":"LegadoTest/1.0","X-Token":"abc"}"""
        val expected = mapOf("User-Agent" to "LegadoTest/1.0", "X-Token" to "abc")

        assertEquals(expected, capture { proxySource.get("https://example.com/a", headerJson) })
        assertEquals(expected, capture { proxySource.head("https://example.com/a", headerJson) })
        assertEquals(expected, capture { proxySource.post("https://example.com/a", "body=1", headerJson) })
    }

    @Test
    fun nullBlankOrInvalidHeaderStringFallsBackToEmptyMap() {
        assertTrue(capture { proxySource.get("https://example.com", null) }.isEmpty())
        assertTrue(capture { proxySource.get("https://example.com", "") }.isEmpty())
        assertTrue(capture { proxySource.get("https://example.com", "not-json") }.isEmpty())
    }

    @Test
    fun httpEntrypointsImplementJsHttpExtensionsButWebViewDoesNot() {
        assertTrue(JsHttpExtensions::class.java.isAssignableFrom(BaseSource::class.java))
        assertTrue(JsHttpExtensions::class.java.isAssignableFrom(AnalyzeRule::class.java))
        assertTrue(JsHttpExtensions::class.java.isAssignableFrom(AnalyzeUrl::class.java))
        assertFalse(JsHttpExtensions::class.java.isAssignableFrom(WebJsExtensions::class.java))
    }
}
