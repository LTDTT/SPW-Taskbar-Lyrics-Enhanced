package io.github.hiki.spwtaskbarlyricsenhanced.lyrics

import java.io.File
import kotlin.test.Test
import kotlin.test.assertNull

/**
 * 封面侧的 ID3 声明长度必须有上限。
 *
 * ID3 头的 syncsafe 长度最多声明到 256MB，而 `readFully` 会照单全收地
 * `ByteArray(size)`——畸形标签一次就是 256MB 分配，且发生在后台 IO 线程上。
 * 歌词侧早有 4MB 夹取，封面侧此前没有。
 */
class CoverArtId3SizeTest {

    private fun writeTinyMp3WithHugeId3(): File {
        val f = File.createTempFile("cover-cap", ".mp3")
        // "ID3" + v2.4 + flags 0 + syncsafe size = 0x7F7F7F7F（约 256MB）
        val head = byteArrayOf(
            'I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(),
            4, 0, 0,
            0x7F, 0x7F, 0x7F, 0x7F
        )
        f.writeBytes(head)
        return f
    }

    @Test
    fun `absurd id3 size is rejected instead of allocated`() {
        val f = writeTinyMp3WithHugeId3()
        try {
            assertNull(CoverArt.readEmbeddedPicture(f), "超大标签必须直接放弃，不能分配")
        } finally {
            f.delete()
        }
    }
}
