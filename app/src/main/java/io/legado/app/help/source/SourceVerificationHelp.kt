package io.legado.app.help.source

import io.legado.app.constant.AppLog
import io.legado.app.data.entities.BaseSource
import io.legado.app.exception.NoStackTraceException
import io.legado.app.help.CacheManager
import io.legado.app.help.IntentData
import io.legado.app.ui.association.VerificationCodeActivity
import io.legado.app.ui.browser.WebViewActivity
import io.legado.app.utils.isMainThread
import io.legado.app.utils.startActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import splitties.init.appCtx
import java.util.concurrent.locks.LockSupport
import kotlin.time.Duration.Companion.minutes

/**
 * 源验证
 */
object SourceVerificationHelp {

    private val waitTime = 1.minutes.inWholeNanoseconds

    private fun getVerificationResultKey(source: BaseSource) =
        getVerificationResultKey(source.getKey())

    private fun getVerificationResultKey(sourceKey: String) = "${sourceKey}_verificationResult"

    /**
     * 获取书源验证结果
     * 图片验证码 防爬 滑动验证码 点击字符 等等
     */
    private val activeVerificationJobs = java.util.Collections.synchronizedSet(mutableSetOf<Job>())

    /**
     * 指定任务或其子任务是否正在等待人工验证。
     * 预加载触发验证页时阅读页会失焦，此时取消预下载不应误杀正在等待验证的任务。
     */
    internal fun isAwaitingVerification(request: Job): Boolean =
        synchronized(activeVerificationJobs) {
            activeVerificationJobs.any { attemptJob -> request.containsJob(attemptJob) }
        }

    private fun Job.containsJob(target: Job): Boolean =
        this === target || children.any { it.containsJob(target) }

    @Synchronized
    fun getVerificationResult(
        source: BaseSource?,
        url: String,
        title: String,
        useBrowser: Boolean,
        refetchAfterSuccess: Boolean = true,
        html: String? = null,
        job: Job? = com.script.rhino.rhinoContextOrNull?.coroutineContext?.get(Job),
    ): Pair<String, String> {
        source
            ?: throw NoStackTraceException("getVerificationResult parameter source cannot be null")
        require(url.length < 64 * 1024) { "getVerificationResult parameter url too long" }
        check(!isMainThread) { "getVerificationResult must be called on a background thread" }

        clearResult(source.getKey())
        if (job != null) activeVerificationJobs.add(job)
        try {
            if (!useBrowser) {
                startVerificationCode(source, url, Thread.currentThread())
            } else {
                startBrowser(source, url, title, true, refetchAfterSuccess, html)
            }

            var waitUserInput = false
            while (getResult(source.getKey()) == null) {
                if (job != null && !job.isActive) {
                    throw CancellationException("验证等待协程已取消")
                }
                if (!waitUserInput && html == null) {
                    AppLog.putDebug("等待返回验证结果...")
                    waitUserInput = true
                }
                // 分段休眠以便协程取消后最多 1 秒内退出，同时保留结果到达时的 unpark 立即唤醒。
                LockSupport.parkNanos(this, minOf(waitTime, 1_000_000_000L))
            }
            val result = getResult(source.getKey()) ?: throw NoStackTraceException("验证结果为空")
            clearResult(source.getKey())
            if (result.second.isEmpty()) throw NoStackTraceException("验证结果为空")
            return result
        } finally {
            if (job != null) activeVerificationJobs.remove(job)
        }
    }

    fun startVerificationCode(source: BaseSource, imageUrl: String) {
        startVerificationCode(source, imageUrl, null)
    }

    private fun startVerificationCode(
        source: BaseSource,
        imageUrl: String,
        waitingThread: Thread?,
    ) {
        appCtx.startActivity<VerificationCodeActivity> {
            putExtra("imageUrl", imageUrl)
            putExtra("sourceOrigin", source.getKey())
            putExtra("sourceName", source.getTag())
            putExtra("sourceType", source.getSourceType())
            waitingThread?.let {
                IntentData.put(getVerificationResultKey(source), it)
            }
        }
    }

    /**
     * 启动内置浏览器
     * @param saveResult 保存网页源代码到数据库
     */
    fun startBrowser(
        source: BaseSource?,
        url: String,
        title: String,
        saveResult: Boolean? = false,
        refetchAfterSuccess: Boolean? = true,
        html: String? = null
    ) {
        source ?: throw NoStackTraceException("startBrowser parameter source cannot be null")
        require(url.length < 64 * 1024) { "startBrowser parameter url too long" }
        appCtx.startActivity<WebViewActivity> {
            putExtra("title", title)
            putExtra("url", url)
            putExtra("sourceOrigin", source.getKey())
            putExtra("sourceName", source.getTag())
            putExtra("sourceType", source.getSourceType())
            putExtra("sourceVerificationEnable", saveResult)
            putExtra("refetchAfterSuccess", refetchAfterSuccess)
            putExtra("html", html)
            IntentData.put(getVerificationResultKey(source), Thread.currentThread())
        }
    }


    fun checkResult(sourceKey: String) {
        getResult(sourceKey) ?: setResult(sourceKey, "")
        val thread = IntentData.get<Thread>(getVerificationResultKey(sourceKey))
        LockSupport.unpark(thread)
    }

    fun setResult(sourceKey: String, result: String, url: String = "") {
        CacheManager.putMemory(getVerificationResultKey(sourceKey), (url to result))
    }

    fun getResult(sourceKey: String): Pair<String, String>? {
        val pair = CacheManager.getFromMemory(getVerificationResultKey(sourceKey)) as? Pair<*, *>
            ?: return null
        if (pair.first is String && pair.second is  String) {
            return pair.first as String to pair.second as String
        }
        return null
    }

    fun clearResult(sourceKey: String) {
        // setResult/getResult 均只使用内存缓存，清理也只清内存，
        // 避免在等待验证的工作线程上同步触发 Room 数据库与磁盘删除。
        CacheManager.deleteMemory(getVerificationResultKey(sourceKey))
    }
}
