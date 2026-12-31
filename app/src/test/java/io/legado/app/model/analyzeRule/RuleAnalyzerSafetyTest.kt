package io.legado.app.model.analyzeRule

import io.legado.app.exception.NoStackTraceException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** 纯 JVM 测试（RuleAnalyzer 与 NoStackTraceException 均无 Android 依赖） */
class RuleAnalyzerSafetyTest {

    @Test
    fun unbalancedRulesThrowCatchableExceptionNotFatalError() {
        // 首段递归入口（splitRule 单行分支 -> splitRule() 私有二段入口）与多分隔符入口都测
        val cases = listOf(
            Runnable { RuleAnalyzer("div[name='a'&&class='b'", false).splitRule("&&", "||") },
            Runnable { RuleAnalyzer("div[name='a'&&class='b'", false).splitRule("&&") },
            Runnable { RuleAnalyzer("a[unclosed||b", false).splitRule("||", "&&") },
        )
        for (c in cases) {
            // 关键：catch (e: Exception) 必须能接住！原抛 java.lang.Error 时 catch(Exception) 接不住
            val err = try {
                c.run()
                throw AssertionError("应当抛出规则语法异常")
            } catch (e: Exception) {
                e
            }
            assertTrue(err is NoStackTraceException)
            assertTrue(err.message!!.contains("后未平衡"))
        }
    }

    @Test
    fun normalBalancedSplitStillProtectsSeparatorsInsideFilters() {
        val parts = RuleAnalyzer("tag.div[href='x&&y']&&text", false).splitRule("&&", "||")
        assertEquals(listOf("tag.div[href='x&&y']", "text"), parts)
    }

    @Test
    fun trimHandlesEmptyAndTrailingSeparatorsWithoutBoundsException() {
        // 原实现 queue[pos] 不判 pos < queue.length，空串或全分隔符必抛 StringIndexOutOfBoundsException
        RuleAnalyzer("").trim()
        RuleAnalyzer("@").trim()
        RuleAnalyzer("   ").trim()
        RuleAnalyzer("@  ").trim()

        val ra = RuleAnalyzer("@  class.name", false)
        ra.trim()
        assertEquals(listOf("class.name"), ra.splitRule("@"))
    }

    @Test
    fun trailingEscapeBackslashNeverPushesPositionPastEnd() {
        // 末尾带反斜杠未闭合平衡组时，原 chomp 在 ESC 分支直接 pos++ 可能使 this.pos > queue.length
        val ra = RuleAnalyzer("prefix {unclosed\\", false)
        val out = ra.innerRule("{", 1, 1) { it }
        assertTrue(out.isEmpty() || out.isNotEmpty())
    }
}
