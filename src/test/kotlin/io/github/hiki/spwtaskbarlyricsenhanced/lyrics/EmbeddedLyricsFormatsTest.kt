package io.github.hiki.spwtaskbarlyricsenhanced.lyrics

import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 新增容器的歌词/封面读取：**Ogg Vorbis/Opus**、**APEv2（.ape/.wv）**、**AIFF**。
 *
 * 三种容器结构完全不同，但对外都归一成「歌词文本」与「图片字节」：
 * - Ogg：分页 + 逻辑包，注释头里是标准 Vorbis Comment；
 * - APEv2：文件尾部 footer + items；
 * - AIFF：顶层 `ID3 ` 块（大端块长）。
 */
class EmbeddedLyricsFormatsTest {

    private val lyricsText = "[00:01.00]First line\n[00:05.50]Second line"
    private val temps = ArrayList<File>()

    @AfterTest
    fun cleanup() {
        temps.forEach { it.delete() }
        temps.clear()
    }

    private fun tempFile(ext: String): File {
        val f = File.createTempFile("fmt-lyrics", ".$ext")
        temps.add(f)
        return f
    }

    // ── 公共小工具：Vorbis Comment / FLAC PICTURE / USLT ────────────────

    private fun vorbisComment(items: List<Pair<String, String>>): ByteArray {
        val buf = ByteBuffer.allocate(1024 * 64).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(4).put("test".toByteArray())
        buf.putInt(items.size)
        for ((k, v) in items) {
            val bytes = "$k=$v".toByteArray(Charsets.UTF_8)
            buf.putInt(bytes.size)
            buf.put(bytes)
        }
        val out = ByteArray(buf.position())
        buf.flip()
        buf.get(out)
        return out
    }

    /** 构造一个 FLAC PICTURE 块（Ogg 的 METADATA_BLOCK_PICTURE 就是它的 base64）。 */
    private fun flacPicture(png: ByteArray): ByteArray {
        val buf = ByteBuffer.allocate(1024 * 64).order(ByteOrder.BIG_ENDIAN)
        buf.putInt(3)                                   // picture type: front cover
        val mime = "image/png".toByteArray()
        buf.putInt(mime.size).put(mime)
        buf.putInt(0)                                   // 空描述
        buf.putInt(1).putInt(1).putInt(32).putInt(0)    // 宽/高/位深/索引色
        buf.putInt(png.size).put(png)
        val out = ByteArray(buf.position())
        buf.flip()
        buf.get(out)
        return out
    }

    private fun usltFrame(text: String): ByteArray {
        val payload = ByteBuffer.allocate(1024 * 32)
        payload.put(3)                                  // UTF-8
        payload.put("eng".toByteArray(Charsets.US_ASCII))
        payload.put(0)                                  // 空描述
        payload.put(text.toByteArray(Charsets.UTF_8))
        val body = ByteArray(payload.position())
        payload.flip()
        payload.get(body)

        val out = ByteArrayOutputStream()
        out.write("USLT".toByteArray(Charsets.US_ASCII))
        out.write(
            byteArrayOf(
                (body.size shr 24).toByte(), (body.size shr 16).toByte(),
                (body.size shr 8).toByte(), body.size.toByte()
            )
        )
        out.write(byteArrayOf(0, 0))
        out.write(body)
        return out.toByteArray()
    }

    private fun id3Tag(frames: List<ByteArray>): ByteArray {
        val body = ArrayList<Byte>()
        frames.forEach { body.addAll(it.toList()) }
        val size = body.size
        val out = ByteArrayOutputStream()
        out.write("ID3".toByteArray(Charsets.US_ASCII))
        out.write(byteArrayOf(3, 0, 0))
        out.write(
            byteArrayOf(
                ((size shr 21) and 0x7F).toByte(),
                ((size shr 14) and 0x7F).toByte(),
                ((size shr 7) and 0x7F).toByte(),
                (size and 0x7F).toByte()
            )
        )
        out.write(body.toByteArray())
        return out.toByteArray()
    }

    // ── Ogg / Opus ─────────────────────────────────────────────────────

    /** 一个 Ogg 包：`OggS` 头 + 段表（按 255 拆段）+ 数据。 */
    private fun oggPage(packet: ByteArray, sequence: Int): ByteArray {
        // lacing：255 表示"这一段满了、包还没完"，最后一段 < 255
        val segments = ArrayList<Int>()
        var remaining = packet.size
        while (remaining >= 255) {
            segments.add(255)
            remaining -= 255
        }
        segments.add(remaining)

        val out = ByteArrayOutputStream()
        out.write("OggS".toByteArray(Charsets.US_ASCII))
        out.write(byteArrayOf(0, 0))                    // version, headerType
        out.write(ByteArray(8))                         // granule
        out.write(byteArrayOf(1, 0, 0, 0))              // serial
        out.write(byteArrayOf(sequence.toByte(), 0, 0, 0))
        out.write(ByteArray(4))                         // crc（解析器不校验）
        out.write(byteArrayOf(segments.size.toByte()))  // 段数
        out.write(ByteArray(segments.size) { segments[it].toByte() })
        out.write(packet)
        return out.toByteArray()
    }

    private fun oggFile(items: List<Pair<String, String>>, cover: ByteArray? = null): File {
        val comment = vorbisComment(items).let { body ->
            val head = byteArrayOf(3) + "vorbis".toByteArray(Charsets.US_ASCII)
            head + body
        }
        val id = byteArrayOf(1) + "vorbis".toByteArray(Charsets.US_ASCII) + ByteArray(16)
        val f = tempFile("ogg")
        f.writeBytes(oggPage(id, 0) + oggPage(comment, 1))
        return f
    }

