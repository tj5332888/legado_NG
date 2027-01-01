package io.legado.app.help.ai

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.jsoup.Jsoup
import java.io.IOException
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.time.LocalDate
import java.util.Base64
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * dsh-free-search 免 Key 引擎在 NG 的原生实现（请求参数、URL 解包、反无关结果过滤与多引擎回退均对齐
 * dsh-free-search `lib/engines` 目录 和 `lib/engines/shared.js`）：
 * - DDG HTML / DDG Lite：HTML 搜索解析 + `uddg=` 跳转参数解包 + 反爬验证页识别；
 * - Bing HTML：`b_algo` 块解析 + `bing.com/ck/a` 的 `u=` base64url 解包 + 无关缓存 SERP 相关性过滤（不重试空 SERP）；
 * - AnySearch：匿名免费档（可选 Key；Key 被 401/403 拒绝时自动忽略改走匿名档）；
 * - SearXNG：公共实例故障转移或自定义逗号分隔实例列表（可选 Bearer Token）；
 * - 免费聚合：DuckDuckGo → Bing → AnySearch → SearXNG → Exa 匿名 MCP 顺序回退，相关性检查 + URL 去重；
 * - 网页抓取（read_web_url）：免 Key 直接抓取公开网页并用 Jsoup 抽取正文。
 */
internal object AiFreeSearchEngine {
    const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Safari/537.36"
    const val DDG_HTML_URL = "https://html.duckduckgo.com/html/"
    const val DDG_LITE_URL = "https://lite.duckduckgo.com/lite/"
    const val BING_URL = "https://www.bing.com/search"
    const val ANYSEARCH_URL = "https://api.anysearch.com/v1/search"
    const val EXA_MCP_URL = "https://mcp.exa.ai/mcp?dynamicHighlights=true"
    val DEFAULT_SEARXNG_INSTANCES = listOf(
        "https://opnxng.com",
        "https://priv.au",
        "https://searx.be",
        "https://searx.tiekoetter.com",
        "https://search.inetol.net",
        "https://paulgo.io",
    )

    const val MAX_BODY_BYTES = 4L * 1024 * 1024
    const val MAX_PAGE_CHARS = 100_000
    val antiBotRegex = Regex("anomaly|captcha|unusual traffic|robot check", RegexOption.IGNORE_CASE)
    private val uddgRegex = Regex("uddg=([^&]+)")
    private val bingCkRegex = Regex("^https?://(www\\.)?bing\\.com/ck/a", RegexOption.IGNORE_CASE)
    private val hanRunRegex = Regex("[\\u4e00-\\u9fff]+")
    private val hanCharRegex = Regex("[\\u4e00-\\u9fff]")
    private val nonAsciiWordRegex = Regex("[^a-z0-9]+")
    private val rateLimitTextRegex = Regex(
        "\\b(?:hit|exceeded|reached)\\b[\\s\\S]{0,40}\\brate limit\\b|free mcp rate limit|too many requests",
        RegexOption.IGNORE_CASE,
    )

    data class SearchOutcome(
        val hits: List<AiExternalSearchHit>,
        val engineLabel: String,
        val status: Int,
        val body: String,
    )

    data class FetchOutcome(
        val status: Int,
        val body: String,
        val page: AiExternalWebPage,
    )

    // ---------- Pure parsers & helpers ----------

    fun extractDdgUrl(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val m = uddgRegex.find(raw)
        if (m != null) {
            // decodeURIComponent 语义：把 + 先转义，避免把 URL 中字面 + 变成空格
            val encoded = m.groupValues[1]
            return runCatching { URLDecoder.decode(encoded.replace("+", "%2B"), StandardCharsets.UTF_8.name()) }
                .getOrDefault(encoded)
        }
        if (raw.startsWith("//")) return "https:$raw"
        return raw
    }

