package io.github.hiki.spwtaskbarlyricsenhanced.lyrics

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.io.File

/**
 * DSF / WAV 内嵌歌词与封面回归测试（用户反馈：这两种格式的歌词和封面能否显示）。
 *
 * · DSF：Sony 规范——头部指针指向文件尾部的完整 ID3v2 标签
 * · WAV：标签在 RIFF 的 `id3 ` 块里
 * · 两条路径共用 ID3 帧内核：USLT（歌词）与 APIC（封面）
 */
class Id3DsfWavTest {

    // ── 合成工具 ────────────────────────────────────────────────────────────

    private fun be32(v: Int) = byteArrayOf(
        (v ushr 24).toByte(), (v ushr 16).toByte(), (v ushr 8).toByte(), v.toByte()
    )

    private fun le32(v: Int) = byteArrayOf(
        v.toByte(), (v ushr 8).toByte(), (v ushr 16).toByte(), (v ushr 24).toByte()
    )

    private fun le64(v: Long): ByteArray {
        val b = ByteArray(8)
        for (i in 0 until 8) b[i] = (v ushr (8 * i)).toByte()
        return b
    }

    private fun syncSafe(v: Int) = byteArrayOf(
        ((v shr 21) and 0x7F).toByte(), ((v shr 14) and 0x7F).toByte(),
        ((v shr 7) and 0x7F).toByte(), (v and 0x7F).toByte()
    )

    private fun frame(id: String, payload: ByteArray): ByteArray =
        id.toByteArray(Charsets.ISO_8859_1) + be32(payload.size) + byteArrayOf(0, 0) + payload

    /** ID3v2.3 标签（含头）。 */
    private fun id3(frames: ByteArray): ByteArray =
        "ID3".toByteArray() + byteArrayOf(3, 0, 0) + syncSafe(frames.size) + frames

    private fun uslt(text: String): ByteArray =
        frame("USLT", byteArrayOf(3) + "chi".toByteArray() + byteArrayOf(0) + text.toByteArray(Charsets.UTF_8))

    private fun apic(png: ByteArray): ByteArray =
        frame(
            "APIC",
            byteArrayOf(3) + "image/png".toByteArray() + byteArrayOf(0) + byteArrayOf(3) + byteArrayOf(0) + png
        )

    private fun temp(bytes: ByteArray, suffix: String): File =
        File.createTempFile("id3test", suffix).apply {
            deleteOnExit()
            writeBytes(bytes)
        }

    /** WAV：RIFF + `id3 ` 块。 */
    private fun wav(tag: ByteArray): File {
        val pad = if (tag.size % 2 == 1) byteArrayOf(0) else ByteArray(0)
        val chunk = "id3 ".toByteArray() + le32(tag.size) + tag + pad
        val bytes = "RIFF".toByteArray() + le32(4 + chunk.size) + "WAVE".toByteArray() + chunk
        return temp(bytes, ".wav")
    }

    /** DSF：头部 28 字节（指针在第 20 字节），填充后是 ID3 标签。 */
    private fun dsf(tag: ByteArray): File {
        val filler = ByteArray(64) { 0x11 }
        val pointer = 28L + filler.size
        val head = "DSD ".toByteArray() + le64(28) + le64(pointer + tag.size) + le64(pointer)
        return temp(head + filler + tag, ".dsf")
    }

    // ── 用例 ──────────────────────────────────────────────────────────────

    @Test
    fun dsfLyricsFromTailId3() {
        val text = "[00:00.00]周杰伦 - 晴天\n[00:01.00]故事的小黄花"
        val file = dsf(id3(uslt(text)))
        assertEquals(text, EmbeddedLyrics.read(file))
    }

    @Test
    fun dsfCoverFromTailId3() {
        val png = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 1, 2, 3, 4)
        val file = dsf(id3(apic(png)))
        assertArrayEquals(png, CoverArt.readEmbeddedPicture(file))
    }

    @Test
    fun wavLyricsFromId3Chunk() {
        val text = "[00:00.00]测试歌词"
        val file = wav(id3(uslt(text)))
        assertEquals(text, EmbeddedLyrics.read(file))
    }

    @Test
    fun wavCoverFromId3Chunk() {
        val png = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 9, 8, 7)
        val file = wav(id3(apic(png)))
        assertArrayEquals(png, CoverArt.readEmbeddedPicture(file))
    }

    @Test
    fun wavWithoutId3ChunkReturnsNull() {
        val bytes = "RIFF".toByteArray() + le32(4) + "WAVE".toByteArray()
        val file = temp(bytes, ".wav")
        assertEquals(null, EmbeddedLyrics.read(file))
        assertEquals(null, CoverArt.readEmbeddedPicture(file))
        assertNotNull(file)
    }
}