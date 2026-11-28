package io.github.hiki.spwtaskbarlyricsenhanced.lyrics

import java.nio.charset.Charset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TextDecodeTest {

    private fun gbk(text: String): ByteArray = text.toByteArray(Charset.forName("GBK"))

    @Test
    fun `valid utf8 wins over gbk`() {
        val bytes = "你好世界".toByteArray(Charsets.UTF_8)
        assertEquals("你好世界", TextDecode.bestEffort(bytes))
    }

    @Test
    fun `gbk bytes fall back when utf8 is invalid`() {
        val bytes = gbk("你好世界")
        assertEquals("你好世界", TextDecode.bestEffort(bytes))
    }

    @Test
    fun `strict utf8 rejects gbk bytes`() {
        assertNull(TextDecode.strictUtf8(gbk("测试")))
    }

    @Test
    fun `id3 latin1 stays ascii`() {
        assertEquals("hello", TextDecode.id3Latin1("hello".toByteArray(Charsets.ISO_8859_1)))
    }

    @Test
    fun `id3 latin1 chinese gbk is preferred`() {
        val bytes = gbk("歌词测试")
        assertEquals("歌词测试", TextDecode.id3Latin1(bytes))
    }

    @Test
    fun `id3 latin1 western accents fall back to latin1`() {
        // café 的 é = 0xE9：GBK 解不动（尾字节 0x20 不合法），应退回 ISO-8859-1
        val bytes = byteArrayOf(0x63, 0x61, 0x66, 0xE9.toByte())
        assertEquals("caf\u00E9", TextDecode.id3Latin1(bytes))
    }

    @Test
    fun `gbk table decodes common characters`() {
        assertEquals("天下无双", TextDecode.bestEffort(gbk("天下无双")))
    }
}