    fun extractBingUrl(href: String): String {
        val clean = href.replace("&amp;", "&")
        if (!bingCkRegex.containsMatchIn(clean)) return clean
        val u = clean.toHttpUrlOrNull()?.queryParameter("u") ?: return clean
        val b64 = if (u.startsWith("a1")) u.substring(2) else u
        val normalized = b64.replace('-', '+').replace('_', '/')
        val padded = normalized + "=".repeat((4 - normalized.length % 4) % 4)
        val decoded = runCatching {
            String(Base64.getDecoder().decode(padded), Charsets.UTF_8)
        }.getOrNull() ?: return clean
        return if (decoded.startsWith("http://", ignoreCase = true) ||
            decoded.startsWith("https://", ignoreCase = true)
        ) decoded else clean
    }

    fun dedupeHits(hits: List<AiExternalSearchHit>, limit: Int): List<AiExternalSearchHit> {
        val seen = HashSet<String>()
        val out = ArrayList<AiExternalSearchHit>()
        for (hit in hits) {
            val url = hit.url ?: continue
            if (seen.add(url)) out.add(hit)
            if (out.size >= limit) break
        }
        return out
    }

    private fun toHit(
        urlRaw: String?,
        title: String,
        snippet: String,
        site: String = "",
        date: LocalDate? = null,
    ): AiExternalSearchHit? {
        val url = urlRaw?.webUrl() ?: return null
        val snip = snippet.trim().take(300)
        return AiExternalSearchHit(
            address = url,
            url = url,
            title = title.trim(),
            snippet = snip,
            summary = snip,
            siteName = site.trim(),
            publishedDate = date,
        )
    }

    fun parseDdgHtml(html: String, limit: Int): List<AiExternalSearchHit> {
        val doc = Jsoup.parse(html)
        val hits = doc.select("a.result__a").mapNotNull { a ->
            val url = extractDdgUrl(a.attr("href")) ?: return@mapNotNull null
            val block = a.closest("div.result")
            val snippet = block?.selectFirst(".result__snippet")?.text().orEmpty()
            toHit(url, a.text(), snippet)
        }
        return dedupeHits(hits, limit)
    }

    fun parseDdgLiteHtml(html: String, limit: Int): List<AiExternalSearchHit> {
        val doc = Jsoup.parse(html)
        val links = doc.select("a.result-link")
        val snippets = doc.select(".result-snippet")
        val hits = ArrayList<AiExternalSearchHit>()
        for (i in links.indices) {
            val a = links[i]
            val url = extractDdgUrl(a.attr("href")) ?: continue
            val snippet = snippets.getOrNull(i)?.text().orEmpty()
            toHit(url, a.text(), snippet)?.let(hits::add)
        }
        return dedupeHits(hits, limit)
    }

    fun parseBingHtml(html: String, limit: Int): List<AiExternalSearchHit> {
        val doc = Jsoup.parse(html)
        val hits = doc.select("li.b_algo").mapNotNull { block ->
            val a = block.selectFirst("h2 a") ?: return@mapNotNull null
            val url = extractBingUrl(a.attr("href"))
            val snippet = (block.selectFirst(".b_caption p") ?: block.selectFirst("p"))?.text().orEmpty()
            val title = (block.selectFirst("h2")?.text() ?: a.text()).trim()
            toHit(url, title, snippet, site = runCatching { url.toHttpUrlOrNull()?.host.orEmpty() }.getOrDefault(""))
        }
        return dedupeHits(hits, limit)
    }

    fun parseAnysearchJson(payload: JsonObject, limit: Int): List<AiExternalSearchHit> {
        val code = payload.get("code")?.let { runCatching { it.asInt }.getOrNull() } ?: -1
        if (code != 0) throw AiExternalSearchException(AiExternalSearchFailure.REMOTE)
        val results = payload.getAsJsonObject("data")?.getAsJsonArray("results") ?: return emptyList()
        val hits = results.mapNotNull { el ->
            if (!el.isJsonObject) return@mapNotNull null
            val obj = el.asJsonObject
            toHit(obj.searchText("url"), obj.searchText("title"), obj.searchText("snippet"))
        }
        return dedupeHits(hits, limit)
    }

