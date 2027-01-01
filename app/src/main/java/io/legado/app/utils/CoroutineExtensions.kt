package io.legado.app.utils

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class TimeoutCancellationException(msg: String) : CancellationException(msg)

/**
 * 带超时执行 suspend block，超时抛本模块自定义的 [TimeoutCancellationException]。
 * - 超时同时取消正在运行的 block 协程（block 内 delay/IO 等可取消挂起点立即响应取消）；
 * - block 自身抛出的异常原样传递给调用方，不再被 Coroutine.async 吞掉导致调用协程永久挂起；
 * - 外层调用方取消时同步取消 block 协程，不留后台孤儿协程。
 */
suspend fun <T> withTimeoutAsync(delayMillis: Long, block: suspend CoroutineScope.() -> T): T {
    val callerContext = currentCoroutineContext()
    return suspendCancellableCoroutine { cout ->
        val rootJob = SupervisorJob(callerContext[Job])
        val scope = CoroutineScope(callerContext.minusKey(Job) + rootJob)
        val blockDeferred = scope.async { block() }
        val timerJob = scope.launch {
            delay(delayMillis)
            if (blockDeferred.isActive && cout.isActive) {
                val timeout = TimeoutCancellationException("Timed out waiting for $delayMillis ms")
                // 先完成调用方超时投递，再取消 block 执行协程，避免完成回调重入抢先改变结果类型
                cout.resumeWithException(timeout)
                blockDeferred.cancel(timeout)
            }
        }
        blockDeferred.invokeOnCompletion { cause ->
            timerJob.cancel()
            if (cout.isActive) {
                if (cause == null) {
                    cout.resume(blockDeferred.getCompleted())
                } else {
                    cout.resumeWithException(cause)
                }
            }
            rootJob.cancel()
        }
        cout.invokeOnCancellation {
            // 调用方取消（如 diffJob 被取消）时同步取消 block 协程与计时器，杜绝孤儿任务
            rootJob.cancel()
        }
    }
}

suspend fun <T> withTimeoutOrNullAsync(delayMillis: Long, block: suspend CoroutineScope.() -> T): T? {
    return try {
        withTimeoutAsync(delayMillis, block)
    } catch (e: TimeoutCancellationException) {
        null
    } catch (e: CancellationException) {
        // 非自身超时的取消必须继续向上传递，不能在调用方已取消时吞成 null 继续执行
        throw e
    }
}
