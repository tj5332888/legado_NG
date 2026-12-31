package io.legado.app.model

import android.content.Context
import io.legado.app.constant.AppLog
import io.legado.app.constant.EventBus
import io.legado.app.constant.IntentAction
import io.legado.app.data.appDb
import io.legado.app.data.entities.Book
import io.legado.app.data.entities.BookChapter
import io.legado.app.data.entities.BookSource
import io.legado.app.exception.ConcurrentException
import io.legado.app.exception.NoStackTraceException
import io.legado.app.help.book.BookHelp
import io.legado.app.help.book.completeChapterCache
import io.legado.app.help.book.hasCompleteChapterImages
import io.legado.app.help.book.hasUsableChapterCacheContent
import io.legado.app.help.book.isAudio
import io.legado.app.help.book.isLocal
import io.legado.app.help.book.menuCapabilities
import io.legado.app.R
import io.legado.app.help.cache.ReadingPaceController
import io.legado.app.help.config.AppConfig
import io.legado.app.help.coroutine.Coroutine
import io.legado.app.help.exoplayer.AudioDownloadCache
import io.legado.app.model.webBook.WebBook
import io.legado.app.service.CacheBookService
import io.legado.app.utils.onEachParallel
import io.legado.app.utils.postEvent
import io.legado.app.utils.startService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers.IO
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.CoroutineContext
import splitties.init.appCtx

object CacheBook {

    val cacheBookMap = ConcurrentHashMap<String, CacheBookModel>()

    private val workingState = MutableStateFlow(true)
    private val mutex = Mutex()

    /** Reordering must not discard pending downloads or publish under an old chapter index. */
    @Synchronized
    internal fun <T> withIdleBook(bookUrl: String, block: () -> T): T {
        val model = cacheBookMap[bookUrl] ?: return block()
        return synchronized(model) {
            if (model.isRun()) {
                throw NoStackTraceException("正在缓存，请完成后再调整目录顺序")
            }
            block()
        }
    }

    @Synchronized
    internal fun getOrCreate(bookUrl: String, onSkipped: (CacheStartResult) -> Unit): CacheBookModel? {
        fun skip(reason: CacheStartResult): CacheBookModel? {
            onSkipped(reason)
            return null
        }
        val book = appDb.bookDao.getBook(bookUrl) ?: return skip(CacheStartResult.BOOK_MISSING)
        if (!book.menuCapabilities.download) return skip(CacheStartResult.UNSUPPORTED)
        val bookSource = appDb.bookSourceDao.getBookSource(book.origin)
            ?: return skip(CacheStartResult.SOURCE_MISSING)
        return getOrCreate(bookSource, book)
    }

    @Synchronized
    fun getOrCreate(bookSource: BookSource, book: Book): CacheBookModel {
        updateBookSource(bookSource)
        var cacheBook = cacheBookMap[book.bookUrl]
        if (cacheBook != null) {
            //存在时更新,书源可能会变化,必须更新
            cacheBook.bookSource = bookSource
            cacheBook.book = book
            return cacheBook
        }
        cacheBook = CacheBookModel(bookSource, book)
        cacheBookMap[book.bookUrl] = cacheBook
        return cacheBook
    }

    private fun updateBookSource(newBookSource: BookSource) {
        cacheBookMap.forEach {
            val model = it.value
            if (model.bookSource.bookSourceUrl == newBookSource.bookSourceUrl) {
                model.bookSource = newBookSource
            }
        }
    }

    fun start(context: Context, book: Book, start: Int, end: Int) {
        start(context, book, start, end, null)
    }

    internal fun startManual(context: Context, book: Book, start: Int, end: Int) {
        start(context, book, start, end, CacheStartFeedback(1))
    }

    internal fun startBatch(context: Context, books: List<Book>) {
        val feedback = CacheStartFeedback(books.size)
        books.forEach { start(context, it, 0, it.lastChapterIndex, feedback) }
    }

    private fun start(context: Context, book: Book, start: Int, end: Int, feedback: CacheStartFeedback?) {
        if (!book.menuCapabilities.download) {
            feedback?.send(CacheStartResult.UNSUPPORTED.ordinal, null)
            return
        }
        context.startService<CacheBookService> {
            action = IntentAction.start
            putExtra("bookUrl", book.bookUrl)
            putExtra("start", start)
            putExtra("end", end)
            if (feedback != null) putExtra(CacheBookService.EXTRA_START_FEEDBACK, feedback)
        }
    }

