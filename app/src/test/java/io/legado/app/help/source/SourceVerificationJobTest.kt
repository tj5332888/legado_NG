package io.legado.app.help.source

import io.legado.app.data.entities.BookSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import java.util.concurrent.locks.LockSupport

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE, application = io.legado.app.receiver.NetworkReceiverTestApp::class)
class SourceVerificationJobTest {

    private fun errText(t: Throwable?) = if (t == null) "null" else t.stackTraceToString().take(600)

    private fun waitUntil(timeoutMs: Long = 3000, cond: () -> Boolean): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (cond()) return true
            Thread.sleep(30)
        }
        return cond()
    }

    @Test
    fun parentPreloadJobRecognizesAwaitingChildVerificationAndCleansUpAfterResult() {
        val source = BookSource().apply { bookSourceUrl = "https://verify-test.example.com" }
        val parentJob = Job()
        val childJob = Job(parentJob)
        val latch = CountDownLatch(1)
        val errorRef = AtomicReference<Throwable?>(null)

        val worker = Thread {
            try {
                SourceVerificationHelp.getVerificationResult(
                    source = source,
                    url = "https://verify-test.example.com/captcha",
                    title = "验证",
                    useBrowser = false,
                    job = childJob,
                )
            } catch (e: Throwable) {
                errorRef.set(e)
            } finally {
                latch.countDown()
            }
        }
        worker.isDaemon = true
        worker.start()

        assertTrue(
            "子任务应登记为正在等待验证（worker异常: ${errText(errorRef.get())}）",
            waitUntil { SourceVerificationHelp.isAwaitingVerification(childJob) },
        )
        assertTrue("父级预下载任务应识别出其后代在等验证", SourceVerificationHelp.isAwaitingVerification(parentJob))
        assertFalse(SourceVerificationHelp.isAwaitingVerification(Job()))

        SourceVerificationHelp.setResult(source.getKey(), "passed-html", "https://verify-test.example.com")
        val thread = io.legado.app.help.IntentData.get<Thread>("${source.getKey()}_verificationResult")
        if (thread != null) LockSupport.unpark(thread)

        assertTrue("完成后 worker 应在 3 秒内退出（错误: ${errText(errorRef.get())}）", latch.await(3, TimeUnit.SECONDS))
        worker.join(500)
        assertFalse("函数返回后必须清除等待登记", SourceVerificationHelp.isAwaitingVerification(childJob))
    }

    @Test
    fun cancellingAwaitingJobStopsParkedThreadPromptly() {
        val source = BookSource().apply { bookSourceUrl = "https://verify-cancel.example.com" }
        val job = Job()
        val latch = CountDownLatch(1)
        val errorRef = AtomicReference<Throwable?>(null)

        val worker = Thread {
            try {
                SourceVerificationHelp.getVerificationResult(
                    source = source,
                    url = "https://verify-cancel.example.com/captcha",
                    title = "验证",
                    useBrowser = false,
                    job = job,
                )
            } catch (e: Throwable) {
                errorRef.set(e)
            } finally {
                latch.countDown()
            }
        }
        worker.isDaemon = true
        worker.start()
        assertTrue("应已进入等待登记（worker异常: ${errText(errorRef.get())}）", waitUntil { SourceVerificationHelp.isAwaitingVerification(job) })

        job.cancel()
        assertTrue("取消协程后应在 2.5 秒内退出，错误=${errText(errorRef.get())}", latch.await(2500, TimeUnit.MILLISECONDS))
        assertTrue("实际抛出: ${errText(errorRef.get())}", errorRef.get() is CancellationException)
        assertFalse(SourceVerificationHelp.isAwaitingVerification(job))
    }
}
