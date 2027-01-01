package io.legado.app.help.ai

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.BufferedReader
import java.io.StringReader

class AiChatSseFramesTest {

    private fun collect(sse: String): List<Pair<String?, String>> {
        val out = ArrayList<Pair<String?, String>>()
        BufferedReader(StringReader(sse)).readAiSseFrames { event, data ->
            out.add(event to data)
            false
        }
        return out
    }

    @Test
    fun utf8BomOnFirstLineDoesNotDropFirstSseFrame() {
        val frames = collect("\uFEFFevent: message_start\ndata: {\"a\":1}\n\ndata: {\"b\":2}\n\n")
        assertEquals(
            listOf<Pair<String?, String>>("message_start" to "{\"a\":1}", null to "{\"b\":2}"),
            frames
        )
    }

    @Test
    fun emptyDataKeepAliveFramesAreNotDispatchedAsEmptyPayload() {
        val frames = collect("event: message\ndata:\n\ndata: \n\ndata: {\"ok\":true}\n\n")
        assertEquals(listOf<Pair<String?, String>>(null to "{\"ok\":true}"), frames)
    }

    @Test
    fun multiLineDataAndCommentLinesFollowSseConvention() {
        val frames = collect(": keep-alive comment\ndata: line1\ndata:  line2\ndata:line3\n\n")
        // "data:  line2" 只剥冒号后一个空格 -> " line2"
        assertEquals(listOf<Pair<String?, String>>(null to "line1\n line2\nline3"), frames)
    }
}
