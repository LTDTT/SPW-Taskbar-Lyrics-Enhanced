package io.github.hiki.spwtaskbarlyricsenhanced.lyrics

import java.awt.image.BufferedImage
import java.io.File
import java.security.MessageDigest
import javax.imageio.ImageIO

/**
 * 封面的磁盘缓存。
 *
 * 内存里已经有三级缓存（正方形 / 缩放结果 / 圆角成品），但它们都是进程级的：
 * 关掉播放器再打开，每一首的封面都要重新走一遍「解析标签 → 解 JPEG/PNG → 裁正方形 → 缩放」。
 * 冷启动第一首之所以慢，主要就是这一步。
 *
 * 这里把**裁剪后的 512² 正方形**以 PNG 存到插件数据目录：
 * - 只缓存正方形，不缓存缩放/圆角结果（那些跟窗口尺寸有关，命中率低、占空间）；
 * - 键里带文件的 `length + lastModified`，换了封面文件自然失效；
 * - 写入走临时文件再改名，避免进程被强杀时留下半张图；
 * - 超过 [MAX_FILES] 按最后访问时间淘汰。
 */
internal object CoverCache {

    private const val MAX_FILES = 300
    private const val SUBDIR = "cover-cache"

    @Volatile
    private var root: File? = null

    fun attach(dir: File) {
        val target = File(dir, SUBDIR)
        if (root?.absolutePath == target.absolutePath) return
        root = target
        runCatching { target.mkdirs() }
    }

    fun read(file: File, side: Int): BufferedImage? {
        val dir = root ?: return null
        val cached = File(dir, keyFor(file, side))
        if (!cached.isFile) return null
        return runCatching { ImageIO.read(cached) }.getOrNull()
    }

    fun write(file: File, side: Int, image: BufferedImage) {
        val dir = root ?: return
        runCatching {
            dir.mkdirs()
            val target = File(dir, keyFor(file, side))
            val tmp = File(dir, target.name + ".tmp")
            if (!ImageIO.write(image, "png", tmp)) {
                tmp.delete()
                return@runCatching
            }
            // Windows 上 renameTo 不会覆盖已存在的目标
            if (!tmp.renameTo(target)) {
                target.delete()
                if (!tmp.renameTo(target)) tmp.delete()
            }
            prune()
        }
    }

    /**
     * 缓存键：路径 + 文件大小 + 修改时间 + 边长。
     *
     * 改名/替换封面会改变 length 或 lastModified，键随之变化，旧文件自然过期。
     */
    internal fun keyFor(file: File, side: Int): String {
        val raw = "${file.absolutePath}|${file.length()}|${file.lastModified()}|$side"
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        return digest.take(12).joinToString("") { "%02x".format(it) } + ".png"
    }

    private fun prune() {
        val dir = root ?: return
        val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".png") }?.toList() ?: return
        if (files.size <= MAX_FILES) return
        files.sortedBy { it.lastModified() }
            .take(files.size - MAX_FILES)
            .forEach { runCatching { it.delete() } }
    }

    internal fun fileCount(): Int =
        root?.listFiles { f -> f.isFile && f.name.endsWith(".png") }?.size ?: 0

    /** 测试用：直接触发淘汰逻辑（正常路径由 [write] 调用）。 */
    internal fun pruneForTest() = prune()

    internal fun resetForTest() {
        root = null
    }
}
