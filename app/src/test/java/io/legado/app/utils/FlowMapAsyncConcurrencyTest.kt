package io.legado.app.utils

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

/** 纯 JVM 测试：验证 mapAsync 系列的并发上限、permit 即时释放与结果保序 */
class FlowMapAsyncConcurrencyTest {

    @Test
    fun slowFirstItemDoesNotHoldCompletedSiblingsPermitsAndResultsStayOrdered() = runBlocking {
        // 3 个并发槽：item 0 挂起等待后续批次任务先完成；若 permit 不在任务完成时释放，
        // 初始批次只有 3 个 permit，item 4 永远无法启动，测试将在 withTimeout 处超时失败。
        val laterBatchCompleted = CompletableDeferred<Unit>()
        val completedCount = AtomicInteger(0)
        val activeCount = AtomicInteger(0)
        val maxActive = AtomicInteger(0)

        val flow = (0 until 8).asFlow().mapAsync(3) { item ->
            activeCount.incrementAndGet()
            val curMax = maxActive.getAndUpdate { prev -> maxOf(prev, activeCount.get()) }
            try {
                if (item == 0) {
                    laterBatchCompleted.await()
                } else {
                    delay(20)
                    val done = completedCount.incrementAndGet()
                    // 第 4 个非 0 任务完成 => 说明第 2 批次任务已经在 item 0 未完成前启动了
                    if (done >= 4) laterBatchCompleted.complete(Unit)
                }
                item * 10
            } finally {
                activeCount.decrementAndGet()
            }
        }

        val results = withTimeout(3000) { flow.toList() }
        assertEquals(listOf(0, 10, 20, 30, 40, 50, 60, 70), results)
        assertTrue("最大并发数不应超过 3，实际 ${maxActive.get()}", maxActive.get() <= 3)
    }

    @Test
    fun mapAsyncIndexedPreservesInputOrderAndCorrectIndices() = runBlocking {
        val out = withTimeout(3000) {
            listOf("a", "b", "c", "d", "e").asFlow().mapAsyncIndexed(4) { index, value ->
                delay((5 - index) * 20L)
                "$index:$value"
            }.toList()
        }
        assertEquals(listOf("0:a", "1:b", "2:c", "3:d", "4:e"), out)
    }

    @Test
    fun onEachAsyncAndIndexedDoNotDeadlockOnZeroConcurrencyOrSlowHead() = runBlocking {
        // concurrency=0 安全退化为串行，不会 Semaphore(0) 永久挂起
        val serial = withTimeout(2000) {
            (1..4).asFlow().onEachAsync(0) { it }.toList()
        }
        assertEquals(listOf(1, 2, 3, 4), serial)

        val seen = mutableListOf<String>()
        val result = withTimeout(3000) {
            (0 until 6).asFlow().onEachAsyncIndexed(2) { index, value ->
                if (index == 0) delay(150) else delay(10)
                seen.add("$index:$value")
            }.toList()
        }
        assertEquals(listOf(0, 1, 2, 3, 4, 5), result)
        assertEquals(6, seen.size)
    }
}
