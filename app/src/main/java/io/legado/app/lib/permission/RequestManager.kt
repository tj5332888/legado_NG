package io.legado.app.lib.permission

import android.os.Handler
import android.os.Looper

internal object RequestManager : OnPermissionsResultCallback {

    // FIFO 队列：按入队先后顺序依次弹出权限请求，不再用 Stack 后进先出颠倒弹窗顺序。
    private val requests: ArrayDeque<Request> = ArrayDeque()
    private var request: Request? = null

    private val handler = Handler(Looper.getMainLooper())

    init {
        RequestPlugins.setOnPermissionsResultCallback(this)
    }

    @Synchronized
    fun pushRequest(request: Request?) {
        if (request == null) return
        // 不重复入队同一实例；仅在无在途请求时出队下一项，不抢占尚在弹窗中的在途请求。
        if (!requests.contains(request)) requests.addLast(request)
        if (this.request == null) {
            startNextLocked()
        }
    }

    @Synchronized
    private fun startNextLocked() {
        val previous = this.request
        val next = if (requests.isEmpty()) null else requests.removeFirst()
        this.request = next
        previous?.clear()
        if (next != null) {
            // 捕获具体实例启动：即使队列后续推进，本 Runnable 也只会启动它对应的这一项一次。
            handler.post { next.start() }
        }
    }

    @Synchronized
    override fun onPermissionsGranted() {
        startNextLocked()
    }

    @Synchronized
    override fun onPermissionsDenied(deniedPermissions: Array<String>?) {
        startNextLocked()
    }

    @Synchronized
    override fun onError(e: Exception) {
        startNextLocked()
    }
}
