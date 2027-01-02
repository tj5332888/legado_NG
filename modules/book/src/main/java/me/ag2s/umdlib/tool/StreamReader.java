package me.ag2s.umdlib.tool;


import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;

public class StreamReader {
    private final InputStream is;

    public long getOffset() {
        return offset;
    }

    public void setOffset(long offset) {
        this.offset = offset;
    }

    public long getSize() {
        return size;
    }

    public void setSize(long size) {
        this.size = size;
    }

    private long offset;
    private long size;

    public StreamReader(InputStream inputStream) throws IOException {
        this.is = inputStream;
    }

    private void readFully(byte[] b, int off, int len) throws IOException {
        if (off < 0 || len < 0 || len > b.length - off) {
            throw new IndexOutOfBoundsException();
        }
        int total = 0;
        while (total < len) {
            int n = is.read(b, off + total, len - total);
            if (n < 0) {
                throw new EOFException("Unexpected end of UMD stream: expected " + len + " bytes, got " + total);
            }
            if (n == 0) {
                // 防御性处理异常 InputStream 的 0 返回，退化为单字节读防止忙循环
                int one = is.read();
                if (one < 0) {
                    throw new EOFException("Unexpected end of UMD stream: expected " + len + " bytes, got " + total);
                }
                b[off + total] = (byte) one;
                total++;
                offset++;
            } else {
                total += n;
                offset += n;
            }
        }
    }

    public short readUint8() throws IOException {
        int b = is.read();
        if (b < 0) {
            throw new EOFException("Unexpected end of UMD stream in readUint8");
        }
        offset++;
        return (short) (b & 0xFF);
    }

    public byte readByte() throws IOException {
        int b = is.read();
        if (b < 0) {
            throw new EOFException("Unexpected end of UMD stream in readByte");
        }
        offset++;
        return (byte) b;
    }

    private static final int MAX_SINGLE_READ_BYTES = 64 * 1024 * 1024;

    public byte[] readBytes(int len) throws IOException {
        if (len < 0) {
            throw new IllegalArgumentException("Length must >= 0: " + len);
        }
        // 畸形 UMD 可在 32 位节长字段里声明 GB 级长度：若先 new byte[len] 小文件也会 OOM 闪退。
        // 先做上限保护，再按固定小块读入，流提前结束抛 EOFException 且 offset 只累计真实字节。
        if (len > MAX_SINGLE_READ_BYTES) {
            throw new IOException("UMD declared section size exceeds safe limit: " + len);
        }
        if (len == 0) {
            return new byte[0];
        }
        int chunkSize = Math.min(len, 8192);
        byte[] chunk = new byte[chunkSize];
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream(chunkSize);
        int remaining = len;
        while (remaining > 0) {
            int n = Math.min(remaining, chunkSize);
            readFully(chunk, 0, n);
            out.write(chunk, 0, n);
            remaining -= n;
        }
        return out.toByteArray();
    }

    public String readHex(int len) throws IOException {
        if (len < 1) {
            throw new IllegalArgumentException("Length must > 0: " + len);
        }
        return UmdUtils.toHex(readBytes(len));
    }

    public short readShort() throws IOException {
        byte[] b = readBytes(2);
        return (short) (((b[0] & 0xFF) << 8) | ((b[1] & 0xFF) << 0));
    }

    public short readShortLe() throws IOException {
        byte[] b = readBytes(2);
        return (short) (((b[1] & 0xFF) << 8) | ((b[0] & 0xFF) << 0));
    }

    public int readInt() throws IOException {
        byte[] b = readBytes(4);
        return ((b[0] & 0xFF) << 24) | ((b[1] & 0xFF) << 16) |
                ((b[2] & 0xFF) << 8) | ((b[3] & 0xFF) << 0);
    }

    public int readIntLe() throws IOException {
        byte[] b = readBytes(4);
        return ((b[3] & 0xFF) << 24) | ((b[2] & 0xFF) << 16) |
                ((b[1] & 0xFF) << 8) | ((b[0] & 0xFF) << 0);
    }

    public void skip(int len) throws IOException {
        if (len <= 0) return;
        int remaining = len;
        while (remaining > 0) {
            long skipped = is.skip(remaining);
            if (skipped > 0) {
                offset += skipped;
                remaining -= (int) skipped;
            } else {
                int one = is.read();
                if (one < 0) {
                    throw new EOFException("Unexpected end of UMD stream in skip: remaining " + remaining);
                }
                offset++;
                remaining--;
            }
        }
    }


    public byte[] read(byte[] b) throws IOException {
        readFully(b, 0, b.length);
        return b;
    }

    public byte[] read(byte[] b, int off, int len) throws IOException {
        readFully(b, off, len);
        return b;
    }


}
