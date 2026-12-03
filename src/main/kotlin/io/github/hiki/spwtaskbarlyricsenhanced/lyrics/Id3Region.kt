package io.github.hiki.spwtaskbarlyricsenhanced.lyrics

import java.io.File
import java.io.RandomAccessFile

/**
 * 在 DSF / WAV 容器里定位 ID3v2 标签（本项目自研，MIT）。
 *
 * · **DSF**（DSD Stream File）：按 Sony 规范，头部 20 字节起的 8 字节小端指针
 *   指向文件尾部元数据区，那里是一个完整 ID3v2 标签；
 * · **WAV**：标签（如果有）放在 RIFF 的 `id3 ` 块里，块表按偶数字节对齐。
 *
 * 两种情况都返回「含 10 字节头的完整标签字节」，交给调用方复用各自的 ID3 帧解析。
 */
internal object Id3Region {

    private const val MAX_TAG = 16 * 1024 * 1024

    /** DSF：返回尾部 ID3v2 标签字节。 */
    fun inDsf(file: File): ByteArray? {
        if (file.length() < 28) return null
        try {
            RandomAccessFile(file, "r").use { raf ->
                val head = ByteArray(28)
                if (readN(raf, head) != 28) return null
                if (String(head, 0, 4, Charsets.ISO_8859_1) != "DSD ") return null
                var pointer = 0L
                for (i in 0 until 8) pointer = pointer or ((head[20 + i].toLong() and 0xFF) shl (8 * i))
                if (pointer in 28 until file.length()) {
                    raf.seek(pointer)
                    readTag(raf)?.let { return it }
                }
            }
            // 兜底：少数工具不写指针、但把 ID3 追加在文件尾
            return scanTailForId3(file)
        } catch (_: Throwable) {
            return null
        }
    }

    /** WAV：返回 RIFF `id3 ` 块里的 ID3v2 标签字节。 */
    fun inWav(file: File): ByteArray? {
        try {
            RandomAccessFile(file, "r").use { raf ->
                val head = ByteArray(12)
                if (readN(raf, head) != 12) return null
                if (String(head, 0, 4, Charsets.ISO_8859_1) != "RIFF") return null
                if (String(head, 8, 4, Charsets.ISO_8859_1) != "WAVE") return null
                var guard = 0
                while (guard++ < 512) {
                    val h = ByteArray(8)
                    if (readN(raf, h) != 8) return null
                    val id = String(h, 0, 4, Charsets.ISO_8859_1)
                    var size = 0L
                    for (i in 0 until 4) size = size or ((h[4 + i].toLong() and 0xFF) shl (8 * i))
                    if (id == "id3 " || id == "ID3 ") {
                        if (size <= 0 || size > MAX_TAG) return null
                        val data = ByteArray(size.toInt())
                        return if (readN(raf, data) == data.size) data else null
                    }
                    // 块按偶数字节对齐；size=0 之类的畸形直接止损
                    val skip = size + (size and 1L)
                    if (skip <= 0) return null
                    if (raf.filePointer + skip > file.length()) return null
                    raf.seek(raf.filePointer + skip)
                }
            }
            return null
        } catch (_: Throwable) {
            return null
        }
    }

    /**
     * AIFF / AIFF-C：顶层 `ID3 ` 块里的 ID3v2 标签。
     *
     * AIFF 的块长度是**大端**、且块按偶数字节对齐（与 WAV 的小端相反）。
     */
    fun inAiff(file: File): ByteArray? {
        try {
            RandomAccessFile(file, "r").use { raf ->
                val head = ByteArray(12)
                if (readN(raf, head) != 12) return null
                if (String(head, 0, 4, Charsets.ISO_8859_1) != "FORM") return null
                val form = String(head, 8, 4, Charsets.ISO_8859_1)
                if (form != "AIFF" && form != "AIFC") return null

                var guard = 0
                while (guard++ < 512) {
                    val h = ByteArray(8)
                    if (readN(raf, h) != 8) return null
                    val id = String(h, 0, 4, Charsets.ISO_8859_1)
                    val size = ((h[4].toLong() and 0xFF) shl 24) or
                        ((h[5].toLong() and 0xFF) shl 16) or
                        ((h[6].toLong() and 0xFF) shl 8) or
                        (h[7].toLong() and 0xFF)
                    if (id == "ID3 " || id == "id3 ") {
                        if (size <= 0 || size > MAX_TAG) return null
                        val data = ByteArray(size.toInt())
                        return if (readN(raf, data) == data.size) data else null
                    }
                    val skip = size + (size and 1L)
                    if (skip <= 0 || raf.filePointer + skip > file.length()) return null
                    raf.seek(raf.filePointer + skip)
                }
            }
            return null
        } catch (_: Throwable) {
            return null
        }
    }

    /** 从当前位置读一个完整 ID3v2 标签（头 + syncsafe 声明的体）。 */
    private fun readTag(raf: RandomAccessFile): ByteArray? {
        val head = ByteArray(10)
        if (readN(raf, head) != 10) return null
        if (String(head, 0, 3, Charsets.ISO_8859_1) != "ID3") return null
        val size = ((head[6].toInt() and 0x7F) shl 21) or
            ((head[7].toInt() and 0x7F) shl 14) or
            ((head[8].toInt() and 0x7F) shl 7) or
            (head[9].toInt() and 0x7F)
        if (size <= 0 || size > MAX_TAG) return null
        val body = ByteArray(size)
        if (readN(raf, body) != size) return null
        return head + body
    }

    /** 兜底：在文件尾部缓冲里搜 "ID3" 魔数并校验标签长度。 */
    private fun scanTailForId3(file: File): ByteArray? {
        val tailSize = minOf(file.length(), 2L * 1024 * 1024).toInt()
        if (tailSize < 16) return null
        val tail = ByteArray(tailSize)
        RandomAccessFile(file, "r").use { raf ->
            raf.seek(file.length() - tailSize)
            if (readN(raf, tail) != tailSize) return null
        }
        var i = 0
        while (i + 10 <= tail.size) {
            if (tail[i] == 'I'.code.toByte() && tail[i + 1] == 'D'.code.toByte() && tail[i + 2] == '3'.code.toByte()) {
                val size = ((tail[i + 6].toInt() and 0x7F) shl 21) or
                    ((tail[i + 7].toInt() and 0x7F) shl 14) or
                    ((tail[i + 8].toInt() and 0x7F) shl 7) or
                    (tail[i + 9].toInt() and 0x7F)
                if (size in 1..MAX_TAG && i + 10 + size <= tail.size) {
                    return tail.copyOfRange(i, i + 10 + size)
                }
            }
            i++
        }
        return null
    }

    /** 精确读 n 字节；读不满返回实际读到的字节数。 */
    private fun readN(raf: RandomAccessFile, buf: ByteArray): Int {
        return try {
            raf.readFully(buf)
            buf.size
        } catch (_: Throwable) {
            -1
        }
    }
}