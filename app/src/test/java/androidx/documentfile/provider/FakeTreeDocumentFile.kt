package androidx.documentfile.provider

import android.net.Uri
import java.util.UUID

/** 内存模拟 SAF 树目录：每个文档有独立 URI 与字节内容，renameTo 同步更新名字。 */
class FakeTreeDocumentFile private constructor(
    private val node: Node,
    private val tree: MutableList<Node>,
    private val shared: Shared,
) : DocumentFile(null) {

    private class Node(
        val uri: Uri = Uri.parse("content://fake.provider/document/${UUID.randomUUID()}"),
        var name: String,
        var data: ByteArray? = null,
        val isDir: Boolean = false,
        var deleted: Boolean = false,
    )

    private class Shared(var failOnceName: String? = null)

    constructor(name: String = "root") : this(Node(name = name, isDir = true), mutableListOf(), Shared())

    var failOnceTargetRename: String?
        get() = shared.failOnceName
        set(value) { shared.failOnceName = value }

    private fun wrap(node: Node) = FakeTreeDocumentFile(node, tree, shared)

    override fun createFile(type: String, displayName: String): DocumentFile? {
        val name = displayName
        if (tree.any { !it.deleted && it.name == name }) return null
        val n = Node(name = name, data = ByteArray(0), isDir = false)
        tree.add(n)
        return wrap(n)
    }

    override fun createDirectory(displayName: String): DocumentFile? = null

    override fun getUri(): Uri = node.uri
    override fun getName(): String = node.name
    override fun getType(): String? = if (node.isDir) null else "application/zip"
    override fun isDirectory(): Boolean = node.isDir && !node.deleted
    override fun isFile(): Boolean = !node.isDir && !node.deleted
    override fun isVirtual(): Boolean = false
    override fun lastModified(): Long = 0L
    override fun length(): Long = node.data?.size?.toLong() ?: 0L
    override fun canRead(): Boolean = true
    override fun canWrite(): Boolean = true
    override fun delete(): Boolean {
        node.deleted = true
        tree.removeAll { it.deleted }
        return true
    }
    override fun exists(): Boolean = !node.deleted
    override fun listFiles(): Array<DocumentFile> = tree.filter { !it.deleted }.map(::wrap).toTypedArray()

    override fun findFile(displayName: String): DocumentFile? =
        tree.firstOrNull { !it.deleted && it.name == displayName }?.let(::wrap)

    override fun renameTo(displayName: String): Boolean {
        if (shared.failOnceName == displayName) {
            shared.failOnceName = null
            return false
        }
        node.name = displayName
        return true
    }

    fun writeData(bytes: ByteArray) { node.data = bytes }
    fun readData(): ByteArray = node.data ?: ByteArray(0)
    fun allNames(): List<String> = tree.filter { !it.deleted }.map { it.name }
}
