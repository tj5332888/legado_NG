package io.legado.app.utils

import android.annotation.SuppressLint
import android.text.TextUtils.isEmpty
import android.util.Base64
import io.legado.app.constant.AppPattern
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.regex.Matcher
import java.util.regex.Pattern
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import kotlin.math.abs


@Suppress("unused", "MemberVisibilityCanBePrivate")
object StringUtils {
    private const val HOUR_OF_DAY = 24
    private const val DAY_OF_YESTERDAY = 2
    private const val TIME_UNIT = 60
    private val ChnMap = chnMap
    // DecimalFormat 非线程安全：书源搜索/详情在后台线程并发格式化字数时需加锁；固定 US 小数点避免系统语言为德语/法语时输出 "1,5万字"
    private val wordCountFormatter by lazy {
        DecimalFormat("#.#", DecimalFormatSymbols(Locale.US))
    }

    private val chnMap: HashMap<Char, Int>
        get() {
            val map = HashMap<Char, Int>()
            var cnStr = "零一二三四五六七八九十"
            var c = cnStr.toCharArray()
            for (i in 0..10) {
                map[c[i]] = i
            }
            cnStr = "〇壹贰叁肆伍陆柒捌玖拾"
            c = cnStr.toCharArray()
            for (i in 0..10) {
                map[c[i]] = i
            }
            map['两'] = 2
            map['百'] = 100
            map['佰'] = 100
            map['千'] = 1000
            map['仟'] = 1000
            map['万'] = 10000
            map['亿'] = 100000000
            return map
        }

