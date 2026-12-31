package io.legado.app.model

import com.script.rhino.RhinoScriptEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE, application = io.legado.app.receiver.NetworkReceiverTestApp::class)
class SharedJsScopeConcurrencyTest {

    @Test
    fun concurrentFirstGetScopeReturnsSameInstanceWithSharedState() {
        val jsLib = """
            globalThis.__initCounter = (typeof globalThis.__initCounter === 'undefined' ? 1 : globalThis.__initCounter + 1);
            for (var i = 0; i < 50000; i++) { var dummy = i * 2; }
            function bumpCounter() { globalThis.__initCounter++; return globalThis.__initCounter; }
        """.trimIndent()
        val ns = "concurrency-test-" + UUID.randomUUID().toString()
        val pool = Executors.newFixedThreadPool(8)
        try {
            val start = CountDownLatch(1)
            val futures = (1..16).map {
                pool.submit(java.util.concurrent.Callable<com.script.ScriptBindings> {
                    start.await(5, TimeUnit.SECONDS)
                    SharedJsScope.getScope(jsLib, null, scopeNamespace = ns)!!
                })
            }
            start.countDown()
            val scopes = futures.map { it.get(15, TimeUnit.SECONDS) }
            for (s in scopes) assertSame("并发首次获取必须返回同一个 scope 实例", scopes.first(), s)
            assertEquals(1.0, (RhinoScriptEngine.eval("globalThis.__initCounter", scopes.first()) as Number).toDouble(), 0.0)
            assertEquals(2.0, (RhinoScriptEngine.eval("bumpCounter()", scopes.first()) as Number).toDouble(), 0.0)
            assertEquals(3.0, (RhinoScriptEngine.eval("bumpCounter()", scopes.first()) as Number).toDouble(), 0.0)
        } finally {
            pool.shutdownNow()
        }
    }

    @Test
    fun removeInvalidatesCachedScopeSoNextGetCreatesFreshOne() {
        val jsLib = "globalThis.__genVal = 41;"
        val ns = "remove-test-" + UUID.randomUUID().toString()
        try {
            val s1 = SharedJsScope.getScope(jsLib, null, scopeNamespace = ns)!!
            assertEquals(42.0, (RhinoScriptEngine.eval("globalThis.__genVal + 1", s1) as Number).toDouble(), 0.0)
            RhinoScriptEngine.eval("globalThis.__genVal = 999", s1)
            val cached = SharedJsScope.getScope(jsLib, null, scopeNamespace = ns)!!
            assertEquals(999.0, (RhinoScriptEngine.eval("globalThis.__genVal", cached) as Number).toDouble(), 0.0)

            SharedJsScope.remove(jsLib)
            val s2 = SharedJsScope.getScope(jsLib, null, scopeNamespace = ns)!!
            assertNotSame(s1, s2)
            assertEquals(41.0, (RhinoScriptEngine.eval("globalThis.__genVal", s2) as Number).toDouble(), 0.0)
        } finally {
            SharedJsScope.remove(jsLib)
        }
    }
}
