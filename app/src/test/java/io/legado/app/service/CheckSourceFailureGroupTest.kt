package io.legado.app.service

import com.script.ScriptException
import io.legado.app.exception.NoStackTraceException
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.TimeoutCancellationException
import org.htmlunit.corejs.javascript.WrappedException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class CheckSourceFailureGroupTest {

    @Test
    fun timeoutMapsToItsOwnGroup() {
        assertEquals("校验超时", checkFailureGroup(realTimeoutCancellation()))
    }

    @Test
    fun plainJsErrorsAndSiteFailuresKeepTheirGroups() {
        assertEquals("js失效", checkFailureGroup(WrappedException(IllegalStateException("boom"))))
        assertEquals("js失效", checkFailureGroup(scriptExceptionWithWrapped(IllegalStateException("boom"))))
        assertEquals("网站失效", checkFailureGroup(IllegalStateException("boom")))
    }

    @Test
    fun noStackTraceFailuresCarryTheirOwnGroupAfterUnwrapping() {
        assertNull(checkFailureGroup(NoStackTraceException("search invalid")))
        assertNull(
            checkFailureGroup(WrappedException(NoStackTraceException("search invalid")))
        )
        assertNull(
            checkFailureGroup(scriptExceptionWithWrapped(NoStackTraceException("search invalid")))
        )
    }

    @Test
    fun timeoutsInsideJsUnwrapToTheTimeoutGroup() {
        val cause = realTimeoutCancellation()
        assertEquals(
            "校验超时",
            checkFailureGroup(scriptExceptionWithWrapped(cause)),
        )
        assertEquals(
            "校验超时",
            checkFailureGroup(WrappedException(cause)),
        )
    }

    @Test
    fun unwrapOnlyRewritesWrappedBusinessSignals() {
        val business = NoStackTraceException("search invalid")
        assertSame(business, WrappedException(business).unwrapRhino())
        assertSame(business, scriptExceptionWithWrapped(business).unwrapRhino())

        val plain = IllegalStateException("boom")
        assertSame(plain, plain.unwrapRhino())
        val wrapped = WrappedException(plain)
        assertSame(wrapped, wrapped.unwrapRhino())
    }

    @Test
    fun unwrappedBusinessSignalsGiveCleanMessages() {
        val business = NoStackTraceException("校验时跳过")
        val error = scriptExceptionWithWrapped(business)
        assertEquals("校验时跳过", error.unwrapRhino().localizedMessage)
    }

    private fun scriptExceptionWithWrapped(cause: Throwable): ScriptException {
        val scriptException = ScriptException("Wrapped " + cause.toString(), "<script-1>", 3)
        scriptException.initCause(WrappedException(cause))
        return scriptException
    }

    /** kotlinx 的 TimeoutCancellationException 构造器 internal，用真实 withTimeout 生成。 */
    private fun realTimeoutCancellation(): TimeoutCancellationException {
        val error = runCatching {
            runBlocking { withTimeout(1) { delay(200) } }
        }.exceptionOrNull()
        return error as? TimeoutCancellationException
            ?: error("expected TimeoutCancellationException, got $error")
    }
}
