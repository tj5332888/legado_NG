package io.legado.app.utils

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.util.concurrent.atomic.AtomicBoolean

class WithTimeoutAsyncTest {

    @Before
    fun setUp() {
        // 让 Coroutine 类默认的 MainScope/Dispatchers.Main 指向真实后台线程池，测试不依赖 Android Handler 时钟
        Dispatchers.setMain(Dispatchers.Default)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun blockExceptionPropagatesToCallerInsteadOfHanging() = runBlocking(Dispatchers.Default) {
        try {
            withTimeout(3000L) {
                withTimeoutAsync(8000L) {
                    throw IllegalStateException("boom-from-block")
                }
            }
            fail("应当抛出 block 内的 IllegalStateException")
        } catch (e: IllegalStateException) {
            assertEquals("boom-from-block", e.message)
        }
    }

    @Test
    fun timeoutCancelsBlockBodyCooperatively() = runBlocking(Dispatchers.Default) {
        val blockCancelled = AtomicBoolean(false)
        val start = System.currentTimeMillis()
        try {
            withTimeout(3000L) {
                withTimeoutAsync(150L) {
                    try {
                        awaitCancellation()
                    } finally {
                        blockCancelled.set(true)
                    }
                }
            }
            fail("超时应当抛 TimeoutCancellationException")
        } catch (e: TimeoutCancellationException) {
            // expected custom timeout exception
        }
        val elapsed = System.currentTimeMillis() - start
        assertTrue("超时应在预算附近及时返回（实际 ${elapsed}ms）", elapsed < 2500L)
        var waited = 0
        while (!blockCancelled.get() && waited < 800) {
            delay(20)
            waited += 20
        }
        assertTrue("超时后正在运行的 block 协程必须被取消并执行 finally，不能后台继续空跑", blockCancelled.get())
    }

    @Test
    fun callerCancellationCancelsRunningBlock() = runBlocking(Dispatchers.Default) {
        val started = AtomicBoolean(false)
        val blockCancelled = AtomicBoolean(false)
        val outer = launch {
            withTimeoutAsync(60_000L) {
                started.set(true)
                try {
                    awaitCancellation()
                } finally {
                    blockCancelled.set(true)
                }
            }
        }
        var waited = 0
        while (!started.get() && waited < 1000) { delay(10); waited += 10 }
        assertTrue(started.get())
        outer.cancel()
        withTimeout(2000L) { outer.join() }
        var w2 = 0
        while (!blockCancelled.get() && w2 < 800) { delay(20); w2 += 20 }
        assertTrue("调用方取消外层协程时必须级联取消内部 block 协程，不能留下孤儿协程", blockCancelled.get())
    }

    @Test
    fun normalValueAndTimeoutOrNullStillBehave() = runBlocking(Dispatchers.Default) {
        withTimeout(3000L) {
            assertEquals(42, withTimeoutAsync(2000L) { 42 })
            val r = withTimeoutOrNullAsync(100L) {
                delay(1500L)
                "too-late"
            }
            assertNull(r)
        }
    }
}
