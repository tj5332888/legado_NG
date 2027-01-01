package io.legado.app.help.http

import io.legado.app.data.entities.BookSource
import io.legado.app.model.Debug
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class NetworkLogAndDebugConcurrencyTest {

    @Test
    fun entrySummaryAndDetailAreThreadSafeUnderHeavyConcurrentReads() {
        val baseTime = 1704067200000L // 固定 epoch 毫秒
        val entries = (0 until 200).map { i ->
            NetworkLog.Entry(
                id = i.toLong(), time = baseTime + i * 1234567L, source = "测试源$i",
                type = "OkHttp", method = "GET", url = "https://example.com/book/$i",
                statusCode = 200, tookMs = i.toLong(), requestHeaders = null,
                requestBody = null, responseHeaders = null, responseBody = null, error = null
            )
        }
        val expectedPrefix = entries.map { "[" + SimpleDateFormat("HH:mm:ss.SSS", Locale.ROOT).format(Date(it.time)) + "]" }

        val threads = 16
        val iterations = 15000
        val pool = Executors.newFixedThreadPool(threads) { r -> Thread(r).apply { isDaemon = true } }
        val barrier = CyclicBarrier(threads)
        val errors = ConcurrentLinkedQueue<Throwable>()
        try {
            val futures = (0 until threads).map {
                pool.submit {
                    barrier.await(10, TimeUnit.SECONDS)
                    for (k in 0 until iterations) {
                        val idx = (k + it * 37) % entries.size
                        val e = entries[idx]
                        try {
                            val s = e.summary
                            if (!s.startsWith(expectedPrefix[idx])) {
                                throw AssertionError("并发时间戳串值: expected prefix=${expectedPrefix[idx]} actual=$s")
                            }
                            val d = e.detail
                            if (!d.startsWith(expectedPrefix[idx])) {
                                throw AssertionError("并发 detail 时间戳不一致: $d")
                            }
                        } catch (t: Throwable) {
                            errors.add(t)
                            throw t
                        }
                    }
                }
            }
            futures.forEach { it.get(60, TimeUnit.SECONDS) }
        } finally {
            pool.shutdownNow()
        }
        assertTrue("并发格式化发现错误: ${errors.firstOrNull()}", errors.isEmpty())
    }

    @Test
    fun debugCheckingMethodsAreSafeUnderParallelCheckSourceThreads() {
        Debug.isChecking = true
        try {
            val threads = 16
            val perThread = 400
            val pool = Executors.newFixedThreadPool(threads) { r -> Thread(r).apply { isDaemon = true } }
            val barrier = CyclicBarrier(threads)
            try {
                val futures = (0 until threads).map { tIdx ->
                    pool.submit {
                        barrier.await(10, TimeUnit.SECONDS)
                        for (i in 0 until perThread) {
                            val sourceUrl = "https://source_${tIdx}_${i}.example.com"
                            val source = BookSource(bookSourceUrl = sourceUrl, bookSourceName = "源$tIdx-$i")
                            Debug.startChecking(source)
                            Debug.log(sourceUrl, "校验消息", true)
                            Debug.updateFinalMessage(sourceUrl, "校验成功")
                        }
                    }
                }
                futures.forEach { it.get(40, TimeUnit.SECONDS) }
            } finally {
                pool.shutdownNow()
            }
        } finally {
            Debug.isChecking = false
        }
    }
}
