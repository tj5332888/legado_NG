package io.legado.app.base

import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.annotation.CallSuper
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import io.legado.app.R
import io.legado.app.constant.AppLog
import io.legado.app.help.LifecycleHelp
import io.legado.app.help.coroutine.Coroutine
import io.legado.app.lib.permission.Permissions
import io.legado.app.lib.permission.PermissionsCompat
import io.legado.app.utils.LogUtils
import io.legado.app.utils.isForegroundServiceStartDenied
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Semaphore
import kotlin.coroutines.CoroutineContext
import android.provider.Settings
import androidx.annotation.RequiresApi

abstract class BaseService : LifecycleService() {

    private val simpleName = this::class.simpleName.toString()
    private var isForeground = false

    /** 是否已成功提升为前台服务（权限被拒停服时为 false）。 */
    protected val isForegroundServiceRunning: Boolean
        get() = isForeground

    fun <T> execute(
        scope: CoroutineScope = lifecycleScope,
        context: CoroutineContext = Dispatchers.IO,
        start: CoroutineStart = CoroutineStart.DEFAULT,
        executeContext: CoroutineContext = Dispatchers.Main,
        semaphore: Semaphore? = null,
        block: suspend CoroutineScope.() -> T
    ) = Coroutine.async(scope, context, start, executeContext, semaphore, block)

    @CallSuper
    override fun onCreate() {
        super.onCreate()
        LifecycleHelp.onServiceCreate(this)
        checkPermission()
    }

    @CallSuper
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        LogUtils.d(simpleName) {
            "onStartCommand $intent ${intent?.toUri(0)}"
        }
        if (!isForeground) {
            if (!tryStartForegroundNotification()) {
                stopSelfResult(startId)
                return START_NOT_STICKY
            }
            isForeground = true
        }
        return super.onStartCommand(intent, flags, startId)
    }

    /** 最近任务被移除时是否直接停止服务；依赖系统 DownloadManager 后台续传的服务可覆写为 false。 */
    protected open val stopOnTaskRemoved: Boolean
        get() = true

    @CallSuper
    override fun onTaskRemoved(rootIntent: Intent?) {
        LogUtils.d(simpleName, "onTaskRemoved")
        super.onTaskRemoved(rootIntent)
        if (stopOnTaskRemoved) stopSelf()
    }

    override fun onBind(intent: Intent): IBinder? {
        super.onBind(intent)
        return null
    }

    @CallSuper
    override fun onDestroy() {
        super.onDestroy()
        LifecycleHelp.onServiceDestroy(this)
    }

    @CallSuper
    override fun onTimeout(startId: Int, fgsType: Int) {
        super.onTimeout(startId, fgsType)
        LogUtils.d(simpleName, "onTimeout startId:$startId fgsType:$fgsType")
        stopSelf()
    }

    /**
     * 开启前台服务并发送通知
     */
    open fun startForegroundNotification() {

    }

    /**
     * 尝试把服务提升到前台并发送通知。
     * 系统拒绝前台服务（FGS 类型/权限/app-op 被拒、后台启动受限等）时返回 false 而不抛崩应用，
     * 非 FGS 相关的异常仍然向上抛出。
     */
    protected open fun tryStartForegroundNotification(): Boolean {
        return runCatching {
            startForegroundNotification()
        }.fold(
            onSuccess = { true },
            onFailure = { error ->
                if (!error.isForegroundServiceStartDenied()) throw error
                AppLog.put(
                    "Foreground service start denied (${javaClass.simpleName}): ${error.localizedMessage}",
                    error
                )
                false
            }
        )
    }

    /**
     * 检测通知权限和后台权限
     */
    private fun checkPermission() {
        PermissionsCompat.Builder()
            .addPermissions(Permissions.POST_NOTIFICATIONS)
            .rationale(R.string.notification_permission_rationale)
            .onGranted {
                // targetSdk 33+ 在无通知权限时投递的前台通知会被系统静默丢弃且 isForeground 已为 true，
                // 用户授权后必须补投一次（即使已在前台），否则服务在跑却一直没有常驻通知。
                if (lifecycleScope.isActive) {
                    if (tryStartForegroundNotification()) {
                        isForeground = true
                    }
                }
            }
            .request()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PermissionsCompat.Builder()
                .addPermissions(Permissions.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
                .rationale(R.string.ignore_battery_permission_rationale)
                .request()
        }
    }
    /**
     * 检测悬浮窗权限
     */
    fun checkFloatPermission() {
        PermissionsCompat.Builder()
            .addPermissions(Permissions.SYSTEM_ALERT_WINDOW)
            .rationale(R.string.float_permission_rationale)
            .request()
    }
}
