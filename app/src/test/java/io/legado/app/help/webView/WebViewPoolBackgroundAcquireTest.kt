package io.legado.app.help.webView

import android.app.Activity
import android.content.MutableContextWrapper
import io.legado.app.ui.rss.read.VisibleWebView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import splitties.init.appCtx
import java.util.Stack

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE, application = io.legado.app.receiver.NetworkReceiverTestApp::class)
class WebViewPoolBackgroundAcquireTest {

    @Suppress("UNCHECKED_CAST")
    @Test
    fun backgroundAcquireSkipsPreviouslyAttachedInstances() {
        val idleField = WebViewPool::class.java.getDeclaredField("idlePool").apply { isAccessible = true }
        val idle = idleField.get(WebViewPool) as Stack<PooledWebView>

        val activityController = Robolectric.buildActivity(Activity::class.java).setup()
        val activity = activityController.get()
        val attachedWv = VisibleWebView(MutableContextWrapper(appCtx), null)
        activity.setContentView(attachedWv)
        assertTrue("挂到 Activity 后 hasBeenAttachedToWindow 应为 true", attachedWv.hasBeenAttachedToWindow)

        val suffix = System.nanoTime().toString()
        val attachedPooled = PooledWebView(attachedWv, "attached-$suffix").also { it.isInUse = false }
        val freshWv = VisibleWebView(MutableContextWrapper(appCtx), null)
        assertFalse(freshWv.hasBeenAttachedToWindow)
        val freshPooled = PooledWebView(freshWv, "fresh-$suffix").also { it.isInUse = false }

        // 把两者放入闲置池（attached 放在栈顶，旧逻辑 pop() 会先拿到它）
        synchronized(WebViewPool) {
            idle.push(freshPooled)
            idle.push(attachedPooled)
        }

        try {
            val picked = WebViewPool.acquire(appCtx, forBackground = true)
            assertEquals("后台任务应跳过曾挂到窗口的实例，选未挂载过的实例", freshPooled.id, picked.id)

            // 前台 acquire 仍可复用剩余闲置实例
            val foregroundPicked = WebViewPool.acquire(appCtx, forBackground = false)
            assertEquals(attachedPooled.id, foregroundPicked.id)
        } finally {
            synchronized(WebViewPool) {
                idle.remove(attachedPooled)
                idle.remove(freshPooled)
                val inUseField = WebViewPool::class.java.getDeclaredField("inUsePool").apply { isAccessible = true }
                (inUseField.get(WebViewPool) as MutableMap<*, *>).remove(freshPooled.id)
                (inUseField.get(WebViewPool) as MutableMap<*, *>).remove(attachedPooled.id)
            }
            activity.setContentView(android.widget.FrameLayout(appCtx))
            activityController.destroy()
        }
    }
}
