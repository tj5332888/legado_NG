package me.ag2s.epublib.util.zip;


import androidx.annotation.NonNull;

import java.io.IOException;
import java.io.InputStream;
import java.util.Enumeration;
import java.util.zip.ZipFile;

/**
 * 对ZipFile的包装
 */

public class ZipFileWrapper {
    @NonNull
    private final Object zipFile;


    public void checkType() {
        if (zipFile instanceof java.util.zip.ZipFile || zipFile instanceof AndroidZipFile) {
        } else {
            throw new RuntimeException("使用了不支持的类");
        }
    }

    public ZipFileWrapper(@NonNull ZipFile zipFile) {
        this.zipFile = zipFile;
        checkType();
    }

    public ZipFileWrapper(@NonNull AndroidZipFile zipFile) {
        this.zipFile = zipFile;
        checkType();
    }

    public String getName() {
        checkType();
        if (zipFile instanceof java.util.zip.ZipFile) {
            return ((ZipFile) zipFile).getName();
        } else if (zipFile instanceof AndroidZipFile) {
            return ((AndroidZipFile) zipFile).getName();
        } else {
            return null;
        }
    }

    public String getComment() {
        checkType();
        if (zipFile instanceof java.util.zip.ZipFile) {
            return ((ZipFile) zipFile).getComment();
        } else if (zipFile instanceof AndroidZipFile) {
            // AndroidZipFile 不支持读取 zip 归档注释，返回 null 而非错误地返回文件路径 getName()
            return null;
        } else {
            return null;
        }
    }

    public ZipEntryWrapper getEntry(String name) {
        checkType();
        // 底层找不到条目时返回 null（原写法把 null 包进 ZipEntryWrapper 触发 checkType 抛
        // "使用了不支持的类" RuntimeException，使 EpubResourceProvider 的 zipEntry==null 分支失效）
        if (zipFile instanceof java.util.zip.ZipFile) {
            java.util.zip.ZipEntry entry = ((ZipFile) zipFile).getEntry(name);
            return entry != null ? new ZipEntryWrapper(entry) : null;
        } else if (zipFile instanceof AndroidZipFile) {
            AndroidZipEntry entry = ((AndroidZipFile) zipFile).getEntry(name);
            return entry != null ? new ZipEntryWrapper(entry) : null;
        } else {
            return null;
        }
    }

    public Enumeration entries() {
        checkType();
        if (zipFile instanceof java.util.zip.ZipFile) {
            return ((ZipFile) zipFile).entries();

        } else if (zipFile instanceof AndroidZipFile) {
            return ((AndroidZipFile) zipFile).entries();
        } else {
            return null;
        }
    }

    public InputStream getInputStream(ZipEntryWrapper entry) throws IOException {
        checkType();
        if (zipFile instanceof java.util.zip.ZipFile) {
            return ((ZipFile) zipFile).getInputStream(entry.getZipEntry());
        } else if (zipFile instanceof AndroidZipFile) {
            return ((AndroidZipFile) zipFile).getInputStream(entry.getAndroidZipEntry());
        } else {
            return null;
        }
    }

    public void close() throws IOException {
        checkType();
        if (zipFile instanceof java.util.zip.ZipFile) {
            ((ZipFile) zipFile).close();
        } else if (zipFile instanceof AndroidZipFile) {
            ((AndroidZipFile) zipFile).close();
        }
    }


}
