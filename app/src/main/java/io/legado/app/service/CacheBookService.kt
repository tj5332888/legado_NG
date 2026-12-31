package io.legado.app.service

import android.app.Notification
import android.content.Intent
import android.os.ResultReceiver
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.IntentCompat
import androidx.lifecycle.lifecycleScope
import io.legado.app.R
import io.legado.app.base.BaseService
import io.legado.app.constant.AppConst
import io.legado.app.constant.AppLog
import io.legado.app.constant.EventBus
import io.legado.app.constant.IntentAction
import io.legado.app.constant.NotificationId
import io.legado.app.data.appDb
import io.legado.app.help.book.update
import io.legado.app.help.config.AppConfig
import io.legado.app.help.coroutine.Coroutine
import io.legado.app.model.CacheBook
import io.legado.app.model.CacheStartResult
import io.legado.app.model.webBook.WebBook
import io.legado.app.ui.main.MainActivity
import io.legado.app.utils.activityPendingIntent
import io.legado.app.utils.postEvent
import io.legado.app.utils.servicePendingIntent
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import splitties.init.appCtx
import splitties.systemservices.notificationManager
import java.util.concurrent.Executors
import kotlin.math.min

/**
 * 缓存书籍服务
 */
class CacheBookService : BaseService() {

    companion object {
        internal const val EXTRA_START_FEEDBACK = "cacheStartFeedback"
        var isRun = false
            private set
    }

    private val threadCount = AppConfig.threadCount
    private var cachePool =
        Executors.newFixedThreadPool(min(threadCount, AppConst.MAX_THREAD)).asCoroutineDispatcher()
    private var downloadJob: Job? = null
    private var notificationJob: Job? = null
    // Only the main thread decides whether the service can finish. An incoming
    // download may still be looking up the book before it appears in the queue.
    private val pendingStarts = mutableMapOf<Coroutine<*>, String>()
    private var latestStartId = 0
    private var notificationContent = appCtx.getString(R.string.service_starting)
    private var mutex = Mutex()

    /**
     * 通知栏:标题是正在缓存的书名,副标题是状态与进度,不再出现「离线缓存」字样。
     * 多本时用 InboxStyle 逐本列名与进度。
     */
    private fun buildNotification(): Notification {
        val books = CacheBook.activeBookProgress
        val first = books.firstOrNull()
        val title = when {
            first == null -> getString(R.string.cache_notification_idle)
            books.size == 1 -> first.name
            else -> getString(R.string.cache_notification_more, first.name, books.size)
        }
        val done = books.sumOf { it.done }
        val total = books.sumOf { it.total }
        val statusRes = when {
            books.isEmpty() -> R.string.cache_notification_done
            books.any { it.paused } || CacheBook.isUserPaused -> R.string.cache_paused
            done == 0 -> R.string.cache_notification_queued
            else -> R.string.cache_notification_caching
        }
        val progressText = if (total > 0) {
            getString(R.string.cache_notification_progress, done, total)
        } else {
            notificationContent
        }
        val builder = NotificationCompat.Builder(this, AppConst.channelIdDownload)
            .setSmallIcon(R.drawable.ic_download)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentTitle(title)
            .setContentText("${getString(statusRes)} · $progressText")
            .setContentIntent(activityPendingIntent<MainActivity>("mainActivity") {
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            })
            .addAction(
                R.drawable.ic_stop_black_24dp,
                getString(R.string.cancel),
                servicePendingIntent<CacheBookService>(IntentAction.stop)
            )
            .apply {
                //暂停/继续二选一,与「停止」并列常驻。
                if (CacheBook.isUserPaused) {
                    addAction(
                        R.drawable.ic_play_24dp,
                        getString(R.string.resume),
                        servicePendingIntent<CacheBookService>(IntentAction.resume, requestCode = 1)
                    )
                } else {
                    addAction(
                        R.drawable.ic_pause_24dp,
                        getString(R.string.pause),
                        servicePendingIntent<CacheBookService>(IntentAction.pause, requestCode = 2)
                    )
                }
            }
        when {
            //队列已空:不再转圈,直接收起进度条,避免「已完成」旁边还挂个转圈。
            books.isEmpty() -> builder.setProgress(0, 0, false)
            total > 0 -> builder.setProgress(total, done, false)
            else -> builder.setProgress(0, 0, true)
        }
        if (books.size > 1) {
            //多本时逐本列名,每行带自己的进度,而不是把书名挤成一坨。
            val style = NotificationCompat.InboxStyle()
            books.take(5).forEach { book ->
                val label = if (book.paused) {
                    getString(R.string.cache_paused)
                } else {
                    getString(R.string.cache_notification_caching)
                }
                style.addLine("${book.name} · $label ${book.done}/${book.total}")
            }
            if (books.size > 5) {
                style.setSummaryText(getString(R.string.cache_notification_more, books.first().name, books.size))
            }
            builder.setStyle(style)
        }
        return builder.setVisibility(NotificationCompat.VISIBILITY_PUBLIC).build()
    }

