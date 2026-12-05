package io.github.hiki.spwtaskbarlyricsenhanced.lyrics

import java.io.File
import java.security.MessageDigest

/**
 * 每首歌的专属歌词偏移。
 *
 * ## 为什么需要
 *
 * 全局的「歌词偏移」只能跟着当前这首歌调。但不同来源的歌词（内嵌标签、同名 `.lrc`、
 * 播放器自己推的行）常常整体差 0.3~1 秒，来回切歌时用户就得反复拖滑块。
 * 这里把"这首歌该偏多少"记下来，换曲时自动套用。
 *
 * ## 与全局偏移的关系
 *
 * **本曲有记录时以记录为准**，否则退回全局偏移（全局偏移仍受「逐字节奏自适应」门控）。
 * 两者不叠加——叠起来用户永远算不清自己看到的是哪几个数之和。
 * 记录 0 也是有效值（用于"这首歌就是不偏移，别管全局设置"）。
 *
 * ## 存储
 *
 * 插件数据目录下的 `song-offsets.txt`，一行一首：
 *
 * ```
 * # key<TAB>offsetMs
 * 9f3a1c…	350
 * ```
 *
 * 键是歌曲 key（`LyricsStore.songKeyOf` 生成的 sha256 前缀），不含路径以外的隐私信息。
 */
object SongOffsets {

    /** 最多记多少首。一首几十字节，500 首不到 30KB；再多意义不大。 */
    private const val MAX_ENTRIES = 500

    private const val FILE_NAME = "song-offsets.txt"

    private val lock = Any()
    private val entries = LinkedHashMap<String, Int>()

    @Volatile
    private var file: File? = null

    /** 把存储位置指到插件数据目录（启动与设置刷新时调用）。 */
    fun attach(dir: File) {
        val target = File(dir, FILE_NAME)
        synchronized(lock) {
            if (file?.absolutePath == target.absolutePath) return
            file = target
            entries.clear()
            entries.putAll(runCatching { parse(target.readText()) }.getOrDefault(emptyMap()))
        }
    }

    /** 这首歌的专属偏移；没有记录返回 null（区别于"记录为 0"）。 */
    fun get(songKey: String?): Int? {
        if (songKey.isNullOrBlank()) return null
        synchronized(lock) { return entries[songKey] }
    }

    fun put(songKey: String, offsetMs: Int) {
        if (songKey.isBlank()) return
        synchronized(lock) {
            entries[songKey] = offsetMs
            while (entries.size > MAX_ENTRIES) {
                val oldest = entries.keys.firstOrNull() ?: break
                entries.remove(oldest)
            }
            save()
        }
    }

    fun remove(songKey: String) {
        synchronized(lock) {
            if (entries.remove(songKey) != null) save()
        }
    }

    fun count(): Int = synchronized(lock) { entries.size }

    /** 清空全部记录（设置页「清除全部专属偏移」）。 */
    fun clearAll() {
        synchronized(lock) {
            entries.clear()
            save()
        }
    }

    /** 测试用：清空内存与文件指针。 */
    internal fun resetForTest() {
        synchronized(lock) {
            entries.clear()
            file = null
        }
    }

    internal fun parse(text: String): Map<String, Int> {
        val out = LinkedHashMap<String, Int>()
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            val sep = line.lastIndexOf('\t')
            if (sep <= 0 || sep == line.length - 1) continue
            val key = line.substring(0, sep).trim()
            val value = line.substring(sep + 1).trim().toIntOrNull() ?: continue
            if (key.isNotEmpty()) out[key] = value
        }
        return out
    }

    internal fun format(map: Map<String, Int>): String = buildString {
        appendLine("# key<TAB>offsetMs —— 由插件写入，手动编辑也可以")
        for ((key, value) in map) {
            append(key).append('\t').append(value).append('\n')
        }
    }

    private fun save() {
        val target = file ?: return
        val text = format(entries)
        runCatching {
            target.parentFile?.mkdirs()
            target.writeText(text)
        }
    }

    /** 稳定的短标识：只用于日志与诊断，不参与匹配。 */
    internal fun fingerprint(songKey: String): String = try {
        val digest = MessageDigest.getInstance("SHA-256").digest(songKey.toByteArray())
        digest.take(3).joinToString("") { "%02x".format(it) }
    } catch (_: Throwable) {
        songKey.take(6)
    }
}
