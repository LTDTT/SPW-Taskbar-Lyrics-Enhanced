package io.github.hiki.spwtaskbarlyricsenhanced.lyrics

import java.awt.Color
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 封面磁盘缓存。
 *
 * 三件事要保证：写进去能读回同样像素、文件变了缓存自动失效、文件数有上限。
 */
class CoverCacheTest {

    private val dirs = ArrayList<File>()

    private fun tempDir(): File {
        val f = File.createTempFile("cover-cache", "")
        f.delete()
        f.mkdirs()
        dirs.add(f)
        return f
    }

    private fun audioFile(dir: File, name: String = "song.flac"): File {
        val f = File(dir, name)
        f.writeBytes(ByteArray(64))
        return f
    }

    private fun image(color: Color): BufferedImage {
        val img = BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB)
        val g = img.createGraphics()
        g.color = color
        g.fillRect(0, 0, 16, 16)
        g.dispose()
        return img
    }

    @AfterTest
    fun tearDown() {
        CoverCache.resetForTest()
        dirs.forEach { runCatching { it.deleteRecursively() } }
        dirs.clear()
    }

    @Test
    fun `write then read round trip keeps pixels`() {
        val work = tempDir()
        CoverCache.attach(work)
        val audio = audioFile(work)
        val source = image(Color(30, 120, 200))

        CoverCache.write(audio, 512, source)
        val loaded = CoverCache.read(audio, 512)
        assertNotNull(loaded, "写进去的封面应该能读回来")
        assertEquals(16, loaded.width)
        assertEquals(source.getRGB(8, 8), loaded.getRGB(8, 8))
    }

    @Test
    fun `cache key changes when the file changes`() {
        val work = tempDir()
        CoverCache.attach(work)
        val audio = audioFile(work)

        val key1 = CoverCache.keyFor(audio, 512)
        audio.writeBytes(ByteArray(128))          // 大小变了
        val key2 = CoverCache.keyFor(audio, 512)
        assertTrue(key1 != key2, "文件大小变化后缓存键必须变化")

        audio.setLastModified(audio.lastModified() + 5_000)
        val key3 = CoverCache.keyFor(audio, 512)
        assertTrue(key2 != key3, "修改时间变化后缓存键必须变化")

        // 边长不同也是不同的缓存
        assertTrue(key3 != CoverCache.keyFor(audio, 256))
    }

    @Test
    fun `stale cache is not returned after the audio file changes`() {
        val work = tempDir()
        CoverCache.attach(work)
        val audio = audioFile(work)
        CoverCache.write(audio, 512, image(Color.RED))

        audio.writeBytes(ByteArray(256))          // 换了文件内容
        assertNull(CoverCache.read(audio, 512), "文件变了就不该命中旧缓存")
    }

    @Test
    fun `file count is capped`() {
        val work = tempDir()
        CoverCache.attach(work)
        // 直接塞 305 张很小的 PNG，然后触发淘汰
        repeat(305) { i ->
            ImageIO.write(image(Color(i % 255, 0, 0)), "png", File(work, "cover-cache/sample-$i.png"))
        }
        CoverCache.pruneForTest()
        assertTrue(
            CoverCache.fileCount() <= 300,
            "缓存文件数应有上限，实际 ${CoverCache.fileCount()}"
        )
    }

    @Test
    fun `no cache dir means no crash`() {
        CoverCache.resetForTest()
        val work = tempDir()
        val audio = audioFile(work)
        assertNull(CoverCache.read(audio, 512))
        // write 在没 attach 时应静默返回
        CoverCache.write(audio, 512, image(Color.GREEN))
        assertTrue(true)
    }
}