    fun remove(context: Context, bookUrl: String) {
        context.startService<CacheBookService> {
            action = IntentAction.remove
            putExtra("bookUrl", bookUrl)
        }
    }

    fun cancel(bookUrl: String) {
        cacheBookMap[bookUrl]?.stop()
    }

    fun stop(context: Context) {
        if (CacheBookService.isRun) {
            context.startService<CacheBookService> {
                action = IntentAction.stop
            }
        }
    }

    fun close() {
        cacheBookMap.forEach { it.value.stop() }
        userPaused.value = false
        cacheBookMap.clear()
        successDownloadSet.clear()
        errorDownloadMap.clear()
    }

    fun setWorkingState(value: Boolean) {
        workingState.value = value
    }

    /** 用户手动暂停缓存。与目录更新优先级无关,不会被 MainViewModel 覆盖。 */
    private val userPaused = MutableStateFlow(false)

    val isUserPaused: Boolean
        get() = userPaused.value

    fun setUserPaused(value: Boolean) {
        userPaused.value = value
        postEvent(EventBus.UP_DOWNLOAD, "")
    }

    /** 单本书的任务状态,供书卡上的缓存按钮显示。 */
    enum class BookState {
        /** 没有任务(未缓存或已下完)。 */
        NONE,

        /** 已入队,等前面下完。 */
        WAITING,

        /** 正在下载。 */
        RUNNING,

        /** 被用户单独暂停。 */
        PAUSED,
    }

    fun stateOf(bookUrl: String): BookState =
        cacheBookMap[bookUrl]?.bookState() ?: BookState.NONE

    /** 当前所有在队列里的书的状态,驱动书卡上的环形缓存按钮。 */
    val bookStates: Map<String, BookState>
        get() = cacheBookMap.mapValues { it.value.bookState() }

    /** 单独暂停/继续一本书,不影响其它书与整体队列。 */
    fun setBookPaused(bookUrl: String, paused: Boolean) {
        cacheBookMap[bookUrl]?.setPaused(paused)
        postEvent(EventBus.UP_DOWNLOAD, bookUrl)
    }

    /** 通知栏逐本显示用的一本书的进度。 */
    data class BookProgress(
        val name: String,
        val done: Int,
        val total: Int,
        val paused: Boolean,
    )

    val activeBookProgress: List<BookProgress>
        get() = cacheBookMap.values.mapNotNull { model ->
            val (done, total) = model.progress
            if (total <= 0) return@mapNotNull null
            BookProgress(model.book.name, done, total, model.isPaused())
        }

    suspend fun startProcessJob(context: CoroutineContext) = mutex.withLock {
        setWorkingState(true)
        flow {
            while (currentCoroutineContext().isActive && isRun) {
                var emitted = false

                cacheBookMap.forEach { (_, model) ->
                    //暂停时不再派发新章节;已在下载中的章节会自然跑完。
                    userPaused.first { !it }
                    //被单独暂停的书跳过派发,其它书照常下载。
                    if (model.isPaused()) return@forEach
                    if (!model.isLoading() && model.hasWaitingDownload()) {
                        emit(model)
                        emitted = true
                    }
                    // If the last book was cancelled, the shelf updater may
                    // already have stopped sending resume events.
                    while (!workingState.value && isRun) {
                        withTimeoutOrNull(1000) { workingState.first { it } }
                    }
                }

                if (!emitted && isRun) {
                    delay(1000)
                }
            }
        }.onStart {
            postEvent(EventBus.UP_DOWNLOAD_STATE, "")
        }.onEachParallel(AppConfig.threadCount) {
            coroutineScope {
                it.download(this, context)
            }
        }.onCompletion {
            postEvent(EventBus.UP_DOWNLOAD_STATE, "")
        }.collect()
    }


    val downloadSummary: String
        get() {
            val base = appCtx.getString(
                R.string.cache_download_summary,
                onDownloadCount, waitCount, errorDownloadMap.count(), successDownloadSet.size
            )
            val paused = if (isUserPaused) "|" + appCtx.getString(R.string.cache_paused_suffix) else ""
            val pace = ReadingPaceController.statusText ?: return base + paused
            return "$base$paused|$pace"
        }

