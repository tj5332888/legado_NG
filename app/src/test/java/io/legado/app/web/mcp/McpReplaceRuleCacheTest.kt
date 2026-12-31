package io.legado.app.web.mcp

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import io.legado.app.data.appDb
import io.legado.app.help.book.ContentProcessor
import io.legado.app.ui.design.theme.InterfaceFontTestApplication
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = InterfaceFontTestApplication::class)
class McpReplaceRuleCacheTest {

    private fun json(s: String): JsonObject = JsonParser.parseString(s).asJsonObject

    @Test
    fun mcpReplaceRuleWritesImmediatelyRefreshContentProcessorCache() {
        val tag = System.nanoTime().toString().takeLast(9)
        val bookName = "MCP缓存测试书$tag"
        val origin = "https://mcp-rr-cache.test/$tag"
        val patternA = "缓存测试词A$tag"
        val patternB = "缓存测试词B$tag"
        val createdIds = mutableListOf<Long>()

        // 提前实例化 ContentProcessor，缓存空净化规则快照
        val processor = ContentProcessor.get(bookName, origin)
        assertFalse(processor.getContentReplaceRules().any { it.pattern == patternA })

        fun hasPattern(p: String) = processor.getContentReplaceRules().any { it.pattern == p }

        try {
            // 1. Settings MCP 新增规则后，已缓存的 processor 快照应立即包含它
            val up1 = SettingsMcpTools.call(
                "settings_replace_rule_upsert",
                json("""{"rule":{"name":"测试A$tag","pattern":"$patternA","replacement":"","scope":"$bookName","scope_content":true,"enabled":true}}""")
            )
            assertTrue(up1?.get("ok") == true)
            val data1 = up1!!["normalized_data"] as Map<*, *>
            val ruleMap = data1["rule"] as Map<*, *>
            val id1 = (ruleMap["id"] as Number).toLong()
            createdIds.add(id1)
            assertTrue("MCP 新增净化规则后内存快照应立即刷新", hasPattern(patternA))

            // 2. 停用后应立即从快照移除，再启用应立即回来
            SettingsMcpTools.call("settings_replace_rule_set_enabled", json("""{"ids":[$id1],"enabled":false}"""))
            assertFalse("MCP 停用净化规则后应立即从快照移除", hasPattern(patternA))
            SettingsMcpTools.call("settings_replace_rule_set_enabled", json("""{"ids":[$id1],"enabled":true}"""))
            assertTrue("MCP 重新启用净化规则后应立即回到快照", hasPattern(patternA))

            // 3. Bookshelf 草稿净化规则 upsert 后应立即生效
            BookshelfMcpTools.call(
                "bookshelf_replace_rule_draft_upsert",
                json("""{"rule":{"name":"草稿B$tag","pattern":"$patternB","replacement":"","scope":"$bookName","scope_content":true,"enabled":true}}""")
            )
            assertTrue("MCP 草稿/批量写入净化规则后应立即刷新缓存", hasPattern(patternB))

            // 4. 删除后应立即从快照消失
            SettingsMcpTools.call("settings_replace_rule_delete", json("""{"ids":[$id1]}"""))
            assertFalse("MCP 删除净化规则后应立即从快照移除", hasPattern(patternA))
        } finally {
            appDb.replaceRuleDao.all.filter { it.name.contains(tag) }.forEach {
                createdIds.add(it.id)
            }
            if (createdIds.isNotEmpty()) {
                appDb.replaceRuleDao.delete(*appDb.replaceRuleDao.findByIds(*createdIds.toLongArray()).toTypedArray())
            }
            ContentProcessor.upReplaceRules()
        }
        assertFalse(hasPattern(patternA))
        assertFalse(hasPattern(patternB))
    }
}
