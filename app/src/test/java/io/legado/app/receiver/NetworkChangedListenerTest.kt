package io.legado.app.receiver

import android.app.Application
import android.content.Intent
import android.net.ConnectivityManager
import android.os.Looper
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import splitties.init.injectAsAppCtx

class NetworkReceiverTestApp : Application() {
    override fun onCreate() {
        super.onCreate()
        injectAsAppCtx()
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23], manifest = Config.NONE, application = NetworkReceiverTestApp::class)
class NetworkChangedListenerLegacyTest {

    @Test
    fun onAndroid6RegistersBroadcastReceiverAndReceivesNetworkChanges() {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        val events = mutableListOf<Int>()
        val listener = NetworkChangedListener(context)
        listener.onNetworkChanged = { events.add(1) }

        try {
            listener.register()
            context.sendBroadcast(Intent(ConnectivityManager.CONNECTIVITY_ACTION))
            shadowOf(Looper.getMainLooper()).idle()

            assertEquals(1, events.size)
        } finally {
            listener.unRegister()
        }
    }

    @Test
    fun idempotentRegisterAndUnregisterOnAndroid6() {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        val listener = NetworkChangedListener(context)
        listener.register()
        listener.register()
        listener.unRegister()
        listener.unRegister()
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE, application = NetworkReceiverTestApp::class)
class NetworkChangedListenerModernTest {

    @Test
    fun onModernAndroidUsesNetworkCallbackAndUnregistersSafely() {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        val listener = NetworkChangedListener(context)
        listener.register()
        listener.register()
        listener.unRegister()
        listener.unRegister()
    }
}