    override fun onCreate() {
        super.onCreate()
        isRun = true
        notificationJob = lifecycleScope.launch {
            while (isActive) {
                delay(1000)
                notificationContent = CacheBook.downloadSummary
                upCacheBookNotification()
                postEvent(EventBus.UP_DOWNLOAD, "")
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        latestStartId = startId
        intent?.action?.let { action ->
            when (action) {
                IntentAction.start -> {
                    //显式发起缓存视为要继续,否则暂停期间点「缓存」会毫无反应。
                    CacheBook.setUserPaused(false)
                    addDownloadData(
                        intent.getStringExtra("bookUrl"),
                        intent.getIntExtra("start", 0),
                        intent.getIntExtra("end", 0),
                        IntentCompat.getParcelableExtra(intent, EXTRA_START_FEEDBACK, ResultReceiver::class.java)
                    )
                }

                IntentAction.remove -> removeDownload(intent.getStringExtra("bookUrl"))
                IntentAction.pause -> {
                    CacheBook.setUserPaused(true)
                    notificationContent = CacheBook.downloadSummary
                    upCacheBookNotification()
                }

                IntentAction.resume -> {
                    CacheBook.setUserPaused(false)
                    notificationContent = CacheBook.downloadSummary
                    upCacheBookNotification()
                }

                IntentAction.stop -> {
                    // 先标记停止并取消每秒刷新，避免 stopSelf 到 onDestroy 之间再次发出通知。
                    isRun = false
                    notificationJob?.cancel()
                    stopSelf()
                }
            }
        }
        return super.onStartCommand(intent, flags, startId)
    }

    override fun onDestroy() {
        isRun = false
        // 先取消刷新通知与下载协程，避免生命周期收尾期间并发写回通知。
        notificationJob?.cancel()
        downloadJob?.cancel()
        cachePool.close()
        CacheBook.close()
        super.onDestroy()
        // 移除前台状态并显式撤销常驻通知（不能只依赖 super.onDestroy()：
        // 运行中通知一直由 notificationManager.notify 刷新，部分机型销毁后仍残留）。
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        notificationManager.cancel(NotificationId.CacheBookService)
        postEvent(EventBus.UP_DOWNLOAD, "")
    }

    private fun addDownloadData(bookUrl: String?, start: Int, end: Int, feedback: ResultReceiver?) {
        if (bookUrl == null) {
            feedback?.send(CacheStartResult.BOOK_MISSING.ordinal, null)
            return
        }
        var result = CacheStartResult.CANCELLED
        val request = execute<String?>(start = CoroutineStart.LAZY) {
            val (cacheBook, tocRequest) = synchronized(CacheBook) {
                ensureActive()
                val model = CacheBook.getOrCreate(bookUrl) { result = it } ?: return@execute null
                val needsToc = appDb.bookChapterDao.getChapterCount(bookUrl) == 0
                synchronized(model) {
                    ensureActive()
                    if (needsToc) {
                        model to model.setLoading()
                    } else {
                        val last = model.book.lastChapterIndex
                        model.addDownload(start, if (end < 0) last else min(end, last))
                        model to null
                    }
                }
            }
            // 加入队列或开始加载目录就算已提交，不等待网络结果。
            result = CacheStartResult.SUBMITTED
            feedback?.send(result.ordinal, null)
            if (tocRequest != null) {
                var range: IntRange? = null
                try {
                    if (!loadToc(cacheBook, tocRequest)) return@execute null
                    val last = cacheBook.book.lastChapterIndex
                    range = start..(if (end < 0) last else min(end, last))
                } finally {
                    cacheBook.finishToc(tocRequest, range)
                }
            }
            CacheBook.downloadSummary
        }
        if (feedback != null) {
            // 取消可能早于协程启动。也要回收此项的名额，但不提示取消失败。
            request.invokeOnCompletion {
                if (result != CacheStartResult.SUBMITTED) feedback.send(result.ordinal, null)
            }
        }
        pendingStarts[request] = bookUrl
        request.onSuccess { summary ->
            notificationContent = summary ?: return@onSuccess
            upCacheBookNotification()
        }.onFinally {
            if (pendingStarts.remove(request) != null) download()
        }.start()
    }

    private suspend fun loadToc(
        model: CacheBook.CacheBookModel,
        request: CacheBook.CacheBookModel.TocRequest
    ): Boolean = mutex.withLock {
        if (!model.ownsToc(request)) return false
        val book = model.book
        if (book.tocUrl.isEmpty()) {
            runCatching { WebBook.getBookInfoAwait(model.bookSource, book) }.onFailure {
                currentCoroutineContext().ensureActive()
                if (model.ownsToc(request)) {
                    AppLog.put("《${book.name}》目录为空且加载详情页失败\n${it.localizedMessage}", it, true)
                }
                return false
            }
            if (!model.ownsToc(request)) return false
        }
        val result = WebBook.getChapterListAwait(model.bookSource, book)
        currentCoroutineContext().ensureActive()
        if (!model.ownsToc(request)) return false
        val toc = result.getOrElse {
            if (book.totalChapterNum > 0) {
                book.totalChapterNum = 0
                book.update()
            }
            AppLog.put("《${book.name}》目录为空且加载目录失败\n${it.localizedMessage}", it, true)
            return false
        }
        appDb.bookChapterDao.insert(*toc.toTypedArray())
        book.update()
        true
    }

    private fun removeDownload(bookUrl: String?) {
        bookUrl ?: return
        pendingStarts.filterValues { it == bookUrl }.keys.forEach {
            pendingStarts.remove(it)
            it.cancel()
        }
        CacheBook.cacheBookMap[bookUrl]?.stop()
        postEvent(EventBus.UP_DOWNLOAD, "")
        download()
    }

    private fun download() {
        if (downloadJob?.isActive == true) return
        downloadJob = lifecycleScope.launch {
            do {
                withContext(cachePool) { CacheBook.startProcessJob(cachePool) }
                // A new batch could have arrived as the previous worker was returning.
            } while (CacheBook.isRun)
            if (pendingStarts.isEmpty()) stopSelf(latestStartId)
        }
    }

    private fun upCacheBookNotification() {
        if (!isRun) return
        notificationManager.notify(NotificationId.CacheBookService, buildNotification())
    }

    /**
     * 更新通知
     */
    override fun startForegroundNotification() {
        startForeground(NotificationId.CacheBookService, buildNotification())
    }

}
