package io.legado.app.help.ai

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import okhttp3.Request
import java.io.BufferedReader

internal class AiChatIncompleteStreamException(message: String) : IllegalStateException(message)

internal interface AiChatCodec {
    fun request(
        messages: List<JsonObject>,
        tools: List<JsonObject>,
        params: AiTextParams,
        stream: Boolean,
        conversationId: String?
    ): Request

    fun readJson(json: JsonObject): AiChatReply

    fun readStream(reader: BufferedReader, onUpdate: (String, String?) -> Unit): AiChatReply
}

internal data class AiChatReply(
    val message: JsonObject,
    val model: String?,
    val finishReason: String?,
    val usage: AiChatUsage?,
    val hasGeneratedImage: Boolean = false,
) {
    val content: String get() = message.get("content").contentText()
    val reasoning: String? get() = message.stringOrNull("reasoning_content")
    val toolCalls: JsonArray get() = message.arrayOrNull("tool_calls") ?: JsonArray()

    fun requireCompleted() {
        when (finishReason?.lowercase()) {
            "length" -> error("模型输出达到上限，回复未完成")
            "content_filter", "refusal" -> error("模型拒绝生成此回复")
            "aborted", "cancelled", "error", "incomplete" -> error("提供商中断生成，回复未完成")
        }
        check(content.isNotBlank() || toolCalls.size() > 0 || hasGeneratedImage) { "模型返回了空回复" }
    }
}

internal fun JsonObject.requireNoAiError(event: String? = null, request: Request? = null) {
    if (get("error")?.isJsonNull == false || event == "error" || stringOrNull("type") == "error") {
        throw AiGenerationException(AiGenerationFailure(
            AiGenerationFailureReason.PROVIDER, detail = generationErrorDetail()?.safeGenerationDetail(request),
        ))
    }
}

internal fun BufferedReader.readAiSseFrames(accept: (event: String?, data: String) -> Boolean) {
    var event: String? = null
    val data = mutableListOf<String>()
    var firstLine = true
    while (true) {
        val rawLine = readLine()
        // SSE 规范要求剥掉流开头的单个 UTF-8 BOM，否则首行 \uFEFFdata:/event: 无法识别导致首帧被丢弃
        val line = if (firstLine && rawLine != null) {
            firstLine = false
            rawLine.removePrefix("\uFEFF")
        } else rawLine
        if (line == null || line.isEmpty()) {
            if (data.isNotEmpty()) {
                val payload = data.joinToString("\n")
                // 按 WHATWG SSE 规范，拼接后的 data 为空字符串（如裸 data: 保活帧）不派发，
                // 避免调用方对空字符串 JsonParser.parseString("") 抛异常中断整条流
                if (payload.isNotEmpty() && accept(event, payload)) return
            }
            if (line == null) return
            event = null
            data.clear()
        } else if (line.startsWith("event:")) {
            event = line.substringAfter(':').removePrefix(" ")
        } else if (line.startsWith("data:")) {
            data.add(line.substringAfter(':').removePrefix(" "))
        }
    }
}
