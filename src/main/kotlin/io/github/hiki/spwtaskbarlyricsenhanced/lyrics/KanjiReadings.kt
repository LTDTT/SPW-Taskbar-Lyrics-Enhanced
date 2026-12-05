package io.github.hiki.spwtaskbarlyricsenhanced.lyrics

import java.io.File

/**
 * 用户自定义的汉字读音词典。
 *
 * ## 为什么需要
 *
 * 假名能转罗马音，但汉字读音插件拿不到（宿主 SPW 的读音库没有通过 API 暴露）。
 * 既然拿不到，就提供一个入口让用户自己补：一份纯文本词典，插件在注音时优先查它。
 *
 * ## 文件格式
 *
 * 插件数据目录下的 `kanji-readings.txt`，一行一条，`词<TAB>读音`：
 *
 * ```
 * # 词<TAB>假名或罗马音
 * 空	sora
 * 青さ	あおさ
 * 所為	しょい
 * ```
 *
 * 读音写假名（会再转成罗马音）或直接写罗马音都行——值是 ASCII 字母就按罗马音用。
 * 匹配按**最长前缀**，所以「所為」优先于「所」。
 *
 * 词典只影响显示，不改歌词文件；用户随时可以删掉文件恢复原状。
 */
object KanjiReadings {

    private const val FILE_NAME = "kanji-readings.txt"

    private val lock = Any()

    /** 词 → 罗马音（已把假名读音转好）。 */
    private val readings = HashMap<String, String>()

    /** 按长度倒序的键，最长匹配用。 */
    @Volatile
    private var keysByLength: List<String> = emptyList()

    @Volatile
    private var file: File? = null

    val size: Int get() = synchronized(lock) { readings.size }

    /** 词典版本：每次重新加载 +1，上层缓存据此作废。 */
    @Volatile
    var version: Int = 0
        private set

    /** 文件的时间戳 + 大小，用来判断"要不要重读"。 */
    @Volatile
    private var loadedStamp: Long = -1L

    fun attach(dir: File) {
        file = File(dir, FILE_NAME)
        reload()
    }

    /**
     * 重新读词典文件（导入/删除词典后调用）。
     *
     * 按「路径 + 修改时间 + 大小」判重：设置刷新每秒都可能调 attach，
     * 没必要每次都读盘；文件真变了才生效。
     */
    fun reload() {
        synchronized(lock) {
            val target = file ?: return
            val stamp = if (target.isFile) {
                target.lastModified() * 31L + target.length()
            } else {
                -1L
            }
            if (stamp == loadedStamp) return
            loadedStamp = stamp
            readings.clear()
            if (target.isFile) {
                runCatching { parse(target.readText()) }.getOrDefault(emptyMap())
                    .forEach { (word, romaji) -> readings[word] = romaji }
            }
            keysByLength = readings.keys.sortedByDescending { it.length }
            version++
        }
    }

    /** 整词精确查读音（已转罗马音）。 */
    fun readingFor(word: String): String? {
        if (word.isEmpty()) return null
        return synchronized(lock) { readings[word] }
    }

    /** 文本里是否包含任何可查的汉字词。 */
    fun hasAnyIn(text: String): Boolean {
        if (text.isEmpty()) return false
        synchronized(lock) {
            if (readings.isEmpty()) return false
            return keysByLength.any { it.isNotEmpty() && text.contains(it, ignoreCase = false) }
        }
    }

    /**
     * 把文本里查得到的汉字词替换成读音（假名或罗马音混排）。
     *
     * 结果再交给 [Romaji.convert] 就能得到整行罗马音；查不到的汉字原样保留。
     */
    fun annotate(text: String): String {
        if (text.isEmpty()) return text
        val keys = keysByLength
        if (keys.isEmpty()) return text
        val sb = StringBuilder(text.length * 2)
        var i = 0
        while (i < text.length) {
            var hit: String? = null
            for (key in keys) {
                if (key.length <= text.length - i && text.regionMatches(i, key, 0, key.length)) {
                    hit = key
                    break
                }
            }
            if (hit != null) {
                sb.append(synchronized(lock) { readings[hit] })
                i += hit.length
            } else {
                sb.append(text[i])
                i++
            }
        }
        return sb.toString()
    }

    internal fun parse(text: String): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            val tab = line.indexOf('\t')
            val sep = if (tab > 0) tab else line.indexOf(' ')
            if (sep <= 0) continue
            val word = line.substring(0, sep).trim()
            val value = line.substring(sep + 1).trim()
            if (word.isEmpty() || value.isEmpty()) continue
            // 假名读音先转罗马音；直接写罗马音的原样用
            val romaji = if (value.all { it.code < 0x80 }) value else Romaji.convert(value)
            out[word] = romaji
        }
        return out
    }

    internal fun resetForTest() {
        synchronized(lock) {
            readings.clear()
            keysByLength = emptyList()
            file = null
            loadedStamp = -1L
            version++
        }
    }
}
