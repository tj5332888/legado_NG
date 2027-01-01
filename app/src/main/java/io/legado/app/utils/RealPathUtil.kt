package io.legado.app.utils

import android.annotation.SuppressLint
import android.content.ContentUris
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.core.provider.DocumentsContractCompat

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException

@Suppress("unused")
object RealPathUtil {
    /**
     * Method for return file path of Gallery image
     * @return path of the selected image file from gallery
     */
    private var filePathUri: Uri? = null

    fun getPath(context: Context, uri: Uri): String? {
        //check here to KITKAT or new version
        @SuppressLint("ObsoleteSdkInt")
        val isKitKat = Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT
        filePathUri = uri
        // DocumentProvider
        if (isKitKat && DocumentsContract.isDocumentUri(context, uri)) { // ExternalStorageProvider
            if (isExternalStorageDocument(uri)) {
                val docId = DocumentsContract.getDocumentId(uri)
                externalStoragePathFromDocId(docId)?.let { return it }
            } else if (isDownloadsDocument(uri)) {
                val id = DocumentsContract.getDocumentId(uri)
                // Android 10+ 下载文档常见 raw: 直接路径 ID，原样取出；纯数字 ID 才走 ContentUris 拼接查 _data
                if (id.startsWith("raw:")) return id.substringAfter("raw:")
                val numericId = id.toLongOrNull() ?: return null
                val contentUri = ContentUris.withAppendedId(
                    Uri.parse("content://downloads/public_downloads"),
                    numericId
                )
                return getDataColumn(context, contentUri, null, null)
            } else if (isMediaDocument(uri)) {
                val docId = DocumentsContract.getDocumentId(uri)
                val colon = docId.indexOf(':')
                if (colon <= 0 || colon == docId.lastIndex) return null
                val type = docId.substring(0, colon)
                val contentUri: Uri? = when (type) {
                    "image" -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                    "video" -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                    "audio" -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
                    else -> null
                } ?: return null
                val selection = "_id=?"
                val selectionArgs = arrayOf(docId.substring(colon + 1))
                return getDataColumn(context, contentUri, selection, selectionArgs)
            }
        } else if (DocumentsContractCompat.isTreeUri(uri)) {
            if (isExternalStorageDocument(uri)) {
                val docId = DocumentsContract.getTreeDocumentId(uri)
                externalStoragePathFromDocId(docId)?.let { return it }
            }
        } else if ("content".equals(uri.scheme, ignoreCase = true)) { // Return the remote address
            return if (isGooglePhotosUri(uri)) uri.lastPathSegment
            else getDataColumn(context, uri, null, null)
        } else if ("file".equals(uri.scheme, ignoreCase = true)) {
            return uri.path
        }
        return uri.path
    }

    fun getTreePath(uri: Uri): String? {
        if (!DocumentsContractCompat.isTreeUri(uri) || !isExternalStorageDocument(uri)) {
            return null
        }
        val docId = DocumentsContract.getTreeDocumentId(uri)
        return externalStoragePathFromDocId(docId)
    }

    /**
     * 从 externalstorage 文档 ID（形如 primary:dir/sub 或根目录 primary）解析真实路径：
     * - 无冒号或冒号后为空只返回外部存储根目录，不抛 split[1] 越界；
     * - 用 indexOf(':') 取首冒号后的完整相对路径，保留文件名中后续的冒号不被截断。
     */
    private fun externalStoragePathFromDocId(docId: String): String? {
        val colon = docId.indexOf(':')
        val type = if (colon >= 0) docId.substring(0, colon) else docId
        if (!"primary".equals(type, ignoreCase = true)) return null
        val relative = if (colon >= 0) docId.substring(colon + 1) else ""
        val root = Environment.getExternalStorageDirectory().toString()
        return if (relative.isEmpty()) root else "$root/$relative"
    }

    /**
     * Get the value of the data column for this Uri. This is useful for
     * MediaStore Uris, and other file-based ContentProviders.
     *
     * @param context The context.
     * @param uri The Uri to query.
     * @param selection (Optional) Filter used in the query.
     * @param selectionArgs (Optional) Selection arguments used in the query.
     * @return The value of the _data column, which is typically a file path.
     */
    private fun getDataColumn(
        context: Context, uri: Uri?, selection: String?,
        selectionArgs: Array<String>?
    ): String? {
        var cursor: Cursor? = null
        val column = "_data"
        val projection = arrayOf(
            column
        )
        try {
            cursor =
                context.contentResolver.query(uri!!, projection, selection, selectionArgs, null)
            if (cursor != null && cursor.moveToFirst()) {
                val index = cursor.getColumnIndexOrThrow(column)
                return cursor.getString(index)
            }
        } catch (e: IllegalArgumentException) {
            e.printOnDebug()
            val file = File(context.cacheDir, "tmp")
            val filePath = file.absolutePath
            try {
                return context.contentResolver.openFileDescriptor(filePathUri!!, "r")?.use {
                    val fd = it.fileDescriptor
                    FileInputStream(fd).use { fis ->
                        FileOutputStream(filePath).use { fos ->
                            fis.copyTo(fos)
                        }
                    }
                    File(filePath).absolutePath
                }
            } catch (e: IOException) {
                e.printStackTrace()
            }
        } finally {
            cursor?.close()
        }
        return null
    }

    /**
     * @param uri The Uri to check.
     * @return Whether the Uri authority is ExternalStorageProvider.
     */
    private fun isExternalStorageDocument(uri: Uri): Boolean {
        return "com.android.externalstorage.documents" == uri.authority
    }

    /**
     * @param uri The Uri to check.
     * @return Whether the Uri authority is DownloadsProvider.
     */
    private fun isDownloadsDocument(uri: Uri): Boolean {
        return "com.android.providers.downloads.documents" == uri.authority
    }

    /**
     * @param uri The Uri to check.
     * @return Whether the Uri authority is MediaProvider.
     */
    private fun isMediaDocument(uri: Uri): Boolean {
        return "com.android.providers.media.documents" == uri.authority
    }

    /**
     * @param uri The Uri to check.
     * @return Whether the Uri authority is Google Photos.
     */
    private fun isGooglePhotosUri(uri: Uri): Boolean {
        return "com.google.android.apps.photos.content" == uri.authority
    }
}