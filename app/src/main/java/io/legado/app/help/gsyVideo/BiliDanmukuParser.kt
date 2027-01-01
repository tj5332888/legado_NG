package io.legado.app.help.gsyVideo

import android.graphics.Color
import android.text.TextUtils
import master.flame.danmaku.danmaku.model.AlphaValue
import master.flame.danmaku.danmaku.model.BaseDanmaku
import master.flame.danmaku.danmaku.model.Duration
import master.flame.danmaku.danmaku.model.IDisplayer
import master.flame.danmaku.danmaku.model.android.DanmakuFactory
import master.flame.danmaku.danmaku.model.android.Danmakus
import master.flame.danmaku.danmaku.parser.BaseDanmakuParser
import master.flame.danmaku.danmaku.parser.android.AndroidFileSource
import master.flame.danmaku.danmaku.util.DanmakuUtils
import org.json.JSONArray
import org.json.JSONException
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import org.xml.sax.helpers.DefaultHandler
import org.xml.sax.helpers.XMLReaderFactory
import java.io.IOException
import java.util.Locale

class BiliDanmukuParser : BaseDanmakuParser() {
    companion object {
        private const val TRUE_STRING = "true"
        init {
            System.setProperty("org.xml.sax.driver", "org.xmlpull.v1.sax2.Driver")
        }
    }
    private var mDispScaleX: Float = 0f
    private var mDispScaleY: Float = 0f

    public override fun parse(): Danmakus? {
        if (mDataSource != null) {
            val source = mDataSource as AndroidFileSource
            try {
                val xmlReader = XMLReaderFactory.createXMLReader()
                val contentHandler = XmlContentHandler()
                xmlReader.contentHandler = contentHandler
                xmlReader.parse(InputSource(source.data()))
                return contentHandler.result
            } catch (e: SAXException) {
                e.printStackTrace()
            } catch (e: IOException) {
                e.printStackTrace()
            } catch (e: RuntimeException) {
                // XML 结构外的异常兜底，避免弹幕解析直接崩溃影响视频播放
                e.printStackTrace()
            }
        }

        return null
    }

