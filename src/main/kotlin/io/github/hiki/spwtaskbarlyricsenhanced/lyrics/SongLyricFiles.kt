package io.github.hiki.spwtaskbarlyricsenhanced.lyrics

import java.io.File

/**
 * 每首歌手动指定的歌词文件。
 *
 * ## 为什么需要
 *
 * 内嵌标签可能写错（时间轴错乱、只有半首），同目录又未必有 `.lrc`；
 * 这种时候用户手上明明有一份正确的歌词，却没有任何入口把它喂给插件。
 * 这里记下"这首歌用哪个文件"，优先级最高，压过内嵌与同名 `.lrc`。
 *
 * ## 与其它来源的关系
 *
 * ```
 * 手动指定 > 「歌词来源优先级」里的内嵌 / 同名 .lrc > 播放器累加
 * ```
 *
 * 手动文件被删/改名时不会卡死：读取失败就退回其余来源，诊断里来源会变回
 * `embedded` / `sidecar`。
 *
 * ## 存储
 *
 * 插件数据目录下的 `song-lyrics.txt`，一行一首：
 *
 * ```
 * # key<TAB>absolutePath
 * 9f3a1c…	C:\Music\某首歌.lrc
 * ```
 *
 * 路径是用户自己选的本地文件，不加密也不上传；键与 [SongOffsets] 同一套歌曲 key。
 */
object SongLyricFiles {

    /** 最多记多少首。一首一行，200 首足够覆盖"经常手动修歌词"的曲库。 */
    private const val MAX_ENTRIES = 200

    private const val FILE_NAME = "song-lyrics.txt"

    private val lock = Any()
    private val entries = LinkedHashMap<String, String>()

    @Volatile
    private var file: File? = null

    fun attach(dir: File) {
        val target = File(dir, FILE_NAME)
        synchronized(lock) {
            if (file?.absolutePath == target.absolutePath) return
            file = target
            entries.clear()
            entries.putAll(runCatching { parse(target.readText()) }.getOrDefault(emptyMap()))
        }
    }

    /** 这首歌手动指定的歌词文件；不存在或文件已被删返回 null。 */
    fun get(songKey: String?): File? {
        if (songKey.isNullOrBlank()) return null
        val path = synchronized(lock) { entries[songKey] } ?: return null
        val f = File(path)
        return if (f.isFile) f else null
    }

    /** 原始记录（即使文件不存在也能看到，诊断用）。 */
    fun rawPath(songKey: String?): String? {
        if (songKey.isNullOrBlank()) return null
        return synchronized(lock) { entries[songKey] }
    }

    fun put(songKey: String, lyricFile: File) {
        if (songKey.isBlank()) return
        synchronized(lock) {
            entries[songKey] = lyricFile.absolutePath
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

    fun clearAll() {
        synchronized(lock) {
            entries.clear()
            save()
        }
    }

    internal fun resetForTest() {
        synchronized(lock) {
            entries.clear()
            file = null
        }
    }

    internal fun parse(text: String): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            val sep = line.lastIndexOf('\t')
            if (sep <= 0 || sep == line.length - 1) continue
            val key = line.substring(0, sep).trim()
            val path = line.substring(sep + 1).trim()
            if (key.isNotEmpty() && path.isNotEmpty()) out[key] = path
        }
        return out
    }

    internal fun format(map: Map<String, String>): String = buildString {
        appendLine("# key<TAB>lyricFilePath —— 由插件写入，手动编辑也可以")
        for ((key, path) in map) {
            append(key).append('\t').append(path).append('\n')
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
}
