package io.github.hiki.spwtaskbarlyricsenhanced.lyrics

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

/**
 * MP4 标签提取回归测试（用户反馈：m4a 封面不显示、歌词乱码）。
 *
 * 用合成 MP4 字节流覆盖：
 * · covr 封面字节精确提取（不多不少）
 * · ©lyr 歌词精确提取（尾部垃圾不串入——v1.1.6 及以前解码到缓冲区尾 = 乱码）
 * · GBK 编码的 ©lyr 正确还原（乱码回归）
 * · meta 原子 4 字节 preface 处理
 */
class Mp4TagsTest {

    private fun be32(v: Int) = byteArrayOf(
        (v ushr 24).toByte(), (v ushr 16).toByte(), (v ushr 8).toByte(), v.toByte()
    )

    private fun atom(type: String, payload: ByteArray): ByteArray {
        val t = type.toByteArray(Charsets.ISO_8859_1)
        return be32(payload.size + 8) + t + payload
    }

    /** `data` 原子：[size]['data'][类型/语言:8][内容]。 */
    private fun dataAtom(kind: Int, content: ByteArray): ByteArray {
        val payload = byteArrayOf(kind.toByte(), 0, 0, 0, 0, 0, 0, 0) + content
        return atom("data", payload)
    }

    private fun fixture(lyric: ByteArray, cover: ByteArray, trailingJunk: Boolean): ByteArray {
        val ilst = atom(
            "ilst",
            atom("\u00A9lyr", dataAtom(1, lyric)) + atom("covr", dataAtom(13, cover))
        )
        val meta = atom("meta", byteArrayOf(0, 0, 0, 0) + ilst)   // 4 字节 preface
        val moovBody = atom("udta", meta) +
            (if (trailingJunk) atom("\u00A9nam", dataAtom(1, "junk-junk".toByteArray())) else ByteArray(0))
        return atom("ftyp", ByteArray(4)) + atom("moov", moovBody) +
            atom("mdat", ByteArray(256) { 0x7F })                 // 音频垃圾
    }

    @Test
    fun coverBytesExtractedExactly() {
        val cover = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 1, 2, 3)
        val buf = fixture("[00:00.00]hi".toByteArray(), cover, trailingJunk = true)
        assertArrayEquals(cover, Mp4Tags.payload(buf, "covr"))
    }

    @Test
    fun lyricExtractedWithoutTrailingGarbage() {
        val text = "[00:00.00]你好\n[00:01.00]世界"
        val buf = fixture(text.toByteArray(Charsets.UTF_8), ByteArray(4), trailingJunk = true)
        val payload = Mp4Tags.payload(buf, "\u00A9lyr")
        assertNotNull(payload)
        // 精确边界：内容 == 原文，一个垃圾字节都不许串进来
        assertEquals(text, payload!!.toString(Charsets.UTF_8))
    }

    @Test
    fun gbkLyricNotGarbled() {
        val text = "[00:00.00]周杰伦 - 晴天"
        val gbk = String(text.toByteArray(Charsets.UTF_8), Charsets.UTF_8).toByteArray(charset("GBK"))
        val buf = fixture(gbk, ByteArray(4), trailingJunk = true)
        val payload = Mp4Tags.payload(buf, "\u00A9lyr")!!
        // 乱码回归：GBK 字节经取舍逻辑应还原为正确中文
        assertEquals(text, TextDecode.bestEffort(payload).trimEnd('\u0000'))
    }
}