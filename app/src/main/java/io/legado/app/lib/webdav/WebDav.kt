package io.legado.app.lib.webdav

import android.annotation.SuppressLint
import android.net.Uri
import cn.hutool.core.net.URLDecoder
import io.legado.app.constant.AppLog
import io.legado.app.exception.NoStackTraceException
import io.legado.app.help.http.newCallResponse
import io.legado.app.help.http.okHttpClient
import io.legado.app.help.http.text
import io.legado.app.model.analyzeRule.AnalyzeUrl
import io.legado.app.model.analyzeRule.CustomUrl
import io.legado.app.utils.NetworkUtils
import io.legado.app.utils.printOnDebug
import io.legado.app.utils.toRequestBody
import kotlinx.coroutines.Dispatchers.IO
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.intellij.lang.annotations.Language
import org.jsoup.Jsoup
import org.jsoup.parser.Parser
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.net.MalformedURLException
import java.net.URL
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

@Suppress("unused", "MemberVisibilityCanBePrivate")
open class WebDav(
    val path: String,
    val authorization: Authorization
) {
    companion object {

        fun fromPath(path: String): WebDav {
            val id = AnalyzeUrl(path).serverID ?: throw WebDavException("没有serverID")
            val authorization = Authorization(id)
            return WebDav(path, authorization)
        }

        @SuppressLint("DateTimeFormatter")
        private val dateTimeFormatter = DateTimeFormatter.RFC_1123_DATE_TIME

        // 指定返回哪些属性
        @Language("xml")
        private const val DIR =
            """<?xml version="1.0"?>
            <a:propfind xmlns:a="DAV:">
                <a:prop>
                    <a:displayname/>
                    <a:resourcetype/>
                    <a:getcontentlength/>
                    <a:creationdate/>
                    <a:getlastmodified/>
                    <a:getetag/>
                    %s
                </a:prop>
            </a:propfind>"""

        @Language("xml")
        private const val EXISTS =
            """<?xml version="1.0"?>
            <propfind xmlns="DAV:">
               <prop>
                  <resourcetype />
               </prop>
            </propfind>"""

        private const val DEFAULT_CONTENT_TYPE = "application/octet-stream"
    }


    private val url: URL = URL(CustomUrl(path).getUrl())
    private val httpUrl: String? by lazy {
        val raw = url.toString()
            .replace("davs://", "https://")
            .replace("dav://", "http://")
        return@lazy kotlin.runCatching {
            raw.toHttpUrl().toString()
        }.getOrNull()
    }
    private val webDavClient by lazy {
        val authInterceptor = Interceptor { chain ->
            var request = chain.request()
            if (request.url.host.equals(host, true)) {
                request = request
                    .newBuilder()
                    .header(authorization.name, authorization.data)
                    .build()
            }
            chain.proceed(request)
        }
        okHttpClient.newBuilder().run {
            callTimeout(0, TimeUnit.SECONDS)
            interceptors().add(0, authInterceptor)
            addNetworkInterceptor(authInterceptor)
            build()
        }
    }
    private val host: String?
        get() = url.host?.let {
            if (it.startsWith("[")) {
                it.substring(1, it.lastIndex)
            } else {
                it
            }
        }

    /**
     * 获取当前url文件信息
     */
    @Throws(WebDavException::class)
    suspend fun getWebDavFile(): WebDavFile? {
        val targetUrl = httpUrl ?: return null
        return propFindResponse(depth = 0, allowMissing = true)?.let { body ->
            parseBody(body).firstOrNull { isRequestedDavTarget(it.path, targetUrl) }
        }
    }

    /**
     * 列出当前路径下的文件
     * @return 文件列表
     */
    @Throws(WebDavException::class)
    suspend fun listFiles(): List<WebDavFile> {
        propFindResponse()?.let { body ->
            val requested = httpUrl!!.toHttpUrl()
            return parseBody(body).filter {
                val entry = it.path.toHttpUrl()
                entry.scheme != requested.scheme || entry.host != requested.host || entry.port != requested.port ||
                    entry.pathSegments.dropLastWhile(String::isEmpty) != requested.pathSegments.dropLastWhile(String::isEmpty)
            }
        }
        return emptyList()
    }

    /**
     * @param propsList 指定列出文件的哪些属性
     */
    @Throws(WebDavException::class)
    private suspend fun propFindResponse(
        propsList: List<String> = emptyList(),
        depth: Int = 1,
        allowMissing: Boolean = false,
    ): String? {
        val requestProps = StringBuilder()
        for (p in propsList) {
            requestProps.append("<a:").append(p).append("/>\n")
        }
        val requestPropsStr: String = if (requestProps.toString().isEmpty()) {
            DIR.replace("%s", "")
        } else {
            String.format(DIR, requestProps.toString() + "\n")
        }
        val url = httpUrl ?: return null
        return webDavClient.newCallResponse {
            url(url)
            addHeader("Depth", depth.toString())
            // 添加RequestBody对象，可以只返回的属性。如果设为null，则会返回全部属性
            // 注意：尽量手动指定需要返回的属性。若返回全部属性，可能后由于Prop.java里没有该属性名，而崩溃。
            val requestBody = requestPropsStr.toRequestBody("text/plain".toMediaType())
            method("PROPFIND", requestBody)
        }.use { response ->
            if (allowMissing && response.code == 404) return null
            checkResult(response)
            response.body.text()
        }
    }

    /**
     * 判断 Depth:0 响应中的某个条目是否就是请求目标自身（与 listFiles 排除目标项的 URL 比较规则一致：
     * scheme/规范化 host/port 相同且去尾部空段后的 pathSegments 相等，同时容忍 href 百分号编码与尾斜杠差异）。
     */
    private fun isRequestedDavTarget(entryUrl: String, targetUrl: String): Boolean {
        val requested = targetUrl.toHttpUrlOrNull() ?: return false
        val candidate = entryUrl.toHttpUrlOrNull() ?: return false
        return candidate.scheme == requested.scheme &&
            candidate.host.equals(requested.host, ignoreCase = true) &&
            candidate.port == requested.port &&
            candidate.pathSegments.dropLastWhile(String::isEmpty) ==
                requested.pathSegments.dropLastWhile(String::isEmpty)
    }

    /**
     * 解析webDav返回的xml
     */
    private fun parseBody(s: String): List<WebDavFile> {
        val list = ArrayList<WebDavFile>()
        val entries = parseWebDavEntries(s)
        val urlStr = httpUrl ?: return list
        for (entry in entries) {
            //保留 NG 原 URL 处理：href 原始转义形式用于 URL（保留保留字符转义），显示名与 urlName 才解码
            val href = entry.href
            val hrefDecode = URLDecoder.decodeForPath(href, Charsets.UTF_8)
            val fileName = URLDecoder.decodeForPath(href.removeSuffix("/").substringAfterLast("/"), Charsets.UTF_8)
            val webDavFile: WebDav
            try {
                val urlName = hrefDecode.ifEmpty {
                    url.file.replace("/", "")
                }
                val displayName = entry.displayName ?: fileName
                val contentType = entry.contentType
                val resourceType = entry.resourceType
                val size = entry.size
                val lastModify = entry.lastModify
                // Decode names for display only; reserved characters must stay escaped in URLs.
                var fullURL = NetworkUtils.getAbsoluteURL(urlStr, href)
                if (WebDavFile.isDir(contentType, resourceType) && !fullURL.endsWith("/")) {
                    fullURL += "/"
                }
                webDavFile = WebDavFile(
                    fullURL,
                    authorization,
                    displayName = displayName,
                    urlName = urlName,
                    size = size,
                    contentType = contentType,
                    resourceType = resourceType,
                    lastModify = lastModify,
                    etag = entry.etag,
                )
                list.add(webDavFile)
            } catch (e: MalformedURLException) {
                e.printOnDebug()
            }
        }
        return list
    }

    /**
     * 文件是否存在
     */
    suspend fun exists(): Boolean {
        val url = httpUrl ?: return false
        return kotlin.runCatching {
            return webDavClient.newCallResponse {
                url(url)
                addHeader("Depth", "0")
                val requestBody = EXISTS.toRequestBody("application/xml".toMediaType())
                method("PROPFIND", requestBody)
            }.use { response ->
                // 目标不存在时 WebDAV 服务器常返回外层 HTTP 207 而内部 propstat 为 404/403——只看外层 isSuccessful
                // 会误判目录已存在导致 makeAsDir 跳过 MKCOL。且 parseWebDavEntries 会跳过无 200 属性组的目标项，
                // 必须再按 URL 匹配目标自身 href，不能被同一 Multi-Status 里附带的 200 子项顶替。
                response.isSuccessful && parseWebDavEntries(response.body.string()).any {
                    isRequestedDavTarget(NetworkUtils.getAbsoluteURL(url, it.href), url)
                }
            }
        }.onFailure {
            currentCoroutineContext().ensureActive()
        }.getOrDefault(false)
    }

    /**
     * 检查用户名密码是否有效
     */
    suspend fun check(): Boolean {
        return kotlin.runCatching {
            webDavClient.newCallResponse {
                url(url)
                addHeader("Depth", "0")
                val requestBody = EXISTS.toRequestBody("application/xml".toMediaType())
                method("PROPFIND", requestBody)
            }.use { it.code != 401 }
        }.onFailure {
            currentCoroutineContext().ensureActive()
        }.getOrDefault(false)
    }

    /**
     * 根据自己的URL，在远程处创建对应的文件夹
     * @return 是否创建成功
     */
    suspend fun makeAsDir(): Boolean {
        val url = httpUrl ?: return false
        //防止报错
        return kotlin.runCatching {
            if (!exists()) {
                webDavClient.newCallResponse {
                    url(url)
                    method("MKCOL", null)
                }.use {
                    checkResult(it)
                }
            }
        }.onFailure {
            currentCoroutineContext().ensureActive()
            AppLog.put("WebDav创建目录失败\n${it.localizedMessage}", it)
        }.isSuccess
    }

    /**
     * 下载到本地
     * @param savedPath       本地的完整路径，包括最后的文件名
     * @param replaceExisting 是否替换本地的同名文件
     */
    @Throws(WebDavException::class)
    suspend fun downloadTo(savedPath: String, replaceExisting: Boolean): Unit = withContext(IO) {
        val file = File(savedPath)
        if (file.exists() && !replaceExisting) {
            return@withContext
        }
        val parentDir = file.absoluteFile.parentFile
            ?: throw WebDavException("下载目标目录无效")
        if (!parentDir.exists() && !parentDir.mkdirs()) {
            throw WebDavException("无法创建下载目标目录")
        }
        // 先写入同目录临时文件，完整下载并关闭后再替换目标文件，
        // 避免断流/取消时留下半截压缩包覆盖旧文件或被误判为已存在。
        val tempFile = File.createTempFile(".${file.name}.", ".part", parentDir)
        var completed = false
        try {
            downloadInputStream().use { byteStream ->
                FileOutputStream(tempFile).use { output ->
                    byteStream.copyTo(output)
                }
            }
            currentCoroutineContext().ensureActive()
            if (android.os.Build.VERSION.SDK_INT >= 26) {
                java.nio.file.Files.move(
                    tempFile.toPath(),
                    file.toPath(),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                )
            } else {
                if (file.exists() && !file.delete()) {
                    throw WebDavException("无法替换已存在的下载文件")
                }
                if (!tempFile.renameTo(file)) {
                    throw WebDavException("下载完成后保存文件失败")
                }
            }
            completed = true
        } finally {
            if (!completed && tempFile.exists()) {
                runCatching { tempFile.delete() }
            }
        }
    }

    /**
     * 下载文件,返回ByteArray
     */
    @Throws(WebDavException::class)
    suspend fun download(): ByteArray {
        return downloadInputStream().use {
            it.readBytes()
        }
    }

    /**
     * 上传文件
     */
    @Throws(WebDavException::class)
    suspend fun upload(localPath: String, contentType: String = DEFAULT_CONTENT_TYPE) {
        upload(File(localPath), contentType)
    }

    @Throws(WebDavException::class)
    suspend fun upload(file: File, contentType: String = DEFAULT_CONTENT_TYPE) {
        kotlin.runCatching {
            withContext(IO) {
                if (!file.exists()) throw WebDavException("文件不存在")
                // 务必注意RequestBody不要嵌套，不然上传时内容可能会被追加多余的文件信息
                val fileBody = file.asRequestBody(contentType.toMediaType())
                val url = httpUrl ?: throw WebDavException("url不能为空")
                webDavClient.newCallResponse {
                    url(url)
                    put(fileBody)
                }.use {
                    checkResult(it)
                }
            }
        }.onFailure {
            currentCoroutineContext().ensureActive()
            AppLog.put("WebDav上传失败\n${it.localizedMessage}", it)
            throw WebDavException("WebDav上传失败\n${it.localizedMessage}")
        }
    }

    @Throws(WebDavException::class)
    suspend fun upload(byteArray: ByteArray, contentType: String = DEFAULT_CONTENT_TYPE) {
        // 务必注意RequestBody不要嵌套，不然上传时内容可能会被追加多余的文件信息
        kotlin.runCatching {
            withContext(IO) {
                val fileBody = byteArray.toRequestBody(contentType.toMediaType())
                val url = httpUrl ?: throw NoStackTraceException("url不能为空")
                webDavClient.newCallResponse {
                    url(url)
                    put(fileBody)
                }.use {
                    checkResult(it)
                }
            }
        }.onFailure {
            currentCoroutineContext().ensureActive()
            AppLog.put("WebDav上传失败\n${it.localizedMessage}", it)
            throw WebDavException("WebDav上传失败\n${it.localizedMessage}")
        }
    }

    @Throws(WebDavException::class)
    suspend fun upload(uri: Uri, contentType: String = DEFAULT_CONTENT_TYPE) {
        // 务必注意RequestBody不要嵌套，不然上传时内容可能会被追加多余的文件信息
        kotlin.runCatching {
            withContext(IO) {
                val fileBody = uri.toRequestBody(contentType.toMediaType())
                val url = httpUrl ?: throw NoStackTraceException("url不能为空")
                webDavClient.newCallResponse {
                    url(url)
                    put(fileBody)
                }.use {
                    checkResult(it)
                }
            }
        }.onFailure {
            currentCoroutineContext().ensureActive()
            AppLog.put("WebDav上传失败\n${it.localizedMessage}", it)
            throw WebDavException("WebDav上传失败\n${it.localizedMessage}")
        }
    }

    @Throws(WebDavException::class)
    suspend fun downloadInputStream(): InputStream {
        val url = httpUrl ?: throw WebDavException("WebDav下载出错\nurl为空")
        val response = webDavClient.newCallResponse {
            url(url)
        }
        // checkResult 对非成功 HTTP 状态抛异常时 Response 尚未返回给调用方（不在调用方 use 内），
        // 必须在此 catch 关闭 Response 释放连接/socket；成功则把流所有权交给调用方 use。
        return try {
            checkResult(response)
            response.body.byteStream()
        } catch (e: Throwable) {
            response.close()
            throw e
        }
    }

    /** Caller owns a freshly created collection; the condition is an extra guard where supported. */
    internal suspend fun uploadBookSnapshot(uri: Uri, contentType: String) = withContext(IO) {
        val target = httpUrl ?: throw WebDavException("url不能为空")
        webDavClient.newCallResponse {
            url(target)
            header("If-None-Match", "*")
            put(uri.toRequestBody(contentType.toMediaType()))
        }.use { checkResult(it) }
    }

    /** Create a generated collection after the caller has checked its unique path is absent. */
    internal suspend fun createBookCollection() = withContext(IO) {
        val target = httpUrl ?: throw WebDavException("url不能为空")
        webDavClient.newCallResponse {
            url(target)
            method("MKCOL", null)
        }.use { response ->
            checkResult(response)
            check(response.code == 201) { "服务器未确认新建书籍目录" }
        }
    }

    /**
     * 移除文件/文件夹
     */
    suspend fun delete(): Boolean {
        val url = httpUrl ?: return false
        //防止报错
        return kotlin.runCatching {
            webDavClient.newCallResponse {
                url(url)
                method("DELETE", null)
            }.use {
                checkResult(it)
            }
        }.onFailure {
            currentCoroutineContext().ensureActive()
            AppLog.put("WebDav删除失败\n${it.localizedMessage}", it)
        }.isSuccess
    }

    /**
     * 检测返回结果是否正确
     */
    private fun checkResult(response: Response) {
        if (!response.isSuccessful) {
            val body = response.body.string()
            if (response.code == 401) {
                val headers = response.headers("WWW-Authenticate")
                val supportBasicAuth = headers.any {
                    it.startsWith("Basic", ignoreCase = true)
                }
                if (headers.isNotEmpty() && !supportBasicAuth) {
                    AppLog.put("服务器不支持BasicAuth认证")
                }
            }

            if (response.message.isNotBlank() || body.isBlank()) {
                throw WebDavException("${url}\n${response.code}:${response.message}")
            }
            val document = Jsoup.parse(body)
            val exception = document.getElementsByTag("s:exception").firstOrNull()?.text()
            val message = document.getElementsByTag("s:message").firstOrNull()?.text()
            if (exception == "ObjectNotFound") {
                throw ObjectNotFoundException(
                    message ?: "$path doesn't exist. code:${response.code}"
                )
            }
            throw WebDavException(message ?: "未知错误 code:${response.code}")
        }
    }

}
