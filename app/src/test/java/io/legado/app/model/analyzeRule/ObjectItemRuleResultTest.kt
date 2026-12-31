package io.legado.app.model.analyzeRule

import com.google.gson.internal.LinkedTreeMap
import org.htmlunit.corejs.javascript.ScriptableObject
import org.junit.Assert.assertEquals
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.htmlunit.corejs.javascript.NativeObject
import org.junit.Test

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE, application = io.legado.app.receiver.NetworkReceiverTestApp::class)
class ObjectItemRuleResultTest {

    @Test
    fun linkedTreeMapItemSupportsJsonPathAndBareKeyRules() {
        val map = LinkedTreeMap<Any, Any>().apply {
            put("name", "对象书名")
            put("tags", listOf("玄幻", "热血"))
        }
        val ar = AnalyzeRule()
        val jsonRule = ar.SourceRule("$.name", AnalyzeRule.Mode.Json)
        assertEquals("对象书名", ar.getString(listOf(jsonRule), mContent = map))

        val bareKeyRule = ar.SourceRule("name", AnalyzeRule.Mode.Default)
        assertEquals("对象书名", ar.getString(listOf(bareKeyRule), mContent = map))

        val listRule = ar.SourceRule("tags", AnalyzeRule.Mode.Default)
        assertEquals(listOf("玄幻", "热血"), ar.getStringList(listOf(listRule), mContent = map))
    }

    @Test
    fun nativeObjectItemSupportsJsonPathAndJsRules() {
        val obj = NativeObject()
        ScriptableObject.putProperty(obj, "name", "JS书名")
        val ar = AnalyzeRule()

        assertEquals("JS书名", ar.getString(listOf(ar.SourceRule("$.name", AnalyzeRule.Mode.Json)), mContent = obj))
        assertEquals("JS书名", ar.getString(listOf(ar.SourceRule("result.name", AnalyzeRule.Mode.Js)), mContent = obj))
    }
}
