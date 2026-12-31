package io.legado.app.base

import android.app.Application
import android.app.Service
import android.content.Intent
import io.legado.app.receiver.NetworkReceiverTestApp
import io.legado.app.utils.isForegroundServiceStartDenied
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE, application = NetworkReceiverTestApp::class)
class ForegroundServiceStartGuardTest {

    @Test
    fun classifierMatchesFgsDenialsAndIgnoresUnrelatedErrors() {
        assertTrue(
            SecurityException("Starting FGS with type dataSync caller requires permission")
                .isForegroundServiceStartDenied()
        )
        assertTrue(
            SecurityException("Starting FGS with type specialUse app-ops denial")
                .isForegroundServiceStartDenied()
        )
        assertTrue(
            SecurityException("Missing FOREGROUND_SERVICE permission")
                .isForegroundServiceStartDenied()
        )
        assertFalse(SecurityException("Camera permission denied").isForegroundServiceStartDenied())
        assertFalse(IllegalStateException("database locked").isForegroundServiceStartDenied())
    }

    @Test
    fun classifierMatchesRealAndroidFgsNotAllowedException() {
        val real = Class.forName("android.app.ForegroundServiceStartNotAllowedException")
            .getDeclaredConstructor().newInstance() as Throwable
        assertTrue(real.isForegroundServiceStartDenied())
        assertTrue(IllegalStateException("wrap", real).isForegroundServiceStartDenied())
    }

    @Test
    fun baseServiceStopsCleanlyWhenForegroundPromotionIsDenied() {
        val controller = Robolectric.buildService(DeniedFgsService::class.java).create()
        val service = controller.get()
        val result = service.onStartCommand(Intent(), 0, 7)
        assertEquals(Service.START_NOT_STICKY, result)
        assertFalse(service.exposedForeground)
        assertEquals(1, service.promoteAttempts)
    }

    @Test
    fun baseServiceDoesNotSwallowNonFgsErrors() {
        val controller = Robolectric.buildService(CrashyService::class.java).create()
        val thrown = runCatching {
            controller.get().onStartCommand(Intent(), 0, 8)
        }.exceptionOrNull()
        assertTrue(thrown is IllegalStateException)
        assertEquals("database locked", thrown?.message)
    }

    abstract class SimpleTestService : BaseService() {
        var promoteAttempts = 0
        override fun onCreate() {}
        override fun onDestroy() {}
        override fun startForegroundNotification() {}
        override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int =
            super.onStartCommand(intent, flags, startId)
    }

    class DeniedFgsService : SimpleTestService() {
        val exposedForeground: Boolean get() = isForegroundServiceRunning
        override fun startForegroundNotification() {
            promoteAttempts++
            throw SecurityException("Starting FGS with type dataSync requires permission")
        }
    }

    class CrashyService : SimpleTestService() {
        override fun startForegroundNotification() {
            promoteAttempts++
            throw IllegalStateException("database locked")
        }
    }
}
