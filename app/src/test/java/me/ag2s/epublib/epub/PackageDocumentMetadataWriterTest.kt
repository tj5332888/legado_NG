package me.ag2s.epublib.epub

import me.ag2s.epublib.domain.Author
import me.ag2s.epublib.domain.EpubBook
import me.ag2s.epublib.domain.Identifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.xmlpull.v1.XmlSerializer
import java.lang.reflect.InvocationHandler
import java.lang.reflect.Proxy

class PackageDocumentMetadataWriterTest {

    private data class WrittenElement(
        val name: String,
        val attrs: MutableMap<String, String> = mutableMapOf(),
        val text: StringBuilder = StringBuilder()
    )

    private fun capture(): Pair<XmlSerializer, List<WrittenElement>> {
        val out = ArrayList<WrittenElement>()
        val stack = ArrayDeque<WrittenElement>()
        var proxyRef: Any? = null
        val handler = InvocationHandler { _, method, args ->
            when (method.name) {
                "startTag" -> {
                    val el = WrittenElement(args[1] as String)
                    out.add(el)
                    stack.addLast(el)
                    proxyRef
                }
                "attribute" -> {
                    val value = args[2] as? String ?: ""
                    stack.last().attrs[args[1] as String] = value
                    proxyRef
                }
                "text" -> {
                    stack.last().text.append(args[0].toString())
                    proxyRef
                }
                "endTag" -> {
                    if (stack.isNotEmpty()) stack.removeLast()
                    proxyRef
                }
                else -> if (method.returnType == Void.TYPE || method.returnType == Void::class.java) null else proxyRef
            }
        }
        val proxy = Proxy.newProxyInstance(XmlSerializer::class.java.classLoader, arrayOf(XmlSerializer::class.java), handler) as XmlSerializer
        proxyRef = proxy
        return proxy to out
    }

    @Test
    fun allIdentifiersArePreservedWhenPrimaryBookIdIsNotFirstInList() {
        val book = EpubBook()
        val id0 = Identifier()
        id0.scheme = "isbn"
        id0.value = "ISBN-000"
        val primary = Identifier()
        primary.scheme = "uuid"
        primary.value = "urn:uuid:primary"
        primary.setBookId(true)
        val id2 = Identifier()
        id2.scheme = "doi"
        id2.value = "DOI-222"
        book.metadata.identifiers.clear()
        book.metadata.addIdentifier(id0)
        book.metadata.addIdentifier(primary)
        book.metadata.addIdentifier(id2)

        val (ser, elements) = capture()
        PackageDocumentMetadataWriter.writeMetaData(book, ser)

        val idTexts = elements.filter { it.name == "identifier" }.map { it.text.toString() }
        assertEquals(
            "主 bookId 为 978/uuid 排第二时，排在第 0 位的 ISBN-000 不能被 subList(1) 漏写",
            listOf("urn:uuid:primary", "ISBN-000", "DOI-222"),
            idTexts
        )
    }

    @Test
    fun authorsWithSingleOrNullPartNamesDoNotEmitNullOrDanglingSeparators() {
        val book = EpubBook()
        book.metadata.authors.clear()
        val single = Author("张三") // firstname="", lastname="张三"
        book.metadata.addAuthor(single)
        val nullLast = Author("李四", null)
        book.metadata.addAuthor(nullLast)
        val western = Author("John", "Doe")
        book.metadata.addAuthor(western)

        val (ser, elements) = capture()
        PackageDocumentMetadataWriter.writeMetaData(book, ser)

        val creators = elements.filter { it.name == "creator" }
        assertEquals(3, creators.size)
        assertEquals("张三", creators[0].text.toString())
        assertEquals("张三", creators[0].attrs["file-as"])
        assertEquals("李四", creators[1].text.toString())
        assertFalse(creators[1].text.toString().contains("null"))
        assertEquals("John Doe", creators[2].text.toString())
        assertEquals("Doe, John", creators[2].attrs["file-as"])
    }
}