    inner class XmlContentHandler : DefaultHandler() {
        var result: Danmakus = Danmakus()

        var item: BaseDanmaku? = null

        var completed: Boolean = false

        var index: Int = 0

        // SAX 规范允许一条文本拆成多次 characters() 回调（遇到实体或缓冲边界时很常见），必须累积到 </d> 再解析
        private val textBuffer = StringBuilder()

        @Throws(SAXException::class)
        override fun startDocument() {
        }

        @Throws(SAXException::class)
        override fun endDocument() {
            completed = true
        }

        @Throws(SAXException::class)
        override fun startElement(
            uri: String?,
            localName: String,
            qName: String?,
            attributes: Attributes
        ) {
            var tagName: String = (if (localName.isNotEmpty()) localName else qName) ?: ""
            tagName = tagName.lowercase(Locale.ROOT).trim { it <= ' ' }
            if (tagName == "d") {
                textBuffer.setLength(0)
                item = null
                // 单个 <d> 缺 p 属性、字段不足 4 个或数字格式非法时只跳过该条，不抛异常中断整个弹幕 XML
                val pValue = attributes.getValue("p") ?: return
                try {
                    val values = pValue.split(",")
                    if (values.size < 4) return
                    val time = (values[0].trim().toFloat() * 1000).toLong()
                    val type = values[1].trim().toInt()
                    val textSize = values[2].trim().toFloat()
                    val color = ((0x00000000ff000000L or values[3].trim().toLong()) and 0x00000000ffffffffL).toInt()
                    val created = mContext.mDanmakuFactory.createDanmaku(type, mContext) ?: return
                    created.setTime(time)
                    created.textSize = textSize * (mDispDensity - 0.6f)
                    created.textColor = color
                    created.textShadowColor =
                        if (color <= Color.BLACK) Color.WHITE else Color.BLACK
                    item = created
                } catch (_: Exception) {
                    item = null
                }
            }
        }

        @Throws(SAXException::class)
        override fun endElement(uri: String?, localName: String, qName: String?) {
            val tagName = if (localName.isNotEmpty()) localName else (qName ?: "")
            if (!tagName.equals("d", ignoreCase = true)) return
            val danmaku = item ?: return
            item = null
            val fullText = textBuffer.toString()
            textBuffer.setLength(0)
            try {
                // XML SAX 解析器在回调 characters 前已完成标准 XML 实体解码，无需再手动 replace 防止二次解码破坏 &amp;
                DanmakuUtils.fillText(danmaku, fullText)
                danmaku.index = index++

                val trimmedText = fullText.trim { it <= ' ' }
                if (danmaku.getType() == BaseDanmaku.TYPE_SPECIAL && trimmedText.startsWith("[") &&
                    trimmedText.endsWith("]")
                ) {
                    if (!applySpecialDanmaku(danmaku, trimmedText)) return
                }

                if (danmaku.duration != null) {
                    danmaku.setTimer(mTimer)
                    danmaku.flags = mContext.mGlobalFlagValues
                    val lock = result.obtainSynchronizer()
                    synchronized(lock) {
                        result.addItem(danmaku)
                    }
                }
            } catch (_: Exception) {
                // 单条高级弹幕参数或文本异常只丢弃该条，保留其它弹幕继续加载
            }
        }

        private fun applySpecialDanmaku(danmaku: BaseDanmaku, text: String): Boolean {
            return try {
                val jsonArray = JSONArray(text)
                val textArr = arrayOfNulls<String>(jsonArray.length())
                for (i in textArr.indices) {
                    textArr[i] = jsonArray.getString(i)
                }
                if (textArr.size < 5 || TextUtils.isEmpty(textArr[4])) return false
                danmaku.text = textArr[4]
                var beginX = textArr[0]!!.toFloat()
                var beginY = textArr[1]!!.toFloat()
                var endX = beginX
                var endY = beginY
                val alphaArr = textArr[2]!!.split("-")
                val beginAlpha = (AlphaValue.MAX * alphaArr[0].toFloat()).toInt()
                var endAlpha = beginAlpha
                if (alphaArr.size > 1) {
                    endAlpha = (AlphaValue.MAX * alphaArr[1].toFloat()).toInt()
                }
                val alphaDuraion = (textArr[3]!!.toFloat() * 1000).toLong()
                var translationDuration = alphaDuraion
                var translationStartDelay: Long = 0
                var rotateY = 0f
                var rotateZ = 0f
                if (textArr.size >= 7) {
                    rotateZ = textArr[5]!!.toFloat()
                    rotateY = textArr[6]!!.toFloat()
                }
                if (textArr.size >= 11) {
                    endX = textArr[7]!!.toFloat()
                    endY = textArr[8]!!.toFloat()
                    if ("" != textArr[9]) {
                        translationDuration = textArr[9]!!.toInt().toLong()
                    }
                    if ("" != textArr[10]) {
                        translationStartDelay = (textArr[10]!!.toFloat()).toLong()
                    }
                }
                if (isPercentageNumber(beginX)) {
                    beginX *= DanmakuFactory.BILI_PLAYER_WIDTH
                }
                if (isPercentageNumber(beginY)) {
                    beginY *= DanmakuFactory.BILI_PLAYER_HEIGHT
                }
                if (isPercentageNumber(endX)) {
                    endX *= DanmakuFactory.BILI_PLAYER_WIDTH
                }
                if (isPercentageNumber(endY)) {
                    endY *= DanmakuFactory.BILI_PLAYER_HEIGHT
                }
                danmaku.duration = Duration(alphaDuraion)
                danmaku.rotationZ = rotateZ
                danmaku.rotationY = rotateY
                mContext.mDanmakuFactory.fillTranslationData(
                    danmaku,
                    beginX,
                    beginY,
                    endX,
                    endY,
                    translationDuration,
                    translationStartDelay,
                    mDispScaleX,
                    mDispScaleY
                )
                mContext.mDanmakuFactory.fillAlphaData(danmaku, beginAlpha, endAlpha, alphaDuraion)

                if (textArr.size >= 12 && !TextUtils.isEmpty(textArr[11]) && TRUE_STRING == textArr[11]) {
                    danmaku.textShadowColor = Color.TRANSPARENT
                }
                if (textArr.size >= 15 && "" != textArr[14]) {
                    val motionPathString = textArr[14]!!.substring(1)
                    val pointStrArray = motionPathString.split("L")
                    if (pointStrArray.isNotEmpty()) {
                        val points = Array<FloatArray?>(pointStrArray.size) { FloatArray(2) }
                        for (i in pointStrArray.indices) {
                            val pointArray = pointStrArray[i].split(",")
                            if (pointArray.size < 2) return false
                            points[i]!![0] = pointArray[0].toFloat()
                            points[i]!![1] = pointArray[1].toFloat()
                        }
                        DanmakuFactory.fillLinePathData(danmaku, points, mDispScaleX, mDispScaleY)
                    }
                }
                true
            } catch (_: Exception) {
                false
            }
        }

        override fun characters(ch: CharArray, start: Int, length: Int) {
            if (item != null && length > 0) {
                textBuffer.append(ch, start, length)
            }
        }
    }

    private fun isPercentageNumber(number: Float): Boolean {
        return number >= 0f && number <= 1f
    }

    override fun setDisplayer(disp: IDisplayer?): BaseDanmakuParser {
        super.setDisplayer(disp)
        mDispScaleX = mDispWidth / DanmakuFactory.BILI_PLAYER_WIDTH
        mDispScaleY = mDispHeight / DanmakuFactory.BILI_PLAYER_HEIGHT
        return this
    }
}
