package com.example.maixcam.utils;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

public class MjpegInputStream extends InputStream {
    private final BufferedInputStream in;
    private final byte[] boundary;
    private final ByteArrayOutputStream jpegBuffer = new ByteArrayOutputStream();
    private byte[] currentJpeg;
    private int pos;
    private boolean eof = false;

    public MjpegInputStream(InputStream in, String boundary) {
        this.in = new BufferedInputStream(in, 4096);
        this.boundary = ("--" + boundary).getBytes();
    }

    public byte[] readNextFrame() throws IOException {
        jpegBuffer.reset();
        boolean readingContent = false;
        int contentLength = -1;

        while (true) {
            String line = readLine();
            if (line == null) {
                throw new IOException("Stream ended unexpectedly");
            }
            if (line.isEmpty()) {
                if (readingContent) {
                    // 读取 JPEG 数据
                    if (contentLength > 0) {
                        byte[] data = new byte[contentLength];
                        int read = 0;
                        while (read < contentLength) {
                            int r = in.read(data, read, contentLength - read);
                            if (r == -1) break;
                            read += r;
                        }
                        jpegBuffer.write(data, 0, read);
                    } else {
                        // 没有 Content-Length，一直读到 boundary
                        int b;
                        while ((b = in.read()) != -1) {
                            jpegBuffer.write(b);
                            if (endsWithBoundary(jpegBuffer)) {
                                // 移除 boundary 标记
                                byte[] raw = jpegBuffer.toByteArray();
                                int len = raw.length - boundary.length - 2; // 去掉 \r\n--boundary
                                if (len > 0) {
                                    currentJpeg = new byte[len];
                                    System.arraycopy(raw, 0, currentJpeg, 0, len);
                                }
                                pos = 0;
                                eof = false;
                                return currentJpeg;
                            }
                        }
                    }
                    // 读取 boundary 结束符
                    String end = readLine(); // 应该是空行或 boundary
                    if (end != null && end.startsWith("--")) {
                        currentJpeg = jpegBuffer.toByteArray();
                        pos = 0;
                        eof = false;
                        return currentJpeg;
                    }
                }
                readingContent = true;
            } else if (line.startsWith("Content-Length:")) {
                try {
                    contentLength = Integer.parseInt(line.substring(15).trim());
                } catch (NumberFormatException e) {
                    contentLength = -1;
                }
            } else if (line.startsWith("--" + new String(boundary).substring(2))) {
                // 下一帧开始
                if (jpegBuffer.size() > 0) {
                    currentJpeg = jpegBuffer.toByteArray();
                    pos = 0;
                    eof = false;
                    return currentJpeg;
                }
            }
        }
    }

    private boolean endsWithBoundary(ByteArrayOutputStream baos) {
        byte[] data = baos.toByteArray();
        if (data.length < boundary.length) return false;
        for (int i = 0; i < boundary.length; i++) {
            if (data[data.length - boundary.length + i] != boundary[i]) return false;
        }
        return true;
    }

    private String readLine() throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        int b;
        while ((b = in.read()) != -1) {
            if (b == '\n') {
                break;
            } else if (b != '\r') {
                baos.write(b);
            }
        }
        if (b == -1 && baos.size() == 0) return null;
        return baos.toString("UTF-8");
    }

    @Override
    public int read() throws IOException {
        if (currentJpeg == null) {
            return -1;
        }
        if (pos >= currentJpeg.length) {
            eof = true;
            return -1;
        }
        return currentJpeg[pos++] & 0xFF;
    }

    @Override
    public int read(byte[] b, int off, int len) throws IOException {
        if (currentJpeg == null) return -1;
        if (pos >= currentJpeg.length) {
            eof = true;
            return -1;
        }
        int avail = currentJpeg.length - pos;
        int toRead = Math.min(len, avail);
        System.arraycopy(currentJpeg, pos, b, off, toRead);
        pos += toRead;
        return toRead;
    }

    public boolean isEof() {
        return eof;
    }

    @Override
    public void close() throws IOException {
        in.close();
    }
}
