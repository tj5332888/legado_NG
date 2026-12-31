package io.legado.app.lib.cronet

import android.os.ConditionVariable
import androidx.annotation.Keep
import okhttp3.Call
import okhttp3.Request
import okhttp3.Response
import org.chromium.net.UrlRequest
import java.io.IOException

@Keep
class OldCallback(originalRequest: Request, mCall: Call, readTimeoutMillis: Int) :
    AbsCallBack(originalRequest, mCall, readTimeoutMillis) {

    private val mResponseCondition = ConditionVariable()
    private val completed = java.util.concurrent.atomic.AtomicBoolean(false)
    private var mException: IOException? = null

    @Throws(IOException::class)
    override fun waitForDone(urlRequest: UrlRequest): Response {
        //获取okhttp call的完整请求的超时时间
        val timeOutMs: Long = mCall.timeout().timeoutNanos() / 1000000
        startTrackedRequest(urlRequest)
        val opened = if (timeOutMs > 0) {
            mResponseCondition.block(timeOutMs)
        } else {
            mResponseCondition.block()
            true
        }
        // 不能用初始 urlRequest.isDone 判断：重定向后第一跳已被取消（isDone=true），
        // 活跃的是后续跳次；超时或条件未满足时必须取消当前活跃跳次并抛错。
        if (!opened && !completed.get()) {
            cancelActiveRequest()
            throw IOException("Cronet timeout after wait " + timeOutMs + "ms")
        }
        if (mException != null) {
            throw mException as IOException
        }
        return mResponse
    }

    /**
     * 当发生错误时，通知子类终止阻塞抛出错误
     * @param error
     */
    override fun onError(error: IOException) {
        completed.set(true)
        mException = error
        mResponseCondition.open()
    }

    /**
     * 请求成功后，通知子类结束阻塞，返回response
     * @param response
     */
    override fun onSuccess(response: Response) {
        completed.set(true)
        mResponseCondition.open()
    }


}