    val isRun: Boolean
        get() {
            cacheBookMap.forEach {
                if (it.value.isRun()) {
                    return true
                }
            }
            return false
        }

    private val waitCount: Int
        get() {
            var count = 0
            cacheBookMap.forEach {
                count += it.value.waitCount
            }
            return count
        }

    val onDownloadCount: Int
        get() {
            var count = 0
            cacheBookMap.forEach {
                count += it.value.onDownloadCount
            }
            return count
        }

    val successDownloadSet = linkedSetOf<String>()
    val errorDownloadMap = hashMapOf<String, Int>()

    class CacheBookModel(var bookSource: BookSource, var book: Book) {

        private val waitDownloadSet = linkedSetOf<Int>()
        private val onDownloadSet = linkedSetOf<Int>()
        private val downloadGenerations = hashMapOf<Int, Long?>()
        private val downloadCompletions = hashMapOf<Int, CompletableDeferred<Unit>>()
        // Background requests stay registered through the retry delay, even
        // after the reader is free to fetch the same chapter.
        private class CacheTask(val request: Coroutine<*>) {
            var retrying = false
        }
        private val tasks = hashMapOf<Int, CacheTask>()
        private var isStopped = false
        internal class TocRequest
        private val tocRequests = hashSetOf<TocRequest>()

        /** 用户单独暂停这本书;不影响其它书。 */
        private var paused = false

        /** 本次请求的总章节数与已完成数,用于书卡进度环与通知栏进度。 */
        private var progressTotal = 0
        private var progressDone = 0
        /** 本次请求范围内尚未处理完的章节；只统计请求范围，前台阅读不污染进度。 */
        private val progressRemaining = hashSetOf<Int>()

        val waitCount get() = waitDownloadSet.size
        val onDownloadCount get() = onDownloadSet.size

        /** 见 [CacheBook.BookState]。 */
        @Synchronized
        fun bookState(): BookState {
            if (paused && isRun()) return BookState.PAUSED
            if (onDownloadSet.isNotEmpty() || isLoading()) return BookState.RUNNING
            if (waitDownloadSet.isNotEmpty()) return BookState.WAITING
            return BookState.NONE
        }

        @Synchronized
        fun isPaused(): Boolean = paused

        @Synchronized
        fun setPaused(value: Boolean) {
            paused = value
            postEvent(EventBus.UP_DOWNLOAD, book.bookUrl)
        }

        /** 书卡、通知栏用的进度:已完成 / 本次请求总数。 */
        val progress: Pair<Int, Int>
            @Synchronized get() = progressDone to progressTotal

        init {
            postEvent(EventBus.UP_DOWNLOAD, book.bookUrl)
        }

        @Synchronized
        fun isRun(): Boolean {
            return tocRequests.isNotEmpty() || waitDownloadSet.isNotEmpty() ||
                onDownloadSet.isNotEmpty() || tasks.isNotEmpty()
        }

        @Synchronized
        fun isStop(): Boolean {
            return isStopped || !isRun()
        }

        @Synchronized
        fun isLoading(): Boolean = tocRequests.isNotEmpty()

        @Synchronized
        fun hasWaitingDownload(): Boolean {
            return waitDownloadSet.isNotEmpty()
        }

        @Synchronized
        internal fun setLoading(): TocRequest {
            isStopped = false
            return TocRequest().also { tocRequests.add(it) }
        }

        @Synchronized
        internal fun ownsToc(request: TocRequest): Boolean =
            request in tocRequests && cacheBookMap[book.bookUrl] === this

        @Synchronized
        internal fun finishToc(request: TocRequest, range: IntRange?) {
            if (!tocRequests.remove(request) || cacheBookMap[book.bookUrl] !== this) return
            if (range == null) publishState() else addDownload(range.first, range.last)
        }

        @Synchronized
        fun stop() {
            isStopped = true
            tocRequests.clear()
            waitDownloadSet.clear()
            val cancelled = tasks.toMap()
            tasks.clear()
            cancelled.forEach { (index, task) ->
                if (!task.retrying) finishDownload(index)
                task.request.cancel()
            }
            paused = false
            publishState()
        }

