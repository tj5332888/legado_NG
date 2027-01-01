package io.legado.app.help.book

import io.legado.app.ui.design.theme.InterfaceFontTestApplication
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.Callable
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = InterfaceFontTestApplication::class)
class ContentProcessorCacheConcurrencyTest {

    @Test
    fun concatenationKeyCollisionDoesNotShareInstanceBetweenDifferentBooks() {
        val p1 = ContentProcessor.get("ab", "c")
        val p2 = ContentProcessor.get("a", "bc")
        assertNotSame("拼接相同的两个不同 (书名, 书源) 必须是独立实例", p1, p2)
        assertSame("同一名称与书源再次 get 应复用同一缓存实例", p1, ContentProcessor.get("ab", "c"))
        assertSame(p2, ContentProcessor.get("a", "bc"))
    }

    @Test
    fun concurrentGetAndUpReplaceRulesDoesNotThrowOrDuplicateLiveInstances() {
        val errors = ConcurrentLinkedQueue<Throwable>()
        val pool = Executors.newFixedThreadPool(10)
        val start = CountDownLatch(1)
        try {
            val futures = (0 until 8).map { threadIdx ->
                pool.submit(Callable<Boolean> {
                    start.await(5, TimeUnit.SECONDS)
                    repeat(80) { iter ->
                        val name = "并发书-${iter % 30}"
                        val origin = "源-${iter % 5}"
                        val a = ContentProcessor.get(name, origin)
                        val b = ContentProcessor.get(name, origin)
                        if (a !== b) errors.add(IllegalStateException("同 key 两次 get 返回了不同实例: $name/$origin"))
                    }
                    true
                })
            }
            val refreshFutures = (0 until 2).map {
                pool.submit(Callable<Boolean> {
                    start.await(5, TimeUnit.SECONDS)
                    repeat(40) { ContentProcessor.upReplaceRules() }
                    true
                })
            }
            start.countDown()
            (futures + refreshFutures).forEach { it.get(60, TimeUnit.SECONDS) }
            assertTrue("并发读写出现异常: $errors", errors.isEmpty())
        } finally {
            pool.shutdownNow()
        }
    }
}
