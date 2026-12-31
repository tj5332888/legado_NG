package io.legado.app.service

import com.script.ScriptException
import io.legado.app.exception.NoStackTraceException
import kotlinx.coroutines.TimeoutCancellationException
import org.htmlunit.corejs.javascript.WrappedException

/**
 * Rhino 会把 JS 里抛出的 Java 异常再包一层 [WrappedException]
 * （引擎的 [ScriptException] 还会以它为 cause 再包一层）。
 * 只还原明确的业务信号（无堆栈业务异常、超时），避免普通 JS 运行错误
 * 或网络异常被改判；否则校验中抛出的 [NoStackTraceException]
 * （已携带具体失效分组）会被误标成「js失效」，超时同样会被误标。
 */
internal fun Throwable.unwrapRhino(): Throwable {
    if (this !is WrappedException && this !is ScriptException) return this
    val wrapped = when (this) {
        is WrappedException -> this
        is ScriptException -> cause as? WrappedException
        else -> null
    } ?: return this
    val inner = wrapped.wrappedException
    return if (inner is NoStackTraceException || inner is TimeoutCancellationException) inner else this
}

/**
 * 单个书源校验失败后的分组判定。`null` 表示不额外标记分组
 * （[NoStackTraceException] 已携带具体失效分组）。
 */
internal fun checkFailureGroup(error: Throwable): String? = when (val cause = error.unwrapRhino()) {
    is TimeoutCancellationException -> "校验超时"
    is ScriptException, is WrappedException -> "js失效"
    !is NoStackTraceException -> "网站失效"
    else -> null
}
