package io.legado.app.help.http

import io.legado.app.constant.AppConst
import io.legado.app.help.CacheManager
import io.legado.app.help.config.AppConfig
import io.legado.app.help.glide.progress.ProgressManager.LISTENER
import io.legado.app.help.glide.progress.ProgressResponseBody
import io.legado.app.help.http.CookieManager.cookieJarHeader
import io.legado.app.model.ReadManga
import io.legado.app.utils.NetworkUtils
import okhttp3.ConnectionSpec
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.Credentials
import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import java.net.InetSocketAddress
import java.net.Proxy
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ThreadFactory
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

private val proxyClientCache: ConcurrentHashMap<String, OkHttpClient> by lazy {
    ConcurrentHashMap()
}

val cookieJar by lazy {
    object : CookieJar {

        override fun loadForRequest(url: HttpUrl): List<Cookie> {
            return emptyList()
        }

        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            if (cookies.isEmpty()) return
            //临时保存 书源启用cookie选项再添加到数据库
            val cookieBuilder = StringBuilder()
            cookies.forEachIndexed { index, cookie ->
                if (index > 0) cookieBuilder.append(";")
                cookieBuilder.append(cookie.name).append('=').append(cookie.value)
            }
            val domain = NetworkUtils.getSubDomain(url.toString())
            CacheManager.putMemory("${domain}_cookieJar", cookieBuilder.toString())
        }

    }
}

val okHttpClient: OkHttpClient by lazy {
    val specs = arrayListOf(
        ConnectionSpec.MODERN_TLS,
        ConnectionSpec.COMPATIBLE_TLS,
        ConnectionSpec.CLEARTEXT
    )

    val builder = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .callTimeout(60, TimeUnit.SECONDS)
        //.cookieJar(cookieJar = cookieJar)
        .sslSocketFactory(SSLHelper.unsafeSSLSocketFactory, SSLHelper.unsafeTrustManager)
        .retryOnConnectionFailure(true)
        .hostnameVerifier(SSLHelper.unsafeHostnameVerifier)
        .connectionSpecs(specs)
        .followRedirects(true)
        .followSslRedirects(true)
        .addInterceptor(OkHttpExceptionInterceptor)
        .addInterceptor { chain ->
            val request = chain.request()
            val builder = request.newBuilder()
            if (request.header(AppConst.UA_NAME) == null) {
                builder.addHeader(AppConst.UA_NAME, AppConfig.userAgent)
            } else if (request.header(AppConst.UA_NAME) == "null") {
                builder.removeHeader(AppConst.UA_NAME)
            }
            builder.addHeader("Keep-Alive", "300")
            builder.addHeader("Connection", "Keep-Alive")
            builder.addHeader("Cache-Control", "no-cache")
            chain.proceed(builder.build())
        }
        .addInterceptor(NetworkLogInterceptor)
        .addNetworkInterceptor { chain ->
            var request = chain.request()
            val enableCookieJar = request.header(cookieJarHeader) != null

            if (enableCookieJar) {
                val requestBuilder = request.newBuilder()
                requestBuilder.removeHeader(cookieJarHeader)
                request = CookieManager.loadRequest(requestBuilder.build())
            }

            val networkResponse = chain.proceed(request)

            if (enableCookieJar) {
                CookieManager.saveResponse(networkResponse)
            }
            networkResponse
        }
    if (AppConfig.addressCache.isNotEmpty()) {
        builder.dns { hostname ->
            val cachedAddress = AppConfig.addressCache[hostname]
            cachedAddress ?: Dns.SYSTEM.lookup(hostname)
        }
    }
    if (AppConfig.isCronet) {
        if (Cronet.loader?.install() == true) {
            Cronet.interceptor?.let {
                builder.addInterceptor(it)
            }
        }
    }
    builder.addInterceptor(DecompressInterceptor)
    builder.build().apply {
        val okHttpName =
            OkHttpClient::class.java.name.removePrefix("okhttp3.").removeSuffix("Client")
        val executor = dispatcher.executorService as ThreadPoolExecutor
        val threadName = "$okHttpName Dispatcher"
        executor.threadFactory = ThreadFactory { runnable ->
            Thread(runnable, threadName).apply {
                isDaemon = false
                uncaughtExceptionHandler = OkhttpUncaughtExceptionHandler
            }
        }
    }
}

val okHttpClientManga by lazy {
    okHttpClient.newBuilder().run {
        val interceptors = interceptors()
        interceptors.add(1) { chain ->
            val request = chain.request()
            val response = chain.proceed(request)
            val url = request.url.toString()
            response.newBuilder()
                .body(ProgressResponseBody(url, LISTENER, response.body))
                .build()
        }
        interceptors.add(1) { chain ->
            ReadManga.rateLimiter.withLimitBlocking {
                chain.proceed(chain.request())
            }
        }
        build()
    }
}

