package io.legado.app.lib.permission

import android.os.Looper
import io.legado.app.ui.design.theme.InterfaceFontTestApplication
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = InterfaceFontTestApplication::class)
class RequestManagerOrderTest {

    private fun resetManager() {
        val cls = RequestManager::class.java
        val rf = cls.getDeclaredField("request")
        rf.isAccessible = true
        rf.set(RequestManager, null)
        val qf = cls.getDeclaredField("requests")
        qf.isAccessible = true
        (qf.get(RequestManager) as? MutableCollection<Any>)?.clear()
        RequestPlugins.setOnRequestPermissionsCallback(Request())
        RequestPlugins.setOnPermissionsResultCallback(RequestManager)
    }

    @Before
    fun setUp() = resetManager()

    @After
    fun tearDown() = resetManager()

    private fun makePendingRequest(): Request =
        Request().apply {
            addPermissions(Permissions.SYSTEM_ALERT_WINDOW)
            setRationale("permission test rationale")
        }

    @Test
    fun activeRequestOlderThanFiveSecondsIsNotPreemptedAndQueueIsFifo() {
        val a = makePendingRequest()
        val b = makePendingRequest()
        val c = makePendingRequest()

        RequestManager.pushRequest(a)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("a 应立即成为当前在途请求", a, RequestPlugins.sRequestCallback)

        // b、c 在 a 弹窗未结束时进入队列；并把 a 的 requestTime 设为 10 秒前（模拟用户看弹窗超过 5 秒）
        val timeField = Request::class.java.getDeclaredField("requestTime")
        timeField.isAccessible = true
        timeField.setLong(a, System.currentTimeMillis() - 10_000L)

        RequestManager.pushRequest(b)
        RequestManager.pushRequest(c)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("在途请求 a 超过 5 秒仍未完成时不应被后续入队请求抢占", a, RequestPlugins.sRequestCallback)

        // a 完成（走权限结果回调）后应按 FIFO 先进先出依次启动 b 再启动 c，而不是 Stack 后进先出先弹 c
        RequestManager.onPermissionsGranted()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("队列应按先进先出顺序先启动 b", b, RequestPlugins.sRequestCallback)

        RequestManager.onPermissionsGranted()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("b 完成后应轮到 c", c, RequestPlugins.sRequestCallback)
    }

    @Test
    fun alreadyGrantedRequestCompletesImmediatelyGuard() {
        var grantedCount = 0
        val grantedReq = Request().apply {
            setRationale("r")
            setOnGrantedCallback(object : OnPermissionsGrantedCallback { override fun onPermissionsGranted() { grantedCount++ } })
        }
        grantedReq.start()
        assertEquals(1, grantedCount)
    }
}
