package io.github.hiki.spwtaskbarlyricsenhanced.lyrics

import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 双语多字段合并：Vorbis `LYRICS` + `UNSYNCEDLYRICS`、ID3 两条 `USLT`。
 *
 * 数据本来就在文件里，以前只留最后一份/第一帧，等于白丢一半。
 * 合并的前提是两份文档时间戳**逐行对齐**（见 [LyricsMerge]），对不齐就不合并。
 */
class EmbeddedLyricsBilingualTest {

    private val original = listOf(
        "[00:01.00]First line",
        "[00:05.50]Second line",
        "[00:09.25]Third line"
    ).joinToString("\n")

    private val translation = listOf(
        "[00:01.00]第一句",
        "[00:05.50]第二句",
        "[00:09.25]第三句"
    ).joinToString("\n")

    private val temps = ArrayList<File>()

    @AfterTest
    fun cleanup() {
        temps.forEach { it.delete() }
        temps.clear()
    }

    private fun tempFile(ext: String): File {
        val f = File.createTempFile("embedded-lyrics", ".$ext")
        temps.add(f)
        return f
    }

    // ── 夹具：最小 FLAC（单个 VORBIS_COMMENT 块）────────────────────────

    private fun vorbisComment(items: List<Pair<String, String>>): ByteArray {
        val body = ByteBuffer.allocate(1024 * 64).order(ByteOrder.LITTLE_ENDIAN)
        body.putInt(4).put("test".toByteArray())          // vendor
        body.putInt(items.size)
        for ((k, v) in items) {
            val bytes = "$k=$v".toByteArray(Charsets.UTF_8)
            body.putInt(bytes.size)
            body.put(bytes)
        }
        val out = ByteArray(body.position())
        body.flip()
        body.get(out)
        return out
    }

    private fun flacWithComments(items: List<Pair<String, String>>): File {
        val payload = vorbisComment(items)
        val f = tempFile("flac")
        val out = ByteArrayOutputStream()
        out.write("fLaC".toByteArray(Charsets.US_ASCII))
        val len = payload.size
        out.write(0x80 or 4)                              // last block + VORBIS_COMMENT
        out.write((len shr 16) and 0xFF)
        out.write((len shr 8) and 0xFF)
        out.write(len and 0xFF)
        out.write(payload)
        f.writeBytes(out.toByteArray())
        return f
    }

    @Test
    fun `vorbis lyrics plus unsyncedlyrics are merged into bilingual lrc`() {
        val f = flacWithComments(
            listOf("LYRICS" to original, "UNSYNCEDLYRICS" to translation)
        )
        val raw = EmbeddedLyrics.read(f)
        assertTrue(raw != null, "应当读到内嵌歌词")
        // 合并结果里同一时间戳出现两行，交给解析器配对
        val lines = LrcParser.parse(raw!!)
        assertEquals(3, lines.size)
        assertEquals("First line", lines[0].text)
        assertEquals("第一句", lines[0].translation)
        assertEquals("Third line", lines[2].text)
        assertEquals("第三句", lines[2].translation)
    }

    @Test
    fun `identical lyrics in two fields is not treated as bilingual`() {
        val f = flacWithComments(
            listOf("LYRICS" to original, "UNSYNCEDLYRICS" to original)
        )
        val raw = EmbeddedLyrics.read(f)!!
        val lines = LrcParser.parse(raw)
        assertEquals(3, lines.size, "同一份歌词重复出现不该变成六行")
        assertNull(lines[0].translation)
    }

    @Test
    fun `misaligned timestamps are not merged`() {
        // v1.4.2 起 500ms 以内的偏差会合并（见 LyricsMerge），这里故意超出容差
        val shifted = translation.replace("[00:05.50]", "[00:07.10]")
        val f = flacWithComments(listOf("LYRICS" to original, "UNSYNCEDLYRICS" to shifted))
        val raw = EmbeddedLyrics.read(f)!!
        val lines = LrcParser.parse(raw)
        assertEquals(3, lines.size, "对不齐就不能合并，否则会串行")
        assertNull(lines[0].translation)
    }

    // ── 夹具：最小 ID3v2.3（两条 USLT 帧）────────────────────────────

    private fun usltFrame(lang: String, text: String): ByteArray {
        val payload = ByteBuffer.allocate(1024 * 32)
        payload.put(3)                                    // UTF-8
        payload.put(lang.toByteArray(Charsets.US_ASCII))
        payload.put(0)                                    // 空描述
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
        out.write(byteArrayOf(0, 0))                      // flags
        out.write(body)
        return out.toByteArray()
    }

    private fun mp3WithUslt(frames: List<ByteArray>): File {
        val body = ArrayList<Byte>()
        frames.forEach { body.addAll(it.toList()) }
        val size = body.size
        val f = tempFile("mp3")
        val out = ByteArrayOutputStream()
        out.write("ID3".toByteArray(Charsets.US_ASCII))
        out.write(byteArrayOf(3, 0, 0))                   // v2.3.0, flags 0
        out.write(
            byteArrayOf(
                ((size shr 21) and 0x7F).toByte(),
                ((size shr 14) and 0x7F).toByte(),
                ((size shr 7) and 0x7F).toByte(),
                (size and 0x7F).toByte()
            )
        )
        out.write(body.toByteArray())
        f.writeBytes(out.toByteArray())
        return f
    }

    @Test
    fun `two uslt frames are merged into bilingual lrc`() {
        val f = mp3WithUslt(
            listOf(usltFrame("eng", original), usltFrame("chi", translation))
        )
        val raw = EmbeddedLyrics.read(f)
        assertTrue(raw != null, "应当读到内嵌歌词")
        val lines = LrcParser.parse(raw!!)
        assertEquals(3, lines.size)
        assertEquals("First line", lines[0].text)
        assertEquals("第一句", lines[0].translation)
    }

    @Test
    fun `single uslt frame still works`() {
        val f = mp3WithUslt(listOf(usltFrame("chi", original)))
        val lines = LrcParser.parse(EmbeddedLyrics.read(f)!!)
        assertEquals(3, lines.size)
        assertNull(lines[0].translation)
    }
}
