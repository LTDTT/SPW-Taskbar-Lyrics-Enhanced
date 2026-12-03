package io.github.hiki.spwtaskbarlyricsenhanced.lyrics

import java.nio.charset.Charset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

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

    // ── BOM 与容错：这两条决定"整首有没有歌词" ──────────────────────────

    private val lrcText = "[00:01.00]你好世界\n[00:02.00]第二句"

    @Test
    fun `utf16le with bom decodes`() {
        // 记事本存的 .lrc 大量是 UTF-16LE + BOM；不认 BOM 就会整首无歌词
        val bytes = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) +
            lrcText.toByteArray(Charsets.UTF_16LE)
        assertEquals(lrcText, TextDecode.bestEffort(bytes))
    }

    @Test
    fun `utf16be with bom decodes`() {
        val bytes = byteArrayOf(0xFE.toByte(), 0xFF.toByte()) +
            lrcText.toByteArray(Charsets.UTF_16BE)
        assertEquals(lrcText, TextDecode.bestEffort(bytes))
    }

    @Test
    fun `utf8 bom is stripped`() {
        val bytes = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) +
            lrcText.toByteArray(Charsets.UTF_8)
        assertEquals(lrcText, TextDecode.bestEffort(bytes))
    }

    @Test
    fun `one corrupted byte does not destroy the whole file`() {
        // 严格 UTF-8 是"全有或全无"：坏一个字节就整份退 GBK，
        // 连时间标签一起解坏 → 解析出 0 行。容错后时间标签必须完好。
        val bytes = lrcText.toByteArray(Charsets.UTF_8)
        val i = bytes.indexOfFirst { (it.toInt() and 0xFF) >= 0xE0 }
        bytes[i + 1] = 0xFF.toByte()
        val out = TextDecode.bestEffort(bytes)
        assertTrue(out.contains("[00:01.00]"), "时间标签不能被解坏：$out")
        assertTrue(out.contains("第二句"), "没坏的句子要保留：$out")
        assertTrue(out.contains('\uFFFD'), "坏字节应替换成 U+FFFD：$out")
    }

    @Test
    fun `gbk is still chosen when most characters cannot be utf8`() {
        // GBK 中文按 UTF-8 解会大面积坏掉，替换率远超阈值 → 必须退回 GBK
        val text = "[00:01.00]这是一整句很长的中文歌词用来确认不会误判成UTF-8"
        assertEquals(text, TextDecode.bestEffort(gbk(text)))
    }
}