        @Synchronized
        fun addDownload(start: Int, end: Int) {
            isStopped = false
            for (i in start..end) {
                if (i !in onDownloadSet && i !in tasks) {
                    waitDownloadSet.add(i)
                }
            }
            progressTotal = (end - start + 1).coerceAtLeast(0)
            progressDone = 0
            progressRemaining.clear()
            progressRemaining.addAll(start..end)
            if (isRun()) cacheBookMap[book.bookUrl] = this
            publishState()
        }

        // Called under the model lock. Waiters only resume on their own scope and
        // never call ReadBook while holding this lock.
        private fun finishDownload(index: Int) {
            onDownloadSet.remove(index)
            downloadGenerations.remove(index)
            downloadCompletions.remove(index)?.complete(Unit)
        }

        // Called under the model lock.
        private fun markProgressDone(index: Int) {
            if (progressRemaining.remove(index)) {
                progressDone++
            }
        }

        @Synchronized
        private fun onSuccess(chapter: BookChapter) {
            finishDownload(chapter.index)
            markProgressDone(chapter.index)
            successDownloadSet.add(chapter.primaryStr())
            errorDownloadMap.remove(chapter.primaryStr())
        }

        @Synchronized
        private fun onPreError(chapter: BookChapter, error: Throwable) {
            if (error !is ConcurrentException) {
                errorDownloadMap[chapter.primaryStr()] =
                    (errorDownloadMap[chapter.primaryStr()] ?: 0) + 1
            }
            finishDownload(chapter.index)
        }

        @Synchronized
        private fun onPostError(chapter: BookChapter, error: Throwable) {
            //重试3次
            if ((errorDownloadMap[chapter.primaryStr()] ?: 0) < 3 && !isStopped) {
                waitDownloadSet.add(chapter.index)
            } else {
                AppLog.put(
                    "下载${book.name}-${chapter.title}失败\n${error.localizedMessage}",
                    error
                )
            }
        }

        @Synchronized
        private fun onError(chapter: BookChapter, error: Throwable) {
            onPreError(chapter, error)
            onPostError(chapter, error)
        }

        @Synchronized
        private fun onCancel(index: Int) {
            finishDownload(index)
            if (!isStopped) waitDownloadSet.add(index)
        }

        @Synchronized
        private fun publishState() {
            if (!isRun()) cacheBookMap.remove(book.bookUrl, this)
            postEvent(EventBus.UP_DOWNLOAD, book.bookUrl)
        }

        // Register these lazy requests before starting them. A cancelled worker
        // returns its chapter to the queue, but stop() has already detached it.
        private fun <T> Coroutine<T>.startDownload(
            chapter: BookChapter,
            persist: suspend (T) -> Unit = {},
            reportSuccess: (T) -> Unit = {},
            reportFailure: (Throwable) -> Unit = {}
        ) {
            val index = chapter.index
            val task = CacheTask(this)
            tasks[index] = task
            onSuccess { value ->
                persist(value)
                currentCoroutineContext().ensureActive()
                synchronized(this@CacheBookModel) {
                    if (!tasks.remove(index, task)) return@onSuccess
                    this@CacheBookModel.onSuccess(chapter)
                }
                reportSuccess(value)
            }
            onError { error ->
                if (error is CancellationException) throw error
                synchronized(this@CacheBookModel) {
                    if (tasks[index] !== task) return@onError
                    task.retrying = true
                    onPreError(chapter, error)
                }
                //出错后指数退避重试,避免连续请求触发源站限制
                delay(cacheRetryDelay(chapter, error))
                synchronized(this@CacheBookModel) {
                    if (!tasks.remove(index, task) || index in onDownloadSet) return@onError
                    // Recheck the files after a foreground read, including any missing images.
                    onPostError(chapter, error)
                    if (error !is ConcurrentException && !errorDownloadMap.containsKey(chapter.primaryStr())) {
                        return@onError
                    }
                }
                reportFailure(error)
            }
            invokeOnCompletion { cause ->
                synchronized(this@CacheBookModel) {
                    if (tasks.remove(index, task) && cause is CancellationException) {
                        if (!task.retrying) finishDownload(index)
                        if (!isStopped && index !in onDownloadSet) waitDownloadSet.add(index)
                    }
                    publishState()
                }
            }
            start()
        }