/**
 * 缓存代理okHttp
 */
internal data class ParsedProxy(
    val type: Proxy.Type,
    val host: String,
    val port: Int,
    val username: String?,
    val password: String?,
    val cacheKey: String,
)

private val PROXY_SCHEME_REGEX = Regex("^(https?|socks5|socks4)://", RegexOption.IGNORE_CASE)

/**
 * 解析书源 proxy 配置。支持 http(s)/socks5/socks4 前缀（大小写不限）或省略 scheme 的 host:port；
 * 认证兼容标准 user:pass@host:port 与旧版 legado 的 host:port@user@pass。
 * 无法解析时返回 null（调用方回退默认客户端），绝不抛异常崩溃网络请求。
 */
internal fun parseProxyConfig(raw: String?): ParsedProxy? {
    val s = raw?.trim().orEmpty()
    if (s.isEmpty()) return null
    var rest = s
    var isHttp = true
    val m = PROXY_SCHEME_REGEX.find(s)
    if (m != null) {
        isHttp = m.groupValues[1].lowercase().startsWith("http")
        rest = s.substring(m.range.last + 1).trim()
    }

    var hostPart: String
    var username: String? = null
    var password: String? = null
    val firstAt = rest.indexOf('@')
    if (firstAt < 0) {
        hostPart = rest
    } else {
        val lastAt = rest.lastIndexOf('@')
        if (firstAt != lastAt) {
            // 旧版格式：host:port@user@pass（只允许恰好两个 @）
            if (rest.indexOf('@', lastAt + 1) >= 0) return null
            hostPart = rest.substring(0, firstAt)
            username = rest.substring(firstAt + 1, lastAt)
            password = rest.substring(lastAt + 1)
            if (username.isNullOrEmpty() || password.isNullOrEmpty() || ':' in username) return null
        } else {
            val before = rest.substring(0, firstAt)
            val after = rest.substring(firstAt + 1)
            if (':' !in before || ':' !in after) return null
            hostPart = after
            username = before.substringBefore(':')
            password = before.substringAfter(':')
            if (username.isEmpty() || password.isEmpty()) return null
        }
    }

    hostPart = hostPart.trim().removeSuffix("/")
    if (hostPart.isEmpty() || '/' in hostPart) return null
    val host: String
    val portStr: String
    if (hostPart.startsWith('[')) {
        val close = hostPart.indexOf(']')
        if (close <= 1 || close + 1 >= hostPart.length || hostPart[close + 1] != ':') return null
        host = hostPart.substring(1, close)
        portStr = hostPart.substring(close + 2)
    } else {
        val colon = hostPart.lastIndexOf(':')
        if (colon <= 0 || colon != hostPart.indexOf(':')) return null
        host = hostPart.substring(0, colon)
        portStr = hostPart.substring(colon + 1)
    }
    val port = portStr.trim().toIntOrNull() ?: return null
    if (port !in 1..65535) return null

    fun decodeAuth(v: String): String = runCatching {
        java.net.URLDecoder.decode(v, "UTF-8")
    }.getOrDefault(v)
    val u = username?.let { decodeAuth(it) }
    val p = password?.let { decodeAuth(it) }
    val key = "${if (isHttp) "http" else "socks"}://$host:$port@${u.orEmpty()}:${p.orEmpty()}"
    return ParsedProxy(
        type = if (isHttp) Proxy.Type.HTTP else Proxy.Type.SOCKS,
        host = host,
        port = port,
        username = u,
        password = p,
        cacheKey = key,
    )
}

fun getProxyClient(proxy: String? = null): OkHttpClient {
    val parsed = parseProxyConfig(proxy)
    if (parsed == null) {
        if (!proxy.isNullOrBlank()) {
            io.legado.app.constant.AppLog.putDebug("书源代理地址格式无效，已回退默认网络: $proxy")
        }
        return okHttpClient
    }
    proxyClientCache[parsed.cacheKey]?.let {
        return it
    }
    val builder = okHttpClient.newBuilder()
    builder.proxy(Proxy(parsed.type, InetSocketAddress(parsed.host, parsed.port)))
    val username = parsed.username
    val password = parsed.password
    if (!username.isNullOrEmpty() && !password.isNullOrEmpty()) {
        builder.proxyAuthenticator { _, response -> //设置代理服务器账号密码
            var prior = response.priorResponse
            var count = 1
            while (prior != null) {
                count++
                prior = prior.priorResponse
            }
            if (count >= 3) return@proxyAuthenticator null
            val credential: String = Credentials.basic(username, password)
            response.request.newBuilder()
                .header("Proxy-Authorization", credential)
                .build()
        }
    }
    val proxyClient = builder.build()
    proxyClientCache[parsed.cacheKey] = proxyClient
    return proxyClient
}
