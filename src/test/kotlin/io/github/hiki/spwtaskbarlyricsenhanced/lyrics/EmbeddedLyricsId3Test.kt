package io.github.hiki.spwtaskbarlyricsenhanced.lyrics

import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * 原版 ID3 歌词解析的两个暗雷：
 * 1. SYLT（同步歌词，正文是「文本 + 4 字节时间戳」的二进制序列）被当 USLT
 *    文本解码——时间戳字节混进歌词，还会抢先占位挤掉真正的 USLT；
 * 2. ID3v2.3 扩展头长度不含自身 4 字节，旧逻辑少跳 4 字节，
 *    后续帧扫描从中间开始 → 整个标签判废、歌词丢失。
 */
class EmbeddedLyricsId3Test {

    private fun syncSafe(n: Int) = byteArrayOf(
        ((n ushr 21) and 0x7F).toByte(), ((n ushr 14) and 0x7F).toByte(),
        ((n ushr 7) and 0x7F).toByte(), (n and 0x7F).toByte()
    )

    private fun be32(n: Int) = byteArrayOf(
        (n ushr 24).toByte(), ((n ushr 16) and 0xFF).toByte(),
        ((n ushr 8) and 0xFF).toByte(), (n and 0xFF).toByte()
    )

    private fun frame(id: String, payload: ByteArray, v24: Boolean): ByteArray =
        id.toByteArray(Charsets.ISO_8859_1) +
            (if (v24) syncSafe(payload.size) else be32(payload.size)) +
            byteArrayOf(0, 0) + payload

    private fun tag(body: ByteArray, v24: Boolean, extHeader: Boolean = false): ByteArray {
        val ext = if (!extHeader) ByteArray(0) else {
            // v2.3 扩展头：长度字段不含自身 4 字节，写 6（flags 2 + padding 4）
            be32(6) + ByteArray(6)
        }
        val content = ext + body
        return "ID3".toByteArray(Charsets.ISO_8859_1) +
            byteArrayOf(if (v24) 4 else 3, 0, (if (extHeader) 0x40 else 0).toByte()) +
            syncSafe(content.size) + content
    }

    private fun uslt(text: String): ByteArray =
        byteArrayOf(3) + "eng".toByteArray(Charsets.ISO_8859_1) + byteArrayOf(0) +
            text.toByteArray(Charsets.UTF_8)

    private fun sylt(vararg words: String): ByteArray {
        // 编码(3=UTF-8) + 语言(3) + 描述(终止符) + 内容类型 + 时间戳格式(1=毫秒) + 词条
        var out = byteArrayOf(3) + "eng".toByteArray(Charsets.ISO_8859_1) + byteArrayOf(0, 1, 1)
        for ((i, w) in words.withIndex()) {
            out += w.toByteArray(Charsets.UTF_8) + byteArrayOf(0) + be32(i * 500)
        }
        return out
    }

    private fun file(tagBytes: ByteArray): File {
        val f = Files.createTempFile("id3-lyrics-test-", ".mp3").toFile()
        f.deleteOnExit()
        f.writeBytes(tagBytes)
        return f
    }

    @Test
    fun `sylt only produces no garbage lyrics`() {
        val t = tag(frame("SYLT", sylt("Hello", "world"), v24 = false), v24 = false)
        assertNull(EmbeddedLyrics.read(file(t)), "SYLT 的二进制时间戳绝不能变成歌词文本")
    }

    @Test
    fun `uslt wins even when sylt comes first`() {
        val t = tag(
            frame("SYLT", sylt("Hello", "world"), v24 = false) +
                frame("USLT", uslt("歌词测试"), v24 = false),
            v24 = false
        )
        assertEquals("歌词测试", EmbeddedLyrics.read(file(t)), "SYLT 不能抢先占位挤掉 USLT")
    }

    @Test
    fun `id3v23 extended header does not hide uslt`() {
        val t = tag(frame("USLT", uslt("你好世界"), v24 = false), v24 = false, extHeader = true)
        assertEquals("你好世界", EmbeddedLyrics.read(file(t)))
    }

    @Test
    fun `plain id3v24 uslt still works`() {
        val t = tag(frame("USLT", uslt("正常歌词"), v24 = true), v24 = true)
        assertEquals("正常歌词", EmbeddedLyrics.read(file(t)))
    }
}