package io.legado.app.help.rhino

import com.script.ScriptBindings
import com.script.rhino.RhinoScriptEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE, application = io.legado.app.receiver.NetworkReceiverTestApp::class)
class RhinoJsonEagerInitTest {

    @Test
    fun sharedScopeSupportsConcurrentJsonParseAndStringify() {
        val scope = RhinoScriptEngine.getRuntimeScope(ScriptBindings())
        RhinoScriptEngine.eval("var __initJsonCheck = JSON.stringify({ok: 1});", scope)
        assertEquals("{\"ok\":1}", RhinoScriptEngine.eval("__initJsonCheck", scope)?.toString())

        val threads = 6
        val pool = Executors.newFixedThreadPool(threads)
        val latch = CountDownLatch(threads)
        val failures = java.util.Collections.synchronizedList(mutableListOf<Throwable>())
        repeat(threads) { idx ->
            pool.submit {
                try {
                    repeat(50) { i ->
                        val out = RhinoScriptEngine.eval(
                            "JSON.stringify(JSON.parse('{\"thread\":$idx,\"i\":$i}'))",
                            scope,
                        )?.toString()
                        if (out == null || !out.contains("\"i\":$i")) {
                            throw AssertionError("unexpected json output $out")
                        }
                    }
                } catch (t: Throwable) {
                    failures.add(t)
                } finally {
                    latch.countDown()
                }
            }
        }
        assertTrue("并发任务应在超时内结束", latch.await(15, TimeUnit.SECONDS))
        pool.shutdownNow()
        assertTrue("并发 JSON 解析/序列化不应有异常: $failures", failures.isEmpty())
    }
}
