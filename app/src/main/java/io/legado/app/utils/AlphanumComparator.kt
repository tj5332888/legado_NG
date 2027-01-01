package io.legado.app.utils


/**
 * 排序比较
 */
object AlphanumComparator : Comparator<String> {


    override fun compare(s1: String, s2: String): Int {
        var thisMarker = 0
        var thatMarker = 0
        val s1Length = s1.length
        val s2Length = s2.length

        while (thisMarker < s1Length && thatMarker < s2Length) {
            val thisChunk = getChunk(s1, s1Length, thisMarker)
            thisMarker += thisChunk.length

            val thatChunk = getChunk(s2, s2Length, thatMarker)
            thatMarker += thatChunk.length

            // If both chunks contain numeric characters, sort them numerically.
            var result: Int
            if (isDigit(thisChunk[0]) && isDigit(thatChunk[0])) {
                // 数字块先剥前导零按真实数值大小比较（否则 "第002话"(块长3) 会排在 "第10话"(块长2) 后面、
                // "01" 排在 "2" 后面）；数值相等时再按原始块长度（前导零个数）作稳定次序，保证严格弱序。
                val thisSignificant = thisChunk.trimStart('0').ifEmpty { "0" }
                val thatSignificant = thatChunk.trimStart('0').ifEmpty { "0" }
                result = thisSignificant.length - thatSignificant.length
                if (result == 0) {
                    var i = 0
                    while (i < thisSignificant.length && result == 0) {
                        result = thisSignificant[i] - thatSignificant[i]
                        i++
                    }
                }
                if (result == 0) {
                    result = thisChunk.length - thatChunk.length
                }
            } else {
                result = thisChunk.compareTo(thatChunk)
            }

            if (result != 0) {
                return result
            }
        }

        return s1Length - s2Length
    }

    private fun getChunk(string: String, length: Int, marker: Int): String {
        var current = marker
        val chunk = StringBuilder()
        var c = string[current]
        chunk.append(c)
        current++
        if (isDigit(c)) {
            while (current < length) {
                c = string[current]
                if (!isDigit(c)) {
                    break
                }
                chunk.append(c)
                current++
            }
        } else {
            while (current < length) {
                c = string[current]
                if (isDigit(c)) {
                    break
                }
                chunk.append(c)
                current++
            }
        }
        return chunk.toString()
    }

    private fun isDigit(ch: Char): Boolean {
        return ch in '0'..'9'
    }
}
