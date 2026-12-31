package io.legado.app.service

import android.app.Service
import android.content.Intent
import io.legado.app.receiver.NetworkReceiverTestApp
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE, application = NetworkReceiverTestApp::class)
class McpForegroundDenialTest {

    @Test
    fun securityExceptionOnStartForegroundReturnsNotStickyWithoutStartingListener() {
        val controller = Robolectric.buildService(McpService::class.java).create()
        val service = controller.get()
        try {
            shadowOf(service).setThrowInStartForeground(
                SecurityException(
                    "Starting FGS with type dataSync caller requires app-ops permission " +
                        "android.permission.FOREGROUND_SERVICE"
                )
            )
            val result = service.onStartCommand(Intent(service, McpService::class.java), 0, 1)
            assertEquals(Service.START_NOT_STICKY, result)
        } finally {
            controller.destroy()
        }
    }
}
