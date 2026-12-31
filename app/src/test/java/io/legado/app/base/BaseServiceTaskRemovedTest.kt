package io.legado.app.base

import android.app.Service
import android.content.Intent
import io.legado.app.receiver.NetworkReceiverTestApp
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE, application = NetworkReceiverTestApp::class)
class BaseServiceTaskRemovedTest {

    class DefaultStopService : BaseService() {
        override fun startForegroundNotification() {}
    }

    class KeepAliveService : BaseService() {
        override val stopOnTaskRemoved: Boolean get() = false
        override fun startForegroundNotification() {}
    }

    @Test
    fun defaultServiceStopsOnTaskRemoved() {
        val controller = Robolectric.buildService(DefaultStopService::class.java).create()
        try {
            val service = controller.get()
            val shadow = shadowOf(service)
            service.onTaskRemoved(Intent(service, DefaultStopService::class.java))
            assertTrue(shadow.isStoppedBySelf)
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun keepAliveServiceDoesNotStopOnTaskRemoved() {
        val controller = Robolectric.buildService(KeepAliveService::class.java).create()
        try {
            val service = controller.get()
            val shadow = shadowOf(service)
            service.onTaskRemoved(Intent(service, KeepAliveService::class.java))
            assertFalse(shadow.isStoppedBySelf)
        } finally {
            controller.destroy()
        }
    }
}
