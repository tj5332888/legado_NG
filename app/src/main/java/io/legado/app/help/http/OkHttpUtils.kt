package io.legado.app.help.http

import io.legado.app.utils.EncodingDetect
import io.legado.app.utils.GSON
import io.legado.app.utils.Utf8BomUtils
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.asResponseBody
import okhttp3.internal.http.RealResponseBody
import okio.buffer
import okio.source
import java.io.File
import java.io.IOException
import java.nio.charset.Charset
import java.util.Locale
import java.util.zip.GZIPInputStream
import java.util.zip.Inflater
import java.util.zip.InflaterInputStream
import java.util.zip.ZipInputStream
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

suspend fun OkHttpClient.newCallResponse(
    retry: Int = 0,
    builder: Request.Builder.() -> Unit
): Response {
    val requestBuilder = Request.Builder()
    requestBuilder.apply(builder)
    // retry 表示首次失败后的额外重试次数；负数按 0 处理避免空循环触发 response!! NPE。
    val maxRetry = retry.coerceAtLeast(0)
    for (i in 0..maxRetry) {
        val response = newCall(requestBuilder.build()).await()
        if (response.isSuccessful || i == maxRetry) {
            return response
        }
        // 非成功且还要重试的响应不会返回给调用方，重试前必须 close 释放底层连接供下一请求复用
        response.close()
    }
    throw IllegalStateException("Unreachable")
}

suspend fun OkHttpClient.newCallResponseBody(
    retry: Int = 0,
    builder: Request.Builder.() -> Unit
): ResponseBody {
    return newCallResponse(retry, builder).body
}

suspend fun OkHttpClient.newCallStrResponse(
    retry: Int = 0,
    builder: Request.Builder.() -> Unit
): StrResponse {
    return newCallResponse(retry, builder).let {
        StrResponse(it, it.body.text())
    }
}

suspend fun Call.await(): Response = suspendCancellableCoroutine { block ->

    block.invokeOnCancellation {
        cancel()
    }

    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            block.resumeWithException(e)
        }

        override fun onResponse(call: Call, response: Response) {
            // 协程若已取消（或恢复后尚未消费即被取消），onCancellation 兜底关闭 response，
            // 防止取消竞态下迟到的响应被静默丢弃而泄漏底层连接与响应流。
            block.resume(response, onCancellation = { _, resp, _ -> resp.close() })
        }
    })

}

private fun safeCharset(name: String?): Charset? {
    if (name.isNullOrBlank()) return null
    return runCatching { Charset.forName(name.trim()) }.getOrNull()
}

fun ResponseBody.text(encode: String? = null): String {
    val responseBytes = Utf8BomUtils.removeUTF8BOM(bytes())

    // 显式指定编码（书源 charset 规则）：容忍首尾空格，非法/不支持编码名回退继续探测而不是抛异常中断请求
    safeCharset(encode)?.let { return String(responseBytes, it) }

    //根据http头判断
    contentType()?.charset()?.let { charset ->
        return String(responseBytes, charset)
    }

    //根据内容判断：getHtmlEncode 优先返回网页 <meta charset> 原样字符串，网页标签笔误（如 uft-8）不可直接 forName
    val htmlGuess = EncodingDetect.getHtmlEncode(responseBytes)
    safeCharset(htmlGuess)?.let { return String(responseBytes, it) }

    // meta 声明编码非法时回退 ICU 字节探测，最后兜底 UTF-8
    safeCharset(EncodingDetect.getEncode(responseBytes))?.let { return String(responseBytes, it) }
    return String(responseBytes, Charsets.UTF_8)
}

/**
 * 当请求显式携带 Accept-Encoding（透明解压已被关闭）而响应仍为 gzip/deflate 时解压文本正文，
 * 避免订阅网页把压缩字节按字符解码。分段、HEAD、204/206/304 与多段编码不处理，防止重复解压。
 */
