package io.legado.app.help.ai

import android.util.AtomicFile
import android.util.LruCache
import com.google.gson.annotations.SerializedName
import io.legado.app.constant.AppLog
import io.legado.app.help.book.ContentPositionMap
import io.legado.app.utils.GSON
import okio.ByteString.Companion.encodeUtf8
import splitties.init.appCtx
import java.io.File
import java.io.FileNotFoundException
import java.util.UUID

internal data class AiPurifyBatch(
    @SerializedName("id") val id: String,
    @SerializedName("chapters") val chapters: List<AiPurifyChapterPatch>,
) {
    val editCount: Int get() = chapters.sumOf { it.edits.size }
}

/** Keeps immutable, reversible overlays. The original text file and user rules are independent. */
internal object AiPurifyStore {
    private data class BookState(@SerializedName("batches") val batches: List<AiPurifyBatch>) {
        @Transient
        val byChapter = batches.flatMap { it.chapters }.groupBy { it.url }
    }

    private val books = LruCache<String, BookState>(4)

    @Synchronized
    fun latest(bookUrl: String): AiPurifyBatch? = read(bookUrl).batches.lastOrNull()

    @Synchronized
    fun append(bookUrl: String, chapters: List<AiPurifyChapterPatch>): AiPurifyBatch {
        require(chapters.isNotEmpty() && chapters.all { it.edits.isNotEmpty() })
        val batch = AiPurifyBatch(UUID.randomUUID().toString(), chapters)
        write(bookUrl, BookState(read(bookUrl).batches + batch))
        return batch
    }

    @Synchronized
    fun undoLatest(bookUrl: String, id: String): Boolean {
        val batches = read(bookUrl).batches
        if (batches.lastOrNull()?.id != id) return false
        write(bookUrl, BookState(batches.dropLast(1)))
        return true
    }

    fun apply(bookUrl: String, chapterUrl: String, input: String, positions: ContentPositionMap?): String {
        val patches = try {
            synchronized(this) { read(bookUrl).byChapter[chapterUrl] }
        } catch (error: Exception) {
            AppLog.put("读取 AI 净化结果失败", error)
            return input
        }
        return patches.orEmpty().fold(input) { text, patch -> patch.apply(text, positions) }
    }

    private fun read(bookUrl: String): BookState {
        books.get(bookUrl)?.let { return it }
        val state = try {
            file(bookUrl).openRead().bufferedReader(Charsets.UTF_8).use { reader ->
                // Recreate the in-memory chapter index after Gson loads the batches.
                val saved = checkNotNull(GSON.fromJson(reader, BookState::class.java))
                BookState(saved.batches)
            }
        } catch (_: FileNotFoundException) {
            BookState(emptyList())
        }
        books.put(bookUrl, state)
        return state
    }

    private fun write(bookUrl: String, state: BookState) {
        val base = baseFile(bookUrl)
        val file = AtomicFile(base)
        val bytes = GSON.toJson(state).toByteArray(Charsets.UTF_8)
        val stream = file.startWrite()
        try {
            stream.write(bytes)
            file.finishWrite(stream)
        } catch (error: Exception) {
            file.failWrite(stream)
            throw error
        }
        // AtomicFile 的 rename 失败只打日志不抛异常（如 Windows renameTo 不能覆盖已有目标，或部分外部存储）。
        // 落盘内容未变时若先更新内存缓存，缓存淘汰后数据就会回退丢失。校验不过时用同目录临时文件覆盖并再验。
        if (!persistedBytesEqual(base, bytes)) {
            base.parentFile?.let { parent ->
                if (!parent.isDirectory && !parent.mkdirs() && !parent.isDirectory) {
                    throw java.io.IOException("无法创建 AI 净化存储目录")
                }
            }
            val temp = File.createTempFile(".ai-purify-", ".tmp", base.parentFile)
            try {
                temp.outputStream().buffered().use { out ->
                    out.write(bytes)
                    out.flush()
                }
                if (!temp.renameTo(base)) {
                    temp.inputStream().buffered().use { input ->
                        base.outputStream().buffered().use { out -> input.copyTo(out) }
                    }
                }
            } finally {
                temp.delete()
            }
            val pendingNew = File(base.parentFile, base.name + ".new")
            if (pendingNew.exists()) pendingNew.delete()
            if (!persistedBytesEqual(base, bytes)) {
                throw java.io.IOException("AI 净化结果写入后落盘校验失败")
            }
        }
        books.put(bookUrl, state)
    }

    private fun persistedBytesEqual(file: File, expected: ByteArray): Boolean {
        if (!file.isFile || file.length() != expected.size.toLong()) return false
        return runCatching {
            file.inputStream().buffered().use { input ->
                for (b in expected) {
                    if (input.read() != (b.toInt() and 0xFF)) return@use false
                }
                input.read() == -1
            }
        }.getOrDefault(false)
    }

    private fun baseFile(bookUrl: String): File {
        val key = bookUrl.encodeUtf8().sha256().hex()
        return File(appCtx.filesDir, "ai-purify/$key.json")
    }

    private fun file(bookUrl: String): AtomicFile = AtomicFile(baseFile(bookUrl))
}
