package io.legado.app.help.rhino

import com.script.rhino.RhinoContext
import com.script.rhino.enterRhinoContext
import org.htmlunit.corejs.javascript.Context
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class EnterRhinoContextTest {

    @Test
    fun enterRhinoContextWorksFromBareThreadAndLeavesNoContextBoundAfterExit() {
        val pool = Executors.newSingleThreadExecutor()
        try {
            val future = pool.submit<Boolean> {
                assertNull("新线程起初不应有绑定的 Context", Context.getCurrentContext())
                val cx = enterRhinoContext()
                val ok = cx is RhinoContext && Context.getCurrentContext() === cx
                Context.exit()
                ok && Context.getCurrentContext() == null
            }
            assertTrue(future.get(5, TimeUnit.SECONDS))
        } finally {
            pool.shutdownNow()
        }
    }
}
