package io.legado.app.model

import com.script.rhino.RhinoScriptEngine
import com.sun.net.httpserver.HttpServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.InetSocketAddress
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE, application = io.legado.app.receiver.NetworkReceiverTestApp::class)
class SharedJsScopeUrlInvalidationTest {

    private var server: HttpServer? = null
    private val cleanupLibs = mutableListOf<String>()
    private val pool = Executors.newCachedThreadPool { r ->
        Thread(r, "jslib-test-worker").apply { isDaemon = true }
    }

    @After
    fun tearDown() {
        cleanupLibs.forEach { runCatching { SharedJsScope.remove(it) } }
        pool.shutdownNow()
        server?.stop(0)
    }

    @Test
    fun refreshFromOneJsLibInvalidatesAliasScopeSharingSameRemoteUrl() {
        val requests = AtomicInteger(0)
        val body = AtomicReference("var libVersion = 'v1';")
        val s = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server = s
        s.createContext("/lib.js") { ex ->
            requests.incrementAndGet()
            val bytes = body.get().toByteArray(StandardCharsets.UTF_8)
            ex.sendResponseHeaders(200, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        s.start()
        val url = "http://127.0.0.1:${s.address.port}/lib.js"
        val libA = """{"lib":"$url"}"""
        val libB = """{"alias":"$url"}"""
        cleanupLibs += libA
        cleanupLibs += libB

        val scopeA = SharedJsScope.getScope(libA, null)!!
        assertEquals("v1", RhinoScriptEngine.eval("libVersion", scopeA))
        val scopeB = SharedJsScope.getScope(libB, null)!!
        assertEquals("v1", RhinoScriptEngine.eval("libVersion", scopeB))

        body.set("var libVersion = 'v2';")
        SharedJsScope.remove(libA)

        val scopeBAfter = SharedJsScope.getScope(libB, null)!!
        assertNotSame(scopeB, scopeBAfter)
        assertEquals("v2", RhinoScriptEngine.eval("libVersion", scopeBAfter))
        assertEquals(2, requests.get())
    }

    @Test
    fun inFlightAliasDownloadDoesNotWriteStaleJsBackToSharedDiskCacheAfterRemove() {
        val requests = AtomicInteger(0)
        val firstStarted = CountDownLatch(1)
        val releaseFirst = CountDownLatch(1)
        val body = AtomicReference("var slowLib = 'old-from-flight';")
        val s = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server = s
        val uniquePath = "/lib-" + UUID.randomUUID().toString() + ".js"
        s.createContext(uniquePath) { ex ->
            val n = requests.incrementAndGet()
            val content = body.get()
            if (n == 1) {
                firstStarted.countDown()
                releaseFirst.await(10, TimeUnit.SECONDS)
            }
            val bytes = content.toByteArray(StandardCharsets.UTF_8)
            ex.sendResponseHeaders(200, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        s.start()
        val realUrl = "http://127.0.0.1:${s.address.port}$uniquePath"
        val libA = """{"lib":"$realUrl"}"""
        val libAlias = """{"otherKey":"$realUrl"}"""
        cleanupLibs += libA
        cleanupLibs += libAlias

        SharedJsScope.remove(libA)

        val future = pool.submit<String> {
            val scope = SharedJsScope.getScope(libAlias, null)!!
            RhinoScriptEngine.eval("slowLib", scope) as String
        }
        assertTrue(firstStarted.await(5, TimeUnit.SECONDS))
        SharedJsScope.remove(libA)
        body.set("var slowLib = 'fresh-v2';")
        releaseFirst.countDown()
        assertEquals("old-from-flight", future.get(15, TimeUnit.SECONDS))

        val scopeA = SharedJsScope.getScope(libA, null)!!
        assertEquals("fresh-v2", RhinoScriptEngine.eval("slowLib", scopeA))
    }

    @Test
    fun removeWithMalformedJsonDoesNotThrow() {
        val bad = "{ \"lib\": \"http://127.0.0.1/a.js\", " + UUID.randomUUID().toString()
        SharedJsScope.remove(bad)
        assertEquals(1, 1)
    }
}