internal fun Response.decompressForText(): Response {
    if (request.header("Accept-Encoding") == null ||
        request.method == "HEAD" ||
        request.header("Range") != null ||
        code == 204 || code == 206 || code == 304 ||
        header("Content-Range") != null
    ) {
        return this
    }
    val encodings = headers("Content-Encoding").map { it.trim().lowercase(Locale.ROOT) }
    if (encodings.size != 1) return this
    val rawBody = body ?: return this
    val source = when (encodings.first()) {
        "gzip", "x-gzip" -> GZIPInputStream(rawBody.byteStream()).source().buffer()
        "deflate" -> DecompressInterceptor.deflateInputStream(rawBody.byteStream()).source().buffer()
        else -> return this
    }
    return newBuilder()
        .removeHeader("Content-Encoding")
        .removeHeader("Content-Length")
        .body(source.asResponseBody(rawBody.contentType(), -1))
        .build()
}

fun ResponseBody.decompressed(): ResponseBody {
    // Content-Type 可能带参数（application/zip;...）或使用 Windows/IIS 常见的 application/x-zip-compressed
    val mime = contentType()?.let { "${it.type}/${it.subtype}".lowercase(Locale.ROOT) }
    if (mime != "application/zip" && mime != "application/x-zip-compressed") {
        return this
    }
    val source = ZipInputStream(byteStream()).apply {
        try {
            nextEntry
        } catch (e: Exception) {
            close()
            throw e
        }
    }.source().buffer()
    return RealResponseBody(null, -1, source)
}

fun Request.Builder.addHeaders(headers: Map<String, String>) {
    headers.forEach {
        addHeader(it.key, it.value)
    }
}

fun Request.Builder.networkLogSource(source: String?) {
    tag(NetworkLog.SourceLabel::class.java, NetworkLog.sourceLabel(source))
}

fun Request.Builder.get(url: String, queryMap: Map<String, String>, encoded: Boolean = false) {
    val httpBuilder = url.toHttpUrl().newBuilder()
    queryMap.forEach {
        if (encoded) {
            httpBuilder.addEncodedQueryParameter(it.key, it.value)
        } else {
            httpBuilder.addQueryParameter(it.key, it.value)
        }
    }
    url(httpBuilder.build())
}

fun Request.Builder.get(url: String, encodedQuery: String?) {
    val httpBuilder = url.toHttpUrl().newBuilder()
    httpBuilder.encodedQuery(encodedQuery)
    url(httpBuilder.build())
}

private val formContentType = "application/x-www-form-urlencoded".toMediaType()

fun Request.Builder.postForm(encodedForm: String) {
    post(encodedForm.toRequestBody(formContentType))
}

@Suppress("unused")
fun Request.Builder.postForm(form: Map<String, String>, encoded: Boolean = false) {
    val formBody = FormBody.Builder()
    form.forEach {
        if (encoded) {
            formBody.addEncoded(it.key, it.value)
        } else {
            formBody.add(it.key, it.value)
        }
    }
    post(formBody.build())
}

fun Request.Builder.postMultipart(type: String?, form: Map<String, Any>) {
    val multipartBody = MultipartBody.Builder()
    type?.let {
        multipartBody.setType(type.toMediaType())
    }
    form.forEach {
        when (val value = it.value) {
            is Map<*, *> -> {
                val fileName = value["fileName"] as String
                val file = value["file"]
                val mediaType = (value["contentType"] as? String)?.toMediaType()
                val requestBody = when (file) {
                    is File -> {
                        file.asRequestBody(mediaType)
                    }

                    is ByteArray -> {
                        file.toRequestBody(mediaType)
                    }

                    is String -> {
                        file.toRequestBody(mediaType)
                    }

                    else -> {
                        GSON.toJson(file).toRequestBody(mediaType)
                    }
                }
                multipartBody.addFormDataPart(it.key, fileName, requestBody)
            }

            else -> multipartBody.addFormDataPart(it.key, it.value.toString())
        }
    }
    post(multipartBody.build())
}

fun Request.Builder.postJson(json: String?) {
    json?.let {
        val requestBody = json.toRequestBody("application/json; charset=UTF-8".toMediaType())
        post(requestBody)
    }
}