    fun parseSearxngJson(payload: JsonObject, limit: Int): List<AiExternalSearchHit> {
        val results = payload.getAsJsonArray("results") ?: return emptyList()
        val hits = results.mapNotNull { el ->
            if (!el.isJsonObject) return@mapNotNull null
            val obj = el.asJsonObject
            val urlStr = obj.searchText("url")
            val site = obj.searchText("engine")
            toHit(
                urlStr, obj.searchText("title"), obj.searchText("content"),
                site = site.ifBlank { runCatching { urlStr.toHttpUrlOrNull()?.host.orEmpty() }.getOrDefault("") },
            )
        }
        return dedupeHits(hits, limit)
    }

    fun parseExaMcpText(text: String, limit: Int): List<AiExternalSearchHit> {
        var json: JsonObject? = null
        for (line in text.lineSequence()) {
            val trimmed = line.trimEnd('\r')
            if (trimmed.startsWith("data:")) {
                val candidate = trimmed.substring(5).trim()
                val parsed = runCatching { JsonParser.parseString(candidate) }.getOrNull()
                if (parsed != null && parsed.isJsonObject) {
                    json = parsed.asJsonObject
                    break
                }
            }
        }
        if (json == null) {
            val direct = runCatching { JsonParser.parseString(text) }.getOrNull()
            if (direct != null && direct.isJsonObject) json = direct.asJsonObject
        }
        if (json == null || json.get("error")?.let { !it.isJsonNull } == true) {
            throw AiExternalSearchException(AiExternalSearchFailure.REMOTE)
        }
        val result = json.getAsJsonObject("result") ?: throw AiExternalSearchException(AiExternalSearchFailure.RESPONSE)
        val content = result.getAsJsonArray("content")
        val textBlocks = content?.mapNotNull { el ->
            if (!el.isJsonObject) return@mapNotNull null
            val obj = el.asJsonObject
            if (obj.searchText("type") == "text") obj.searchText("text") else null
        }?.joinToString("\n").orEmpty()
        val isRateLimit = rateLimitTextRegex.containsMatchIn(textBlocks)
        if (result.get("isError")?.let { runCatching { it.asBoolean }.getOrDefault(false) } == true) {
            throw AiExternalSearchException(
                if (isRateLimit) AiExternalSearchFailure.RATE_LIMIT else AiExternalSearchFailure.REMOTE,
                if (isRateLimit) 429 else null,
            )
        }
        val sources = ArrayList<AiExternalSearchHit>()
        val blocks = textBlocks.split(Regex("\n(?=Title:)"))
        for (block in blocks) {
            val url = Regex("^URL: (\\S+)$", RegexOption.MULTILINE).find(block)?.groupValues?.get(1) ?: continue
            val title = Regex("^Title: (.+)$", RegexOption.MULTILINE).find(block)?.groupValues?.get(1).orEmpty()
            val published = Regex("^Published: (.+)$", RegexOption.MULTILINE).find(block)?.groupValues?.get(1).orEmpty()
            val hlSection = block.split(Regex("^Highlights:$", RegexOption.MULTILINE)).getOrNull(1).orEmpty()
            val highlights = hlSection.lineSequence()
                .map(String::trim)
                .filter { it.isNotEmpty() && !it.startsWith("...") }
                .take(3)
                .joinToString(" ")
            val date = published.trim().takeIf { Regex("^\\d{4}-\\d{2}-\\d{2}").containsMatchIn(it) }
                ?.let { runCatching { LocalDate.parse(it.take(10)) }.getOrNull() }
            toHit(
                url, title.ifBlank { url }, highlights,
                site = runCatching { url.toHttpUrlOrNull()?.host.orEmpty() }.getOrDefault(""),
                date = date,
            )?.let(sources::add)
        }
        val unique = dedupeHits(sources, limit)
        if (unique.isEmpty() && isRateLimit) {
            throw AiExternalSearchException(AiExternalSearchFailure.RATE_LIMIT, 429)
        }
        return unique
    }