    @Test
    fun `ogg lyrics and cover are read from the comment header`() {
        val png = CoverTestFiles.png(64)
        val f = oggFile(
            listOf(
                "LYRICS" to lyricsText,
                "METADATA_BLOCK_PICTURE" to Base64.getEncoder().encodeToString(flacPicture(png))
            )
        )
        val raw = EmbeddedLyrics.read(f)
        assertNotNull(raw, "Ogg 的 LYRICS 应能读到")
        val lines = LrcParser.parse(raw)
        assertEquals(2, lines.size)
        assertEquals("First line", lines[0].text)

        val cover = CoverArt.readEmbeddedPicture(f)
        assertNotNull(cover, "Ogg 的 METADATA_BLOCK_PICTURE 应能解出封面")
        assertTrue(cover.contentEquals(png), "封面字节应与写入的一致")
    }

    @Test
    fun `opus tags are read too`() {
        val comment = vorbisComment(listOf("LYRICS" to lyricsText))
        val head = "OpusTags".toByteArray(Charsets.US_ASCII)
        val f = tempFile("opus")
        f.writeBytes(oggPage("OpusHead".toByteArray() + ByteArray(11), 0) + oggPage(head + comment, 1))
        val raw = EmbeddedLyrics.read(f)
        assertNotNull(raw, "OpusTags 里的 LYRICS 应能读到")
        assertTrue(raw.contains("First line"))
    }

    @Test
    fun `ogg without tags returns null`() {
        val f = tempFile("ogg")
        f.writeBytes(oggPage("OpusHead".toByteArray() + ByteArray(11), 0))
        assertNull(EmbeddedLyrics.read(f))
    }

    // ── APEv2（.ape / .wv）──────────────────────────────────────────────

    private fun apeItem(key: String, value: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(
            byteArrayOf(
                value.size.toByte(), (value.size shr 8).toByte(),
                (value.size shr 16).toByte(), (value.size shr 24).toByte()
            )
        )
        out.write(ByteArray(4))                          // flags
        out.write(key.toByteArray(Charsets.ISO_8859_1))
        out.write(0)
        out.write(value)
        return out.toByteArray()
    }

    private fun apeFile(items: List<Pair<String, ByteArray>>, ext: String): File {
        val payload = ByteArrayOutputStream()
        for ((k, v) in items) payload.write(apeItem(k, v))
        val body = payload.toByteArray()

        val footer = ByteBuffer.allocate(32).order(ByteOrder.LITTLE_ENDIAN)
        footer.put("APETAGEX".toByteArray(Charsets.ISO_8859_1))
        footer.putInt(2000)                              // version
        footer.putInt(body.size + 32)                    // tagSize（items + footer）
        footer.putInt(items.size)
        footer.putInt(0)                                 // flags
        footer.put(ByteArray(8))                         // reserved

        val f = tempFile(ext)
        f.writeBytes(ByteArray(128) + body + footer.array())
        return f
    }

    @Test
    fun `apev2 lyrics and cover are read`() {
        val png = CoverTestFiles.png(48)
        val f = apeFile(
            listOf(
                "LYRICS" to lyricsText.toByteArray(Charsets.UTF_8),
                "Cover Art (Front)" to ("cover.png".toByteArray() + byteArrayOf(0) + png)
            ),
            ext = "ape"
        )
        val raw = EmbeddedLyrics.read(f)
        assertNotNull(raw, "APEv2 的 LYRICS 应能读到")
        assertTrue(raw.contains("Second line"))

        val cover = CoverArt.readEmbeddedPicture(f)
        assertNotNull(cover, "APEv2 的 Cover Art 应能读到")
        assertTrue(cover.contentEquals(png), "封面字节应与写入的一致（不含文件名前缀）")
    }

    @Test
    fun `wavpack uses the same apev2 reader`() {
        val f = apeFile(
            listOf("UNSYNCEDLYRICS" to lyricsText.toByteArray(Charsets.UTF_8)),
            ext = "wv"
        )
        val raw = EmbeddedLyrics.read(f)
        assertNotNull(raw, "WavPack 的 UNSYNCEDLYRICS 应能读到")
        assertTrue(raw.contains("First line"))
    }

    // ── AIFF ───────────────────────────────────────────────────────────

    private fun aiffFile(id3: ByteArray): File {
        val out = ByteArrayOutputStream()
        out.write("FORM".toByteArray(Charsets.US_ASCII))
        out.write(byteArrayOf(0, 0, 0, 0))               // 总长（解析器不依赖）
        out.write("AIFF".toByteArray(Charsets.US_ASCII))
        out.write("ID3 ".toByteArray(Charsets.US_ASCII))
        val n = id3.size
        out.write(byteArrayOf((n shr 24).toByte(), (n shr 16).toByte(), (n shr 8).toByte(), n.toByte()))
        out.write(id3)
        if (n % 2 == 1) out.write(0)                     // 偶数字节对齐
        val f = tempFile("aiff")
        f.writeBytes(out.toByteArray())
        return f
    }

    @Test
    fun `aiff id3 chunk is read`() {
        val f = aiffFile(id3Tag(listOf(usltFrame(lyricsText))))
        val raw = EmbeddedLyrics.read(f)
        assertNotNull(raw, "AIFF 的 ID3 块应能读到")
        assertTrue(raw.contains("First line"))
    }
}