        /**
         * 从待下载列表内取第一条下载
         */
        fun download(scope: CoroutineScope, context: CoroutineContext) {
            val generation = ReadBook.captureLoadGeneration(book.bookUrl)
            synchronized(this) {
                val index = waitDownloadSet.firstOrNull() ?: return
                // Claim before Room can run another queued callback on this thread.
                waitDownloadSet.remove(index)
                if (!onDownloadSet.add(index)) return
                try {
                    downloadNext(scope, context, generation, index)
                } finally {
                    // Skipped entries have no async completion callback.
                    if (index !in tasks && index in onDownloadSet) finishDownload(index)
                    if (!isRun()) publishState()
                }
            }
        }

        private fun downloadNext(
            scope: CoroutineScope,
            context: CoroutineContext,
            generation: Long?,
            chapterIndex: Int
        ) {
            val chapter = appDb.bookChapterDao.getChapter(book.bookUrl, chapterIndex)
            if (chapter == null) {
                markProgressDone(chapterIndex)
                return
            }
            if (chapter.isVolume) {
                /** 修正下载计数 */
                markProgressDone(chapterIndex)
                postEvent(EventBus.SAVE_CONTENT, Pair(book, chapter))
                return
            }
            if (book.isAudio) {
                downloadAudio(scope, context, chapter)
                return
            }
            val requestBook = book
            val requestSource = bookSource
            val cachedContent = BookHelp.getContent(requestBook, chapter)
            if (hasCompleteChapterImages(requestBook, chapter, cachedContent)) {
                errorDownloadMap.remove(chapter.primaryStr())
                markProgressDone(chapter.index)
                return
            }
            if (hasUsableChapterCacheContent(requestBook, cachedContent)) {
                Coroutine.async(
                    scope, context, start = CoroutineStart.LAZY, executeContext = context
                ) {
                    completeChapterCache(requestSource, requestBook, chapter, cachedContent!!)
                }.startDownload(chapter)
                return
            }
            var fetchedContent: String? = null
            val sourceKey = requestSource.getKey()
            downloadGenerations[chapter.index] = generation
            // 节奏等待放在协程体内执行,此时不持有本对象的锁,
            // 因此不会阻塞 startProcessJob 对 isLoading/hasWaitingDownload 的轮询。
            Coroutine.async(scope, context, start = CoroutineStart.LAZY, executeContext = context) {
                ReadingPaceController.withPacedTurn(sourceKey) {
                    WebBook.getContentAwait(requestSource, requestBook, chapter).also {
                        ReadingPaceController.onContentFetched(sourceKey, it.length)
                    }
                }
            }.startDownload(
                chapter,
                persist = { content ->
                    fetchedContent = content
                    completeChapterCache(requestSource, requestBook, chapter, content)
                },
                reportSuccess = { downloadFinish(requestBook, generation, chapter, it) }
            ) {
                // 补图失败只影响缓存任务，不能用正文错误覆盖已获取的正常内容。
                downloadFinish(
                    requestBook, generation, chapter,
                    fetchedContent ?: "获取正文失败\n${it.localizedMessage}"
                )
            }
        }

        /**
         * 缓存失败后的重试等待时长。onPreError 已把本次尝试计入 errorDownloadMap,
         * 因此这里的计数即当前尝试次数,退避按尝试次数指数增长并叠加抖动。
         * 不声明为 suspend:它不挂起,避免在持有监视器时挂起。
         */
        @Synchronized
        private fun cacheRetryDelay(chapter: BookChapter, error: Throwable): Long {
            val attempt = errorDownloadMap[chapter.primaryStr()] ?: 1
            return ReadingPaceController.nextBackoffMillis(attempt, error)
        }

        private fun downloadAudio(
            scope: CoroutineScope,
            context: CoroutineContext,
            chapter: BookChapter,
        ) {
            AudioDownloadCache.getCachedChapter(bookSource, book, chapter)?.let {
                onSuccess(chapter)
                postEvent(EventBus.SAVE_CONTENT, Pair(book, chapter))
                return
            }
            val sourceKey = bookSource.getKey()
            Coroutine.async(scope, context, start = CoroutineStart.LAZY, executeContext = context) {
                ReadingPaceController.withPacedTurn(sourceKey) {
                    val content = WebBook.getContentAwait(
                        bookSource = bookSource,
                        book = book,
                        bookChapter = chapter,
                        needSave = false,
                    ).trim()
                    AudioDownloadCache.cacheChapter(bookSource, book, chapter, content)
                    ReadingPaceController.onContentFetched(sourceKey, content.length)
                }
            }.startDownload(chapter, reportSuccess = {
                postEvent(EventBus.SAVE_CONTENT, Pair(book, chapter))
            })
        }