    fun queryOverlapTokens(query: String): List<String> {
        val tokens = LinkedHashSet<String>()
        for (m in hanRunRegex.findAll(query)) {
            val run = m.value
            if (run.length == 2) tokens.add(run)
            for (i in 0 until run.length - 1) tokens.add(run.substring(i, i + 2))
        }
        for (word in query.lowercase(Locale.ROOT).split(nonAsciiWordRegex)) {
            if (word.length >= 2) tokens.add(word)
        }
        return tokens.toList()
    }

    /** 对齐 dsh-free-search `looksRelevant`：剔除与查询几乎无词面重叠的无关缓存 SERP。 */
    fun looksRelevant(query: String, sources: List<AiExternalSearchHit>): Boolean {
        val tokens = queryOverlapTokens(query)
        if (tokens.isEmpty()) return true
        val strong = tokens.filterNot { t -> t.all { it.isDigit() } }
        val usable = strong.ifEmpty { tokens }
        val titleStrong = strong.filter { t -> hanCharRegex.containsMatchIn(t) || t.length >= 4 }
        val titleTokens = titleStrong.ifEmpty { usable }
        val matched = HashSet<String>()
        val titleMatched = HashSet<String>()
        var relevant = 0
        for (source in sources) {
            val title = source.title.lowercase(Locale.ROOT)
            val hay = "$title ${source.snippet} ${source.summary} ${source.url.orEmpty()}".lowercase(Locale.ROOT)
            val hits = usable.filter { t -> hay.contains(t.lowercase(Locale.ROOT)) }
            if (hits.isNotEmpty()) {
                relevant += 1
                matched.addAll(hits)
                for (hit in titleTokens) {
                    if (title.contains(hit.lowercase(Locale.ROOT))) titleMatched.add(hit)
                }
            }
        }
        val enoughSources = relevant >= maxOf(1, (sources.size + 2) / 3)
        val enoughTokens = matched.size >= minOf(2, usable.size) || matched.size.toDouble() / usable.size >= 0.5
        return enoughSources && enoughTokens && titleMatched.isNotEmpty()
    }

    fun parseReadablePage(requestUrl: String, finalUrl: String, html: String): AiExternalWebPage {
        val doc = Jsoup.parse(html, finalUrl)
        val title = doc.title().trim()
        doc.select("script, style, noscript, svg, nav, header, footer, iframe, form, canvas").remove()
        val paragraphs = doc.select("p, h1, h2, h3, h4, h5, li, pre").map { it.text().trim() }.filter { it.isNotEmpty() }
        val rawText = if (paragraphs.isNotEmpty()) paragraphs.joinToString("\n\n") else doc.body()?.text().orEmpty()
        val text = rawText.replace(Regex("\\n{3,}"), "\n\n").trim()
        if (text.isBlank()) throw AiExternalSearchException(AiExternalSearchFailure.NO_PAGE)
        val safeFinal = finalUrl.webUrl() ?: requestUrl
        return AiExternalWebPage(
            source = AiWebSource(safeFinal, title.take(240).ifEmpty { safeFinal }),
            text = text,
            truncated = false,
        )
    }
}

/** 执行器：单引擎直连或免费聚合自动回退，以及免 Key 网页抓取。 */
internal class AiFreeSearchRunner(private val baseClient: OkHttpClient) {
    private val httpClient: OkHttpClient by lazy {
        baseClient.newBuilder()
            .followRedirects(true)
            .retryOnConnectionFailure(true)
            .build()
    }

    private val searxngClient: OkHttpClient by lazy {
        httpClient.newBuilder().callTimeout(8, TimeUnit.SECONDS).build()
    }

