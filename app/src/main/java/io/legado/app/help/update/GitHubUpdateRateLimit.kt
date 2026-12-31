package io.legado.app.help.update

import okhttp3.Headers

/** GitHub 更新接口的限流提示；minutes 为 null 表示服务端没有给出可信等待时长。 */
internal data class UpdateRateLimit(val minutes: Long?)

/**
 * 区分「确实被限流」与普通 403：
 * - 只有 403/429 才可能是限流，普通 403 没有剩余额度/重试提示时返回 null（按访问被拒绝处理）。
 * - X-RateLimit-Remaining=0 时用 X-RateLimit-Reset 与服务器 Date 计算等待时间；
 * - Retry-After 支持秒数和 HTTP 日期，多个提示同时存在时取更长的等待；
 * - 服务器时钟异常、过期/格式错误的提示不编造重试时间，但仍保留限流分类。
 */
internal fun gitHubUpdateRateLimit(
    code: Int,
    headers: Headers,
    nowSeconds: Long = System.currentTimeMillis() / 1000,
): UpdateRateLimit? {
    if (code != 403 && code != 429) return null
    val exhausted = headers["X-RateLimit-Remaining"] == "0"
    val now = headers.getDate("Date")?.time?.div(1000) ?: nowSeconds
    val retry = headers["Retry-After"]?.toLongOrNull()?.takeIf { it >= 0 }
        ?: headers.getDate("Retry-After")?.let { it.time / 1000 - now }
    if (code == 403 && !exhausted && retry == null) return null
    val reset = if (exhausted) headers["X-RateLimit-Reset"]?.toLongOrNull() else null
    val wait = maxOf(retry ?: 0L, reset?.minus(now) ?: 0L)
    // Ignore unusable clocks and malformed delays, while keeping the rate-limit notice.
    return UpdateRateLimit(wait.takeIf { it in 1L..86_400L }?.let { (it + 59) / 60 })
}