        suspend fun downloadAwait(
            chapter: BookChapter,
            generation: Long? = ReadBook.captureLoadGeneration(chapter.bookUrl)
        ): String {
            val requestBook = book
            val requestSource = bookSource
            // Serialize await callers with foreground/background downloads too.
            while (true) {
                val completion = synchronized(this) {
                    if (onDownloadSet.contains(chapter.index)) {
                        downloadCompletions.getOrPut(chapter.index) { CompletableDeferred() }
                    } else {
                        onDownloadSet.add(chapter.index)
                        waitDownloadSet.remove(chapter.index)
                        null
                    }
                }
                if (completion == null) break
                completion.await()
            }
            try {
                val content = BookHelp.getContent(requestBook, chapter)
                    ?: WebBook.getContentAwait(requestSource, requestBook, chapter)
                onSuccess(chapter)
                ReadBook.recordDownload(requestBook.bookUrl, generation, chapter.index, false)
                return content
            } catch (e: Exception) {
                if (e is CancellationException) {
                    onCancel(chapter.index)
                    throw e
                }
                onError(chapter, e)
                ReadBook.recordDownload(requestBook.bookUrl, generation, chapter.index, true)
                return "获取正文失败\n${e.localizedMessage}"
            } finally {
                postEvent(EventBus.UP_DOWNLOAD, requestBook.bookUrl)
            }
        }

        @Synchronized
        fun download(
            scope: CoroutineScope,
            chapter: BookChapter,
            semaphore: Semaphore?,
            resetPageOffset: Boolean = false,
            generation: Long? = ReadBook.captureLoadGeneration(chapter.bookUrl)
        ) {
            val requestBook = book
            if (onDownloadSet.contains(chapter.index)) {
                // Same reader request is already delivered by the original callback.
                if (generation != null && downloadGenerations[chapter.index] == generation) return
                val completion = downloadCompletions.getOrPut(chapter.index) { CompletableDeferred() }
                Coroutine.async(scope) {
                    completion.await()
                    ensureActive()
                    if (generation != null) {
                        ReadBook.resumePendingContent(requestBook, generation, chapter.index, resetPageOffset)
                    }
                }.onError {
                    if (it !is CancellationException) AppLog.put("等待正文下载失败", it)
                }
                return
            }
            downloadGenerations[chapter.index] = generation
            onDownloadSet.add(chapter.index)
            waitDownloadSet.remove(chapter.index)
            WebBook.getContent(
                scope,
                bookSource,
                requestBook,
                chapter,
                start = CoroutineStart.LAZY,
                executeContext = IO,
                semaphore = semaphore
            ).onSuccess { content ->
                onSuccess(chapter)
                ReadBook.recordDownload(requestBook.bookUrl, generation, chapter.index, false)
                downloadFinish(requestBook, generation, chapter, content, resetPageOffset)
            }.onError {
                onError(chapter, it)
                ReadBook.recordDownload(requestBook.bookUrl, generation, chapter.index, true)
                downloadFinish(requestBook, generation, chapter, "获取正文失败\n${it.localizedMessage}", resetPageOffset)
            }.onCancel {
                onCancel(chapter.index)
                downloadFinish(requestBook, generation, chapter, "download canceled", resetPageOffset, true)
            }.onFinally {
                postEvent(EventBus.UP_DOWNLOAD, requestBook.bookUrl)
            }.start()
        }

        private fun downloadFinish(
            requestBook: Book,
            generation: Long?,
            chapter: BookChapter,
            content: String,
            resetPageOffset: Boolean = false,
            canceled: Boolean = false
        ) {
            if (generation != null) {
                ReadBook.contentLoadFinish(
                    requestBook, chapter, content,
                    resetPageOffset = resetPageOffset,
                    canceled = canceled,
                    generation = generation
                )
            }
        }

    }

}
