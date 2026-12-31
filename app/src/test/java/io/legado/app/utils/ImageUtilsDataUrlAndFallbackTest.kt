package io.legado.app.utils

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageUtilsDataUrlAndFallbackTest {

    private val pngHeader = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
    private val jpegHeader = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())

    @Test
    fun isImageBytesRecognizesCommonFormatsAndRejectsRandomBytes() {
        assertTrue(ImageUtils.isImageBytes(pngHeader))
        assertTrue(ImageUtils.isImageBytes(jpegHeader))
        assertTrue(ImageUtils.isImageBytes("GIF89a".toByteArray()))
        assertTrue(ImageUtils.isImageBytes("GIF87a".toByteArray()))
        assertTrue(ImageUtils.isImageBytes("BM1234".toByteArray()))
        assertTrue(ImageUtils.isImageBytes("RIFF0000WEBP".toByteArray()))
        assertTrue(ImageUtils.isImageBytes(byteArrayOf(0, 0, 0, 24, 'f'.code.toByte(), 't'.code.toByte(), 'y'.code.toByte(), 'p'.code.toByte(), 0, 0, 0, 0)))

        assertFalse(ImageUtils.isImageBytes(byteArrayOf(1, 2, 3, 4, 5)))
        assertFalse(ImageUtils.isImageBytes(byteArrayOf(1, 2, 3)))
        assertFalse(ImageUtils.isImageBytes(ByteArray(0)))
    }

    @Test
    fun failedOrCorruptDecryptionFallsBackToOriginalValidImage() {
        // 原图是 PNG，规则失效返回垃圾字节或抛异常（decoded=null）时应保留原图。
        val corruptOut = byteArrayOf(9, 9, 9, 9, 9)
        assertArrayEquals(pngHeader, ImageUtils.selectDecodedImageBytes(pngHeader, corruptOut))
        assertArrayEquals(pngHeader, ImageUtils.selectDecodedImageBytes(pngHeader, null))
    }

    @Test
    fun genuineEncryptedBytesAreReplacedByDecodedImageAndNullOnlyWhenNeitherIsImage() {
        val encryptedIn = byteArrayOf(11, 22, 33, 44)
        assertArrayEquals(pngHeader, ImageUtils.selectDecodedImageBytes(encryptedIn, pngHeader))
        assertNull(ImageUtils.selectDecodedImageBytes(encryptedIn, null))
    }
}
