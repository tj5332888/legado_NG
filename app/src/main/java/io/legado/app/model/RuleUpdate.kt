package io.legado.app.model

import com.google.gson.JsonParser
import com.google.gson.JsonSyntaxException
import com.google.gson.Strictness
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import io.legado.app.constant.AppConst
import io.legado.app.data.appDb
import io.legado.app.data.entities.BookSource
import io.legado.app.data.entities.ReplaceRule
import io.legado.app.data.entities.RssSource
import io.legado.app.data.entities.RuleSub
import io.legado.app.exception.NoStackTraceException
import io.legado.app.help.book.ContentProcessor
import io.legado.app.help.http.decompressed
import io.legado.app.help.http.newCallResponseBody
import io.legado.app.help.http.okHttpClient
import io.legado.app.help.source.SourceHelp
import io.legado.app.utils.GSON
import java.io.EOFException
import java.io.InputStream
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap

object RuleUpdate {
    val cacheBookSourceMap = ConcurrentHashMap<String, List<BookSource>>()
    val cacheRssSourceMap = ConcurrentHashMap<String, List<RssSource>>()
    val cacheReplaceRuleMap = ConcurrentHashMap<String, List<ReplaceRule>>()

    suspend fun cacheSource(ruleSub: RuleSub): Boolean {
        val url = ruleSub.url
        val type = ruleSub.type
        val silentUpdate = ruleSub.silentUpdate
        val update = ruleSub.update
        val updateInterval = ruleSub.updateInterval
        if (update + updateInterval * 3600 * 1000L > System.currentTimeMillis()) {
            return false
        }
        var upRules = false
        var pendingUserConfirm = false
        okHttpClient.newCallResponseBody {
            if (url.endsWith("#requestWithoutUA")) {
                url(url.substringBeforeLast("#requestWithoutUA"))
                header(AppConst.UA_NAME, "null")
            } else {
                url(url)
            }
        }.decompressed().byteStream().use { stream ->
            when (type) {
                0 -> {
                    val lists = readRuleSubscriptionItems(stream, BookSource::class.java)
                    val source = lists.firstOrNull()
                    if (source != null && source.bookSourceUrl.isEmpty()) {
                        throw NoStackTraceException("不是书源")
                    }
                    for (list in lists) {
                        val localSource = appDb.bookSourceDao.getBookSourcePart(list.bookSourceUrl)
                        if (localSource == null || localSource.lastUpdateTime < list.lastUpdateTime) {
                            if (silentUpdate) {
                                if (localSource != null) {
                                    list.bookSourceGroup = localSource.bookSourceGroup
                                }
                                SourceHelp.insertBookSource(list)
                            } else {
                                cacheBookSourceMap[url] = lists
                                pendingUserConfirm = true
                                break
                            }
                        }
                    }
                }
                1 -> {
                    val lists = readRuleSubscriptionItems(stream, RssSource::class.java)
                    val source = lists.firstOrNull()
                    if (source != null && source.sourceUrl.isEmpty()) {
                        throw NoStackTraceException("不是订阅源")
                    }
                    for (list in lists) {
                        val localSource = appDb.rssSourceDao.getByKey(list.sourceUrl)
                        if (localSource == null || localSource.lastUpdateTime < list.lastUpdateTime) {
                            if (silentUpdate) {
                                if (localSource != null) {
                                    list.sourceGroup = localSource.sourceGroup
                                }
                                SourceHelp.insertRssSource(list)
                            } else {
                                cacheRssSourceMap[url] = lists
                                pendingUserConfirm = true
                                break
                            }
                        }
                    }
                }
                2 -> {
                    val lists = readRuleSubscriptionItems(stream, ReplaceRule::class.java)
                    for (list in lists) {
                        val oldRule = appDb.replaceRuleDao.findById(list.id)
                        if (oldRule == null || list.pattern != oldRule.pattern || list.replacement != oldRule.replacement) {
                            if (silentUpdate) {
                                appDb.replaceRuleDao.insert(list)
                                upRules = true
                            } else {
                                cacheReplaceRuleMap[url] = lists
                                pendingUserConfirm = true
                                break
                            }
                        }
                    }
                }
            }
            if (upRules) {
                ContentProcessor.upReplaceRules()
            }
        }
        // 只有下载和解析全部成功后才推进「上次更新时间」，失败抛异常不写库，下一轮订阅检查即可重试。
        ruleSub.update = System.currentTimeMillis()
        appDb.ruleSubDao.update(ruleSub)
        return pendingUserConfirm
    }
}

/**
 * 流式读取规则订阅内容：兼容标准数组 `[...]` 与单个对象 `{...}`（订阅单条规则的书源/净化规则常见），
 * 使用 UTF-8 解码并跳过 BOM。遇到 null 元素或解析错误直接抛异常（调用方据此不写更新时间）。
 */
internal fun <T> readRuleSubscriptionItems(stream: InputStream, itemClass: Class<T>): List<T> {
    val json = JsonReader(InputStreamReader(stream, StandardCharsets.UTF_8)).apply {
        strictness = Strictness.LENIENT
    }
    try {
        return parseItems(json, itemClass)
    } catch (e: EOFException) {
        throw JsonSyntaxException("订阅 JSON 内容为空或提前结束").apply { initCause(e) }
    }
}

private fun <T> parseItems(json: JsonReader, itemClass: Class<T>): List<T> {
    val items = ArrayList<T>()
    when (json.peek()) {
        JsonToken.BEGIN_ARRAY -> {
            json.beginArray()
            while (json.hasNext()) {
                val item = GSON.fromJson<T>(JsonParser.parseReader(json), itemClass)
                    ?: throw JsonSyntaxException("订阅列表不能存在 null 元素")
                items.add(item)
            }
            json.endArray()
        }
        JsonToken.BEGIN_OBJECT -> {
            val item = GSON.fromJson<T>(JsonParser.parseReader(json), itemClass)
                ?: throw JsonSyntaxException("订阅对象不能为 null")
            items.add(item)
        }
        else -> throw JsonSyntaxException("订阅内容不是 JSON 对象或数组: ${json.peek()}")
    }
    if (json.peek() != JsonToken.END_DOCUMENT) {
        throw JsonSyntaxException("订阅 JSON 尾部存在多余内容")
    }
    return items
}