    /**
     * 将日期转换成昨天、今天、明天
     */
    fun dateConvert(source: String, pattern: String): String {
        val format = SimpleDateFormat(pattern, Locale.getDefault())
        val calendar = Calendar.getInstance()
        kotlin.runCatching {
            val date = format.parse(source) ?: return ""
            val curTime = calendar.timeInMillis
            calendar.time = date
            //将MISC 转换成 sec
            val difSec = abs((curTime - date.time) / 1000)
            val difMin = difSec / 60
            val difHour = difMin / 60
            // 按日历零点差计算天数差（原 difHour / 60 把小时又除了 60 导致昨天恒为 0；
            // 且纯按经过小时数除 24 在早晨不足 24h 时也会把昨天误判成今天）
            val todayMidnight = Calendar.getInstance().apply {
                timeInMillis = curTime
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis
            val dateCal = Calendar.getInstance().apply {
                time = date
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis
            val difDate = Math.round(abs(todayMidnight - dateCal).toDouble() / 86_400_000.0)
            val oldHour = calendar.get(Calendar.HOUR_OF_DAY)
            //如果没有时间
            if (oldHour == 0) {
                //比日期:昨天今天和明天
                return when {
                    difDate == 0L -> "今天"
                    difDate < DAY_OF_YESTERDAY -> "昨天"
                    else -> {
                        @SuppressLint("SimpleDateFormat")
                        val convertFormat = SimpleDateFormat("yyyy-MM-dd")
                        convertFormat.format(date)
                    }
                }
            }

            return when {
                difSec < TIME_UNIT -> difSec.toString() + "秒前"
                difMin < TIME_UNIT -> difMin.toString() + "分钟前"
                difHour < HOUR_OF_DAY -> difHour.toString() + "小时前"
                difDate < DAY_OF_YESTERDAY -> "昨天"
                else -> {
                    @SuppressLint("SimpleDateFormat")
                    val convertFormat = SimpleDateFormat("yyyy-MM-dd")
                    convertFormat.format(date)
                }
            }
        }.onFailure {
            it.printOnDebug()
        }
        return ""
    }

    /**
     * 首字母大写
     */
    @SuppressLint("DefaultLocale")
    fun toFirstCapital(str: String): String {
        if (str.isEmpty()) return str
        return str.substring(0, 1).uppercase(Locale.getDefault()) + str.substring(1)
    }

    /**
     * 将文本中的半角字符，转换成全角字符
     */
    fun halfToFull(input: String): String {
        val c = input.toCharArray()
        for (i in c.indices) {
            if (c[i].code == 32)
            //半角空格
            {
                c[i] = 12288.toChar()
                continue
            }
            //根据实际情况，过滤不需要转换的符号
            //if (c[i] == 46) //半角点号，不转换
            // continue;

            if (c[i].code in 33..126)
            //其他符号都转换为全角
                c[i] = (c[i].code + 65248).toChar()
        }
        return String(c)
    }

    /**
     * 字符串全角转换为半角
     */
    fun fullToHalf(input: String): String {
        val c = input.toCharArray()
        for (i in c.indices) {
            if (c[i].code == 12288)
            //全角空格
            {
                c[i] = 32.toChar()
                continue
            }

            if (c[i].code in 65281..65374)
                c[i] = (c[i].code - 65248).toChar()
        }
        return String(c)
    }

    /**
     * 中文大写数字转数字
     */
    fun chineseNumToInt(chNum: String): Int {
        var result = 0
        var tmp = 0
        var billion = 0
        val cn = chNum.toCharArray()

        // "一零二五" 形式
        // 原正则 `^[...]$` 只匹配单个字符，与 cn.size > 1 永远矛盾导致死分支；加 + 号匹配多位逐位数字串
        if (cn.size > 1 && chNum.matches("^[〇零一二三四五六七八九壹贰叁肆伍陆柒捌玖]+$".toRegex())) {
            for (i in cn.indices) {
                cn[i] = (48 + ChnMap[cn[i]]!!).toChar()
            }
            return Integer.parseInt(String(cn))
        }

        // "一千零二十五", "一千二" 形式
        return kotlin.runCatching {
            for (i in cn.indices) {
                val tmpNum = ChnMap[cn[i]]!!
                when {
                    tmpNum == 100000000 -> {
                        result += tmp
                        result *= tmpNum
                        billion = billion * 100000000 + result
                        result = 0
                        tmp = 0
                    }

                    tmpNum == 10000 -> {
                        result += tmp
                        result *= tmpNum
                        tmp = 0
                    }

                    tmpNum >= 10 -> {
                        if (tmp == 0)
                            tmp = 1
                        result += tmpNum * tmp
                        tmp = 0
                    }

                    else -> {
                        tmp = if (i >= 2 && i == cn.size - 1 && ChnMap[cn[i - 1]]!! > 10)
                            tmpNum * ChnMap[cn[i - 1]]!! / 10
                        else
                            tmp * 10 + tmpNum
                    }
                }
            }
            result += tmp + billion
            result
        }.getOrDefault(-1)
    }

    /**
     * 字符串转数字
     */
    fun stringToInt(str: String?): Int {
        if (str != null) {
            val num = fullToHalf(str).replace("\\s+".toRegex(), "")
            return kotlin.runCatching {
                Integer.parseInt(num)
            }.getOrElse {
                chineseNumToInt(num)
            }
        }
        return -1
    }

    /**
     * 是否包含数字
     */
    fun isContainNumber(company: String): Boolean {
        val p = Pattern.compile("[0-9]+")
        val m = p.matcher(company)
        return m.find()
    }

    /**
     * 是否数字
     */
    fun isNumeric(str: String): Boolean {
        val pattern = Pattern.compile("-?[0-9]+")
        val isNum = pattern.matcher(str)
        return isNum.matches()
    }

    private fun formatWordCountNumber(words: Int): String {
        if (words <= 0) return ""
        if (words > 10000) {
            return synchronized(wordCountFormatter) {
                wordCountFormatter.format(words.toDouble() / 10000.0) + "万字"
            }
        }
        return words.toString() + "字"
    }

    fun wordCountFormat(words: Int): String = formatWordCountNumber(words)

    fun wordCountFormat(wc: String?): String {
        if (wc == null) return ""
        return if (isNumeric(wc)) {
            formatWordCountNumber(wc.toIntOrNull() ?: return wc)
        } else {
            wc
        }
    }

    fun contentWordCount(content: String): Int {
        val text = AppPattern.imgPattern.matcher(content).replaceAll("")
        return text.replace(AppPattern.noWordCountRegex, "").length
    }

    fun contentWordCountFormat(content: String): String {
        return wordCountFormat(contentWordCount(content))
    }

    /**
     * 移除字符串首尾空字符的高效方法(利用ASCII值判断,包括全角空格)
     */
    fun trim(s: String): String {
        if (isEmpty(s)) return ""
        var start = 0
        val len = s.length
        var end = len
        while (start < end && (s[start].code <= 0x20 || s[start] == '　')) {
            ++start
        }
        while (end > start && (s[end - 1].code <= 0x20 || s[end - 1] == '　')) {
            --end
        }
        return if (start > 0 || end < len) s.substring(start, end) else s
    }

    /**
     * 重复字符串
     */
    fun repeat(str: String, n: Int): String {
        val stringBuilder = StringBuilder()
        for (i in 0 until n) {
            stringBuilder.append(str)
        }
        return stringBuilder.toString()
    }

    /**
     * 移除UTF头
     */
    fun removeUTFCharacters(data: String?): String? {
        if (data == null) return null
        val p = Pattern.compile("\\\\u(\\p{XDigit}{4})")
        val m = p.matcher(data)
        val buf = StringBuffer(data.length)
        while (m.find()) {
            val ch = Integer.parseInt(m.group(1)!!, 16).toChar().toString()
            m.appendReplacement(buf, Matcher.quoteReplacement(ch))
        }
        m.appendTail(buf)
        return buf.toString()
    }

    /**
     * 压缩字符串
     */
    fun compress(str: String): Result<String> {
        return kotlin.runCatching {
            if (str.isEmpty()) {
                return@runCatching str
            }
            val out = ByteArrayOutputStream()
            // 必须在读取 out.toByteArray() 之前关闭 GZIPOutputStream：close/finish 才会 flush Deflater 剩余数据并写入 8 字节 GZIP 尾部（CRC32 + ISIZE）。
            // 原先在 try 里先编码 Base64、finally 才 close，产出的 Base64 是缺失尾部的残缺 GZIP 流，无法解压。
            GZIPOutputStream(out).use { gzip ->
                gzip.write(str.toByteArray(Charsets.UTF_8))
            }
            Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        }
    }

    /**
     * 解压字符串
     */
    @Throws(IOException::class)
    fun unCompress(str: String): Result<String> {
        return kotlin.runCatching {
            if (str.isEmpty()) {
                return@runCatching str
            }
            val outputStream = ByteArrayOutputStream()
            val compressed = Base64.decode(str, Base64.NO_WRAP)
            GZIPInputStream(ByteArrayInputStream(compressed)).use { gzip ->
                gzip.copyTo(outputStream)
            }
            String(outputStream.toByteArray(), Charsets.UTF_8)
        }
    }

}
