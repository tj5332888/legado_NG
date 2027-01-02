package io.legado.app.lib.mobi

import io.legado.app.lib.mobi.entities.FdstHeader
import io.legado.app.lib.mobi.entities.Fragment
import io.legado.app.lib.mobi.entities.KF8Pos
import io.legado.app.lib.mobi.entities.KF8Resource
import io.legado.app.lib.mobi.entities.KF8Section
import io.legado.app.lib.mobi.entities.MobiEntryHeaders
import io.legado.app.lib.mobi.entities.NCX
import io.legado.app.lib.mobi.entities.Skeleton
import io.legado.app.lib.mobi.entities.TOC
import io.legado.app.lib.mobi.utils.readString
import io.legado.app.lib.mobi.utils.readUInt32
import java.nio.ByteBuffer
import java.util.Locale

/**
 * Kindle Format 8 Book
 */
@Suppress("SpellCheckingInspection")
class KF8Book(
    pdbFile: PDBFile,
    headers: MobiEntryHeaders,
    kf8BoundaryOffset: Int,
    resourceStart: Int
) : MobiBook(pdbFile, headers, kf8BoundaryOffset, resourceStart) {

    private var fdstTableStarts: IntArray? = null
    private var fdstTableEnds: IntArray? = null
    private lateinit var skelTable: List<Skeleton>
    private lateinit var fragTable: List<Fragment>
    private var kf8 = headers.kf8!!
    lateinit var sections: List<KF8Section>
    lateinit var sectionIdMap: LinkedHashMap<Int, ArrayList<TOC>>

    init {
        readFdstTable()
        readSkelTable()
        readFragTable()
        processSections()
        processNCX()
        processSectionsMap()
    }

    /**
     * 建立 section id -> toc 的 map
     */
    private fun processSectionsMap() {
        sectionIdMap = linkedMapOf()
        if (toc == null) {
            return
        }
        fun fmap(item: TOC) {
            val index = getIndexByHref(item.href)
            if (index == -1) return
            val array = sectionIdMap.getOrPut(index) { arrayListOf() }
            array.add(item)
            item.subitems?.forEach(::fmap)
        }
        toc!!.forEach(::fmap)
    }

    fun parsePosURI(href: String): KF8Pos? = parseKindlePosUri(href)

    private fun parseResourceURI(href: String): KF8Resource? {
        val match = kindleResourceRegex.find(href) ?: return null
        val resourceType = match.groupValues[1]
        val id = match.groupValues[2].toInt(32)
        val type = match.groupValues[3]
        return KF8Resource(resourceType, id, type)
    }

    fun getResourceByHref(href: String): ByteArray? {
        val resource = parseResourceURI(href) ?: return null
        if (resource.resourceType == "flow") return null
        return getResource(resource.id - 1).array()
    }

    fun getSectionByHref(href: String): KF8Section? {
        val index = getIndexByHref(href)
        return sections.getOrNull(index)
    }

    private fun getIndexByHref(href: String): Int {
        val pos = parsePosURI(href) ?: return -1
        return getIndexByFID(pos.fid)
    }

    private fun getIndexByFID(fid: Int): Int {
        return sections.indexOfFirst {
            it.frags.any { frag ->
                frag.index == fid
            }
        }
    }

    fun getTextByHref(href: String, nextHref: String): String {
        val pos = parsePosURI(href) ?: return ""
        val index = getIndexByFID(pos.fid)
        val section = sections.getOrNull(index) ?: return ""
        // 最后一章没有下一章目录位置：读到本节末尾，而不是因解析不到 nextHref 直接返回空串。
        val sectionEnd = parsePosURI(nextHref)?.takeIf { getIndexByFID(it.fid) == index }
        val startFid = pos.fid
        val endFid = sectionEnd?.fid ?: Int.MAX_VALUE
        val skel = section.skeleton
        val droppedFrags = section.frags.filter { it.index < startFid }
        val droppedFragsLength = droppedFrags.sumOf { it.length }
        val frags = section.frags.filter { it.index in startFid..endFid }
        if (frags.isEmpty() || pos.offset !in 0..frags.first().length) return ""
        if (sectionEnd != null && (sectionEnd.offset !in 0..frags.last().length ||
                startFid == endFid && sectionEnd.offset < pos.offset)) return ""
        val lastFragDroppedLength = sectionEnd?.let { frags.last().length - it.offset } ?: 0
        val raw = getRaw(skel.offset, section.length)
        val skeleton = assembleKf8Body(
            raw = raw,
            skelLength = skel.length,
            skelOffset = skel.offset,
            frags = frags,
            initialDroppedLength = droppedFragsLength,
            posOffset = pos.offset,
            lastFragDroppedLength = lastFragDroppedLength,
        )
        return String(skeleton, charset)
    }

    fun getSectionText(section: KF8Section): String {
        val skel = section.skeleton
        val frags = section.frags
        val length = section.length
        val raw = getRaw(skel.offset, length)
        val skeleton = ByteArray(raw.size)
        var leftBytes = raw.size
        raw.copyInto(skeleton, 0, 0, skel.length)
        leftBytes -= skel.length
        for (frag in frags) {
            val insertOffset = frag.insertOffset - skel.offset
            val offset = skel.length + frag.offset
            skeleton.copyInto(
                skeleton,
                insertOffset + frag.length,
                insertOffset,
                skeleton.size - leftBytes
            )
            raw.copyInto(skeleton, insertOffset, offset, offset + frag.length)
            leftBytes -= frag.length
        }
        return String(skeleton, charset)
    }

    private fun getRaw(offset: Int, len: Int): ByteArray {
        val inputStream = getTextRecordInputStream()
        val byteArray = ByteArray(len)
        inputStream.skip(offset.toLong())
        inputStream.read(byteArray)
        return byteArray
    }

    private fun processNCX() {
        val ncx = getNCX() ?: return
        fun fmap(item: NCX): TOC {
            // tag 6 缺省或值不足 2 个时安全取前两位回退 0，不再 item.pos!! / 解构越界导致整本书打不开
            val fid = item.pos?.getOrNull(0) ?: 0
            val off = item.pos?.getOrNull(1) ?: 0
            val href = makePosURI(fid, off)
            return TOC(item.label, href, item.children?.map(::fmap))
        }
        toc = ncx.map(::fmap)
    }

    private fun makePosURI(fid: Int, off: Int): String {
        val encodedFid = fid.toString(32).uppercase(Locale.ROOT).padStart(4, '0')
        val encodedOff = off.toString(32).uppercase(Locale.ROOT).padStart(10, '0')
        return "kindle:pos:fid:$encodedFid:off:$encodedOff"
    }

    private fun processSections() {
        sections = skelTable.fold(arrayListOf()) { arr, skel ->
            val last = arr.lastOrNull()
            val index = arr.size
            val fragStart = last?.fragEnd ?: 0
            val fragEnd = fragStart + skel.numFrag
            val frags = fragTable.drop(fragStart.coerceAtLeast(0)).take((fragEnd - fragStart).coerceAtLeast(0))
            val length = skel.length + frags.sumOf { it.length }
            val totalLength = (last?.totalLength ?: 0) + length
            val href = frags.firstOrNull()?.let { makePosURI(it.index, 0) } ?: ""
            val section = KF8Section(index, skel, frags, fragEnd, length, totalLength, href)
            last?.next = section
            arr.add(section)
            arr
        }
    }

    private fun readFragTable() {
        val fragData = getIndexData(kf8.frag)
        // 缺标签（valueCount=0 时 tagValues 为空列表）或 label 非数字时回退默认值，不抛越界/NumberFormatException/NPE；
        // 保持槽位不删除条目，避免骨架与片段按序切片配对错位。
        fragTable = fragData.table.map { indexEntry ->
            val tagMap = indexEntry.tagMap
            val selectorOffset = tagMap[2]?.tagValues?.getOrNull(0)
            Fragment(
                indexEntry.label.trim().toIntOrNull() ?: 0,
                selectorOffset?.let { fragData.cncx[it] } ?: "",
                tagMap[4]?.tagValues?.getOrNull(0) ?: 0,
                tagMap[6]?.tagValues?.getOrNull(0) ?: 0,
                tagMap[6]?.tagValues?.getOrNull(1) ?: 0
            )
        }
    }

    private fun readSkelTable() {
        skelTable = getIndexData(kf8.skel).table.mapIndexed { index, indexEntry ->
            val tagMap = indexEntry.tagMap
            Skeleton(
                index,
                indexEntry.label,
                tagMap[1]?.tagValues?.getOrNull(0) ?: 0,
                tagMap[6]?.tagValues?.getOrNull(0) ?: 0,
                tagMap[6]?.tagValues?.getOrNull(1) ?: 0,
            )
        }
    }

    private fun readFdstTable() {
        try {
            val fdstBuffer = getRecord(kf8.fdst)
            val fdstHeader = readFdstHeader(fdstBuffer)
            fdstTableStarts = IntArray(fdstHeader.numEntries)
            fdstTableEnds = IntArray(fdstHeader.numEntries)
            fdstBuffer.position(12)
            for (i in 0..<fdstHeader.numEntries) {
                fdstTableStarts!![i] = fdstBuffer.readUInt32()
                fdstTableEnds!![i] = fdstBuffer.readUInt32()
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun readFdstHeader(buffer: ByteBuffer): FdstHeader {
        val magic = buffer.readString(0, 4)
        if (magic != "FDST") error("Missing FDST record")
        val numEntries = buffer.readUInt32(8)
        return FdstHeader(magic, numEntries)
    }

    companion object {
        val kindlePosRegex = "kindle:pos:fid:(\\w+):off:(\\w+)".toRegex()

        internal fun parseKindlePosUri(href: String): KF8Pos? {
            val match = kindlePosRegex.find(href) ?: return null
            val fid = match.groupValues[1].toIntOrNull(32) ?: return null
            val off = match.groupValues[2].toIntOrNull(32) ?: return null
            return KF8Pos(fid, off)
        }
        val kindleResourceRegex =
            "kindle:(flow|embed):(\\w+)(?:\\?mime=(\\w+/[-+.\\w]+))?".toRegex()
    }

}

/**
 * 纯字节拼装：把片段按插入位置写入骨架缓冲区，并按起点偏移与末尾截断长度裁剪。
 * 抽成独立函数以便不依赖 PDB 文件直接验证边界（含最后一章无下一位置的场景）。
 */
internal fun assembleKf8Body(
    raw: ByteArray,
    skelLength: Int,
    skelOffset: Int,
    frags: List<io.legado.app.lib.mobi.entities.Fragment>,
    initialDroppedLength: Int,
    posOffset: Int,
    lastFragDroppedLength: Int,
): ByteArray {
    val length = skelLength + frags.sumOf { it.length }
    val skeleton = ByteArray(length - posOffset - lastFragDroppedLength)
    var leftBytes = skeleton.size
    var droppedFragsLength = initialDroppedLength
    raw.copyInto(skeleton, 0, 0, skelLength)
    leftBytes -= skelLength
    for ((i, frag) in frags.withIndex()) {
        val insertOffset = frag.insertOffset - skelOffset - droppedFragsLength
        val offset = skelLength + frag.offset
        val start = if (i == 0) posOffset else 0
        val end = frag.length - if (i == frags.lastIndex) lastFragDroppedLength else 0
        val insertLength = end - start
        skeleton.copyInto(skeleton, insertOffset + insertLength, insertOffset, skeleton.size - leftBytes)
        raw.copyInto(skeleton, insertOffset, offset + start, offset + end)
        leftBytes -= insertLength
        if (i == 0) {
            droppedFragsLength += posOffset
        }
    }
    return skeleton
}