    suspend fun execute(
        service: AiExternalSearchService,
        tool: AiExternalSearchTool,
        input: String,
    ): List<AiExternalWebPage> {
        val value = validateInput(service, tool, input)
        return when (tool) {
            AiExternalSearchTool.SEARCH -> {
                val outcome = search(service, value, service.chatResultCount)
                outcome.hits.asSequence()
                    .mapNotNull { hit ->
                        val url = hit.url ?: return@mapNotNull null
                        AiExternalWebPage(
                            AiWebSource(url, hit.title.take(240).ifEmpty { url }),
                            hit.summary.ifBlank { hit.snippet }.take(1600),
                        )
                    }
                    .distinctBy { it.source.url }
                    .take(service.chatResultCount)
                    .toList()
            }
            AiExternalSearchTool.READ_LINK -> {
                val page = fetch(value).page
                listOf(page.copy(text = page.text.take(AiFreeSearchEngine.MAX_PAGE_CHARS)))
            }
        }
    }

    suspend fun searchForDebug(
        service: AiExternalSearchService,
        query: String,
    ): AiExternalSearchDebugResult<List<AiExternalSearchHit>> {
        val started = System.nanoTime()
        var response: AiExternalSearchDebugResponse? = null
        return try {
            val value = validateInput(service, AiExternalSearchTool.SEARCH, query)
            val outcome = search(service, value, service.resultCount.coerceIn(service.resultCountRange))
            response = AiExternalSearchDebugResponse(outcome.status, outcome.body, truncated = false)
            AiExternalSearchDebugResult(elapsedMs(started), response, data = outcome.hits)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: AiExternalSearchException) {
            AiExternalSearchDebugResult(elapsedMs(started), response, error = error)
        } catch (_: IOException) {
            AiExternalSearchDebugResult(
                elapsedMs(started),
                response,
                error = AiExternalSearchException(AiExternalSearchFailure.NETWORK),
            )
        }
    }

    suspend fun fetchForDebug(
        service: AiExternalSearchService,
        url: String,
    ): AiExternalSearchDebugResult<AiExternalWebPage> {
        val started = System.nanoTime()
        var response: AiExternalSearchDebugResponse? = null
        return try {
            val value = validateInput(service, AiExternalSearchTool.READ_LINK, url)
            val outcome = fetch(value)
            response = AiExternalSearchDebugResponse(outcome.status, outcome.body, truncated = false)
            AiExternalSearchDebugResult(elapsedMs(started), response, data = outcome.page)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: AiExternalSearchException) {
            AiExternalSearchDebugResult(elapsedMs(started), response, error = error)
        } catch (_: IOException) {
            AiExternalSearchDebugResult(
                elapsedMs(started),
                response,
                error = AiExternalSearchException(AiExternalSearchFailure.NO_PAGE),
            )
        }
    }

    private fun elapsedMs(startedNanos: Long): Long = (System.nanoTime() - startedNanos) / 1_000_000L

    private fun validateInput(service: AiExternalSearchService, tool: AiExternalSearchTool, input: String): String {
        val key = service.apiKey.trim()
        if (key.isNotEmpty() && key.any { it !in '!'..'~' }) {
            throw AiExternalSearchException(AiExternalSearchFailure.INVALID_KEY)
        }
        val text = input.trim()
        when (tool) {
            AiExternalSearchTool.SEARCH -> {
                val limit = service.provider.maxQueryLength
                if (text.codePointCount(0, text.length) !in 1..limit) {
                    throw AiExternalSearchException(AiExternalSearchFailure.INVALID_QUERY, maxQueryLength = limit)
                }
                return text
            }
            AiExternalSearchTool.READ_LINK -> {
                return text.webUrl() ?: throw AiExternalSearchException(AiExternalSearchFailure.INVALID_URL)
            }
        }
    }

