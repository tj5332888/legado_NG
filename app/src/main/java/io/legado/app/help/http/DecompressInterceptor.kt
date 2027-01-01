package io.legado.app.help.http

import okhttp3.Interceptor
import okhttp3.Response
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.asResponseBody
import okhttp3.internal.http.promisesBody
import okio.buffer
import okio.source
import java.io.BufferedInputStream
import java.util.zip.GZIPInputStream
import java.util.zip.Inflater
import java.util.zip.InflaterInputStream

object DecompressInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val requestBuilder = request.newBuilder()

        var transparentDecompress = false
        if (request.header("Accept-Encoding") == null && request.header("Range") == null) {
            transparentDecompress = true
            requestBuilder.header("Accept-Encoding", "gzip, deflate")
        }

        val response = chain.proceed(requestBuilder.build())
        val body = response.body

        if (!transparentDecompress || !response.promisesBody() || body == ResponseBody.EMPTY) {
            return response
        }

        val encoding = response.header("Content-Encoding")?.lowercase()
        if (encoding != "gzip" && encoding != "deflate") return response

        return try {
            val source = when (encoding) {
                "gzip" -> GZIPInputStream(body.byteStream()).source().buffer()
                // RFC 7230/1950：HTTP deflate 标准是带 zlib 头的格式（Inflater nowrap=false）；
                // 部分服务器错发无 zlib 头的裸 deflate——按前两字节 RFC1950 头校验自动识别两种格式。
                else -> deflateInputStream(body.byteStream()).source().buffer()
            }
            response.newBuilder()
                .removeHeader("Content-Encoding")
                .removeHeader("Content-Length")
                .body(source.asResponseBody(body.contentType(), -1))
                .build()
        } catch (error: Throwable) {
            body.close()
            throw error
        }
    }

    internal fun deflateInputStream(stream: java.io.InputStream): InflaterInputStream {
        val marked = if (stream.markSupported()) stream else BufferedInputStream(stream, 8192)
        marked.mark(4)
        val first = marked.read()
        val second = marked.read()
        marked.reset()

        val zlibWrapped = first >= 0 && second >= 0 &&
            (first and 0x0F) == 8 && (first ushr 4) <= 7 &&
            ((first shl 8) or second) % 31 == 0 &&
            (second and 0x20) == 0
        return if (zlibWrapped) {
            InflaterInputStream(marked, Inflater(false))
        } else {
            InflaterInputStream(marked, Inflater(true))
        }
    }
}
