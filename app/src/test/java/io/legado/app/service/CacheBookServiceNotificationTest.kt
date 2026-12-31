package io.legado.app.service

import android.app.NotificationManager
import android.content.Intent
import io.legado.app.constant.IntentAction
import io.legado.app.constant.NotificationId
import io.legado.app.receiver.NetworkReceiverTestApp
import org.junit.Assert.assertEquals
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
class CacheBookServiceNotificationTest {

    @Test
    fun stopActionStopsForegroundAndRemovesNotificationOnDestroy() {
        val controller = Robolectric.buildService(CacheBookService::class.java).create()
        val service = controller.get()
        val shadowService = shadowOf(service)
        val nm = service.getSystemService(NotificationManager::class.java) as NotificationManager
        val shadowNm = shadowOf(nm)

        service.onStartCommand(
            Intent(service, CacheBookService::class.java).setAction(IntentAction.pause),
            0,
            1,
        )
        assertTrue(CacheBookService.isRun)
        assertFalse(shadowService.isForegroundStopped)
        assertTrue(shadowService.lastForegroundNotification != null)

        service.onStartCommand(
            Intent(service, CacheBookService::class.java).setAction(IntentAction.stop),
            0,
            2,
        )
        assertFalse(CacheBookService.isRun)
        assertTrue(shadowService.isStoppedBySelf)

        controller.destroy()
        assertFalse(CacheBookService.isRun)
        assertTrue(shadowService.isForegroundStopped)
        assertTrue(shadowService.getNotificationShouldRemoved())
        assertEquals(null, shadowNm.getNotification(NotificationId.CacheBookService))
    }
}
