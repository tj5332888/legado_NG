package io.legado.app.receiver

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import splitties.systemservices.connectivityManager

/**
 * 监测网络变化
 */
@SuppressLint("ObsoleteSdkInt")
class NetworkChangedListener(private val context: Context) {

    var onNetworkChanged: (() -> Unit)? = null

    private val receiver: NetworkChangedReceiver? by lazy {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) {
            NetworkChangedReceiver()
        } else {
            null
        }
    }

    private var isReceiverRegistered = false
    private var isCallbackRegistered = false

    private val networkCallback: ConnectivityManager.NetworkCallback? by lazy {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            return@lazy object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    onNetworkChanged?.invoke()
                }
            }
        }
        return@lazy null
    }

    @SuppressLint("MissingPermission", "UnspecifiedRegisterReceiverFlag")
    fun register() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            if (!isCallbackRegistered) {
                networkCallback?.let {
                    connectivityManager.registerDefaultNetworkCallback(it)
                    isCallbackRegistered = true
                }
            }
        } else {
            if (!isReceiverRegistered) {
                receiver?.let {
                    context.registerReceiver(it, it.filter)
                    isReceiverRegistered = true
                }
            }
        }
    }

    fun unRegister() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            if (isCallbackRegistered) {
                networkCallback?.let {
                    runCatching { connectivityManager.unregisterNetworkCallback(it) }
                }
                isCallbackRegistered = false
            }
        } else {
            if (isReceiverRegistered) {
                receiver?.let {
                    runCatching { context.unregisterReceiver(it) }
                }
                isReceiverRegistered = false
            }
        }
    }

    inner class NetworkChangedReceiver : BroadcastReceiver() {

        val filter = IntentFilter().apply {
            @Suppress("DEPRECATION")
            addAction(ConnectivityManager.CONNECTIVITY_ACTION)
        }

        override fun onReceive(context: Context, intent: Intent) {
            onNetworkChanged?.invoke()
        }

    }

}