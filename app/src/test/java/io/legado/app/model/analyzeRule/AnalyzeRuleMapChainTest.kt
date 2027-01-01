package io.legado.app.model.analyzeRule

import com.google.gson.internal.LinkedTreeMap
import io.legado.app.utils.GSON
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE, application = io.legado.app.receiver.NetworkReceiverTestApp::class)
class AnalyzeRuleMapChainTest {

    private fun mapOfJson(json: String): LinkedTreeMap<*, *> {
        return GSON.fromJson(json, LinkedTreeMap::class.java)
    }

    @Test
    fun mapInputExecutesChainedJsAfterFieldNameInGetString() {
        val map = mapOfJson("""{"name":"hello"}""")
        val rule = AnalyzeRule().setContent(map, baseUrl = "https://example.com/")
        // 裸键取 name 后再跑 @js: 链式处理；原 Map 分支只跑 first() 导致返回未转换的 "hello"
        val out = rule.getString("name@js:result.toUpperCase()", mContent = map)
        assertEquals("HELLO", out)
    }

    @Test
    fun mapInputExecutesChainedJsAfterFieldNameInGetStringList() {
        val map = mapOfJson("""{"items":["a","b","c"]}""")
        val rule = AnalyzeRule().setContent(map, baseUrl = "https://example.com/")
        val out = rule.getStringList("items@js:result.get(0) + '|' + result.get(1) + '|' + result.get(2)", mContent = map)
        assertEquals(listOf("a|b|c"), out)
    }

    @Test
    fun mapSingleStepBareKeyAndJsonPathRemainCompatible() {
        val map = mapOfJson("""{"name":"张三","url":"/book/1"}""")
        val rule = AnalyzeRule().setContent(map, baseUrl = "https://example.com/")
        assertEquals("张三", rule.getString("name", mContent = map))
        assertEquals("张三", rule.getString("$.name", mContent = map))
        rule.setRedirectUrl("https://example.com/")
        assertEquals("https://example.com/book/1", rule.getString("url", mContent = map, isUrl = true))
    }
}