    suspend fun search(
        service: AiExternalSearchService,
        query: String,
        count: Int,
    ): AiFreeSearchEngine.SearchOutcome = when (service.provider) {
        AiExternalSearchProvider.DDG -> searchDdg(query, count, lite = false)
        AiExternalSearchProvider.DDG_LITE -> searchDdg(query, count, lite = true)
        AiExternalSearchProvider.BING -> searchBing(query, count)
        AiExternalSearchProvider.ANYSEARCH -> searchAnysearch(service, query, count)
        AiExternalSearchProvider.SEARXNG -> searchSearxng(service, query, count)
        else -> searchChain(service, query, count)
    }

    private suspend fun searchChain(
        service: AiExternalSearchService,
        query: String,
        count: Int,
    ): AiFreeSearchEngine.SearchOutcome {
        val steps: List<suspend () -> AiFreeSearchEngine.SearchOutcome> = listOf(
            { searchDdg(query, count, lite = false) },
            { searchBing(query, count) },
            { searchAnysearch(service, query, count) },
            { searchSearxng(service, query, count) },
            { searchExaMcp(query, count) },
        )
        var lastError: AiExternalSearchException? = null
        for (step in steps) {
            currentCoroutineContext().ensureActive()
            try {
                val outcome = step()
                if (outcome.hits.isNotEmpty() && AiFreeSearchEngine.looksRelevant(query, outcome.hits)) {
                    return outcome
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: AiExternalSearchException) {
                lastError = error
            } catch (_: Exception) {
                lastError = AiExternalSearchException(AiExternalSearchFailure.NETWORK)
            }
        }
        throw lastError ?: AiExternalSearchException(AiExternalSearchFailure.RESPONSE)
    }

    private suspend fun searchDdg(
        query: String,
        count: Int,
        lite: Boolean,
    ): AiFreeSearchEngine.SearchOutcome {
        val base = if (lite) AiFreeSearchEngine.DDG_LITE_URL else AiFreeSearchEngine.DDG_HTML_URL
        val url = (base.toHttpUrlOrNull() ?: error("invalid DDG base")).newBuilder()
            .addQueryParameter("q", query)
            .addQueryParameter("adlt", "-1")
            .build()
        val (status, body) = getHtml(url.toString(), isDdg = true)
        val rawHits = if (lite) AiFreeSearchEngine.parseDdgLiteHtml(body, count)
        else AiFreeSearchEngine.parseDdgHtml(body, count)
        val filtered = if (rawHits.isNotEmpty() && AiFreeSearchEngine.looksRelevant(query, rawHits)) rawHits else emptyList()
        return AiFreeSearchEngine.SearchOutcome(filtered, if (lite) "DuckDuckGo Lite" else "DuckDuckGo", status, body)
    }

    private suspend fun searchBing(query: String, count: Int): AiFreeSearchEngine.SearchOutcome {
        val url = (AiFreeSearchEngine.BING_URL.toHttpUrlOrNull() ?: error("invalid Bing base")).newBuilder()
            .addQueryParameter("q", query)
            .addQueryParameter("adlt", "off")
            .build()
        val (status, body) = getHtml(url.toString(), isDdg = false)
        val rawHits = AiFreeSearchEngine.parseBingHtml(body, count)
        val filtered = if (rawHits.isNotEmpty() && AiFreeSearchEngine.looksRelevant(query, rawHits)) rawHits else emptyList()
        return AiFreeSearchEngine.SearchOutcome(filtered, "Bing", status, body)
    }

    private suspend fun searchAnysearch(
        service: AiExternalSearchService,
        query: String,
        count: Int,
    ): AiFreeSearchEngine.SearchOutcome {
        val bodyJson = JsonObject().apply {
            addProperty("query", query)
            addProperty("max_results", count)
        }.toString()
        val key = service.apiKey.trim()
        var (status, body) = postJson(AiFreeSearchEngine.ANYSEARCH_URL, bodyJson, key)
        // 对齐插件：配置的 Key 被 401/403 拒绝时忽略它改走免费匿名档重试一次
        if ((status == 401 || status == 403) && key.isNotEmpty()) {
            val second = postJson(AiFreeSearchEngine.ANYSEARCH_URL, bodyJson, "")
            status = second.first
            body = second.second
        }
        if (status !in 200..299) throw httpFailure(status)
        val payload = runCatching { JsonParser.parseString(body) }.getOrNull()
            ?.takeIf { it.isJsonObject }?.asJsonObject
            ?: throw AiExternalSearchException(AiExternalSearchFailure.RESPONSE, status)
        val hits = AiFreeSearchEngine.parseAnysearchJson(payload, count)
        val filtered = if (hits.isNotEmpty() && AiFreeSearchEngine.looksRelevant(query, hits)) hits else emptyList()
        return AiFreeSearchEngine.SearchOutcome(filtered, "AnySearch", status, body)
    }

    private suspend fun searchSearxng(
        service: AiExternalSearchService,
        query: String,
        count: Int,
    ): AiFreeSearchEngine.SearchOutcome {
        val custom = service.customInstances
            .split(Regex("[,，\\s]+"))
            .map { it.trim().trimEnd('/') }
            .filter { (it.startsWith("http://") || it.startsWith("https://")) && it.toHttpUrlOrNull() != null }
            .distinct()
        val instances = custom.ifEmpty { AiFreeSearchEngine.DEFAULT_SEARXNG_INSTANCES }
        var lastStatus: Int? = null
        for (base in instances) {
            currentCoroutineContext().ensureActive()
            val url = (base.toHttpUrlOrNull() ?: continue).newBuilder()
                .addPathSegment("search")
                .addQueryParameter("q", query)
                .addQueryParameter("format", "json")
                .build()
            try {
                val (status, body) = getJsonWith(searxngClient, url.toString(), service.apiKey.trim())
                lastStatus = status
                if (status !in 200..299) continue
                val payload = runCatching { JsonParser.parseString(body) }.getOrNull()
                    ?.takeIf { it.isJsonObject }?.asJsonObject ?: continue
                val hits = AiFreeSearchEngine.parseSearxngJson(payload, count)
                if (hits.isNotEmpty() && AiFreeSearchEngine.looksRelevant(query, hits)) {
                    return AiFreeSearchEngine.SearchOutcome(hits, "SearXNG (${url.host})", status, body)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                lastStatus = lastStatus ?: 0
            }
        }
        throw AiExternalSearchException(AiExternalSearchFailure.REMOTE, lastStatus?.takeIf { it > 0 })
    }

    private suspend fun searchExaMcp(query: String, count: Int): AiFreeSearchEngine.SearchOutcome {
        val bodyJson = JsonObject().apply {
            addProperty("jsonrpc", "2.0")
            addProperty("id", System.currentTimeMillis())
            addProperty("method", "tools/call")
            add("params", JsonObject().apply {
                addProperty("name", "web_search_exa")
                add("arguments", JsonObject().apply {
                    addProperty("query", query)
                    addProperty("numResults", count)
                })
            })
        }.toString()
        val request = Request.Builder()
            .url(AiFreeSearchEngine.EXA_MCP_URL)
            .header("User-Agent", AiFreeSearchEngine.USER_AGENT)
            .header("Content-Type", "application/json")
            .header("Accept", "application/json, text/event-stream")
            .post(bodyJson.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()
        val (status, body) = executeBlocking(httpClient, request)
        if (status == 429) throw AiExternalSearchException(AiExternalSearchFailure.RATE_LIMIT, 429)
        if (status !in 200..299) throw AiExternalSearchException(AiExternalSearchFailure.REMOTE, status)
        val hits = AiFreeSearchEngine.parseExaMcpText(body, count)
        return AiFreeSearchEngine.SearchOutcome(hits, "Exa MCP", status, body)
    }

    private suspend fun fetch(url: String): AiFreeSearchEngine.FetchOutcome {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", AiFreeSearchEngine.USER_AGENT)
            .header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8")
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,text/plain;q=0.8,*/*;q=0.5")
            .get()
            .build()
        return withContext(Dispatchers.IO) {
            try {
                httpClient.newCall(request).execute().use { resp ->
                    val status = resp.code
                    val finalUrl = resp.request.url.toString()
                    if (status == 404) throw AiExternalSearchException(AiExternalSearchFailure.NO_PAGE, 404)
                    if (status !in 200..299) throw httpFailure(status)
                    val body = readBounded(resp)
                    val page = try {
                        AiFreeSearchEngine.parseReadablePage(url, finalUrl, body)
                    } catch (error: AiExternalSearchException) {
                        throw error
                    } catch (_: Exception) {
                        throw AiExternalSearchException(AiExternalSearchFailure.NO_PAGE)
                    }
                    AiFreeSearchEngine.FetchOutcome(status, body, page)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: AiExternalSearchException) {
                throw error
            } catch (error: java.io.InterruptedIOException) {
                currentCoroutineContext().ensureActive()
                throw AiExternalSearchException(AiExternalSearchFailure.TIMEOUT)
            } catch (error: IOException) {
                currentCoroutineContext().ensureActive()
                throw AiExternalSearchException(AiExternalSearchFailure.NETWORK)
            }
        }
    }

    private suspend fun getHtml(url: String, isDdg: Boolean): Pair<Int, String> {
        val (status, body) = getPlain(url)
        if (status == 202 || (isDdg && AiFreeSearchEngine.antiBotRegex.containsMatchIn(body.take(4000)))) {
            throw AiExternalSearchException(AiExternalSearchFailure.RATE_LIMIT, status.takeIf { it >= 400 } ?: 429)
        }
        if (status !in 200..299) throw httpFailure(status)
        return status to body
    }

    private suspend fun getPlain(url: String): Pair<Int, String> {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", AiFreeSearchEngine.USER_AGENT)
            .header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8")
            .get()
            .build()
        return executeBlocking(httpClient, request)
    }

    private suspend fun getJsonWith(client: OkHttpClient, url: String, token: String): Pair<Int, String> {
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", AiFreeSearchEngine.USER_AGENT)
            .header("Accept", "application/json")
            .get()
        if (token.isNotEmpty()) builder.header("Authorization", "Bearer $token")
        return executeBlocking(client, builder.build())
    }

    private suspend fun postJson(url: String, jsonBody: String, bearerKey: String): Pair<Int, String> {
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", AiFreeSearchEngine.USER_AGENT)
            .header("Content-Type", "application/json")
            .header("Accept", "application/json")
            .post(jsonBody.toRequestBody("application/json; charset=utf-8".toMediaType()))
        if (bearerKey.isNotEmpty()) builder.header("Authorization", "Bearer $bearerKey")
        return executeBlocking(httpClient, builder.build())
    }

    private suspend fun executeBlocking(client: OkHttpClient, request: Request): Pair<Int, String> =
        withContext(Dispatchers.IO) {
            try {
                client.newCall(request).execute().use { resp ->
                    resp.code to readBounded(resp)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: java.io.InterruptedIOException) {
                currentCoroutineContext().ensureActive()
                throw AiExternalSearchException(AiExternalSearchFailure.TIMEOUT)
            } catch (error: IOException) {
                currentCoroutineContext().ensureActive()
                throw AiExternalSearchException(AiExternalSearchFailure.NETWORK)
            }
        }

    private fun readBounded(resp: okhttp3.Response): String {
        val source = resp.body.source()
        val truncated = source.request(AiFreeSearchEngine.MAX_BODY_BYTES + 1)
        return if (!truncated) source.readUtf8() else source.readUtf8(AiFreeSearchEngine.MAX_BODY_BYTES)
    }

    private fun httpFailure(status: Int): AiExternalSearchException {
        val failure = when (status) {
            402 -> AiExternalSearchFailure.BALANCE
            408, 504 -> AiExternalSearchFailure.TIMEOUT
            429 -> AiExternalSearchFailure.RATE_LIMIT
            else -> AiExternalSearchFailure.REMOTE
        }
        return AiExternalSearchException(failure, status)
    }
}
