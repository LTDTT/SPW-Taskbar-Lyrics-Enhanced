package io.github.hiki.spwtaskbarlyricsenhanced.lyrics

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 每首歌的专属偏移。
 *
 * 两条容易写错的语义，测试盯着它们：
 * 1. **记录 0 与没有记录不同**：前者表示"这首歌就是不偏移，别用全局值"；
 * 2. 超过上限时淘汰最旧的，而不是无脑增长。
 */
class SongOffsetsTest {

    @AfterTest
    fun tearDown() {
        SongOffsets.resetForTest()
    }

    @Test
    fun `parse and format round trip`() {
        val text = "# comment\n" +
            "abc123\t350\n" +
            "\n" +
            "def456\t-200\n" +
            "broken-line-without-tab\n" +
            "nonnumeric\txyz\n"
        val parsed = SongOffsets.parse(text)
        assertEquals(2, parsed.size)
        assertEquals(350, parsed["abc123"])
        assertEquals(-200, parsed["def456"])

        // 再序列化再解析，结果必须一致
        val again = SongOffsets.parse(SongOffsets.format(parsed))
        assertEquals(parsed, again)
    }

    @Test
    fun `zero offset is a real record while absent key is null`() {
        assertNull(SongOffsets.get("missing"))
        SongOffsets.put("song-a", 0)
        assertEquals(0, SongOffsets.get("song-a"), "记录 0 必须能读出 0，而不是被当成没有记录")

        SongOffsets.remove("song-a")
        assertNull(SongOffsets.get("song-a"))
    }

    @Test
    fun `attach loads existing file and put writes through`() {
        val dir = File.createTempFile("song-offsets", "").let { f -> f.delete(); f.mkdirs(); f }
        try {
            File(dir, "song-offsets.txt").writeText("# header\nkey1\t120\n")
            SongOffsets.attach(dir)
            assertEquals(120, SongOffsets.get("key1"))

            SongOffsets.put("key2", -80)
            SongOffsets.attach(dir) // 重新 attach 同一目录：内容应仍在
            assertEquals(-80, SongOffsets.get("key2"))
            assertTrue(File(dir, "song-offsets.txt").readText().contains("key2"))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `entries are capped`() {
        repeat(520) { SongOffsets.put("song-$it", it) }
        assertTrue(
            SongOffsets.count() <= 500,
            "条目数应有上限，实际 ${SongOffsets.count()}"
        )
        // 最新的还在，最旧的被淘汰
        assertEquals(519, SongOffsets.get("song-519"))
        assertNull(SongOffsets.get("song-0"))
    }

    @Test
    fun `clearAll drops every record`() {
        SongOffsets.put("a", 100)
        SongOffsets.put("b", -50)
        assertEquals(2, SongOffsets.count())

        SongOffsets.clearAll()
        assertEquals(0, SongOffsets.count())
        assertNull(SongOffsets.get("a"))
        assertNull(SongOffsets.get("b"))
    }

    @Test
    fun `blank keys are ignored`() {
        SongOffsets.put("   ", 100)
        assertEquals(0, SongOffsets.count())
    }
}
