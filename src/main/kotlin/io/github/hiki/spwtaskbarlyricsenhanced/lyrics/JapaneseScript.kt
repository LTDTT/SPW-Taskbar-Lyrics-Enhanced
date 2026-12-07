package io.github.hiki.spwtaskbarlyricsenhanced.lyrics

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPInputStream

/**
 * 日文汉字字符集（来自 KANJIDIC2）。
 *
 * 用途：区分**中文**歌词。中日共用大量汉字，但中文专用字（简化字如「们、这、说」，
 * 或部分繁体专用字如「們、這、說」）不在日文汉字集里。一行里只要出现这种字，
 * 就判定为中文行，不拿日文读音去注音。
 *
 * 为什么不用「有没有假名」一刀切：同一首歌里可能中日歌词混排，
 * 需要**逐行**判断，而不是整曲开关。
 */
object JapaneseScript {

    private const val RESOURCE = "/romaji/japanese-kanji.txt.gz"

    @Volatile
    private var chars: CharArray? = null

    @Volatile
    private var loaded = false

    @Volatile
    private var testSet: Set<Char>? = null

    val size: Int
        get() = testSet?.size ?: (ensureLoaded()?.size ?: 0)

    internal fun attachForTest(set: Set<Char>) {
        testSet = set
        chars = null
        loaded = true
    }

    internal fun resetForTest() {
        testSet = null
        chars = null
        loaded = false
    }

    /** 这个汉字是否属于日文汉字集；资源缺失时保守返回 true（退化为旧行为）。 */
    fun isJapaneseKanji(ch: Char): Boolean {
        testSet?.let { return it.contains(ch) }
        val table = ensureLoaded() ?: return true
        var low = 0
        var high = table.size - 1
        while (low <= high) {
            val mid = (low + high) ushr 1
            val v = table[mid]
            when {
                v == ch -> return true
                v < ch -> low = mid + 1
                else -> high = mid - 1
            }
        }
        return false
    }

    /** 行内是否含有「不是日文汉字」的汉字（中文专用字）。 */
    fun hasNonJapaneseHan(text: String): Boolean {
        for (ch in text) {
            if (isHan(ch) && !isJapaneseKanji(ch)) return true
        }
        return false
    }

    fun isHan(ch: Char): Boolean =
        ch in '\u3400'..'\u4DBF' || ch in '\u4E00'..'\u9FFF' || ch in '\uF900'..'\uFAFF'

    private fun ensureLoaded(): CharArray? {
        if (testSet != null) return null
        chars?.let { return it }
        if (loaded) return chars
        synchronized(this) {
            if (loaded) return chars
            loaded = true
            chars = runCatching { parseResource() }.getOrNull()
            return chars
        }
    }

    private fun parseResource(): CharArray? {
        val stream = JapaneseScript::class.java.getResourceAsStream(RESOURCE) ?: return null
        val out = ByteArrayOutputStream(64 * 1024)
        GZIPInputStream(ByteArrayInputStream(stream.readBytes())).use { gz ->
            val buf = ByteArray(8 * 1024)
            while (true) {
                val n = gz.read(buf)
                if (n <= 0) break
                out.write(buf, 0, n)
            }
        }
        val text = out.toString(Charsets.UTF_8.name())
        val list = ArrayList<Char>(text.length)
        for (line in text.lineSequence()) {
            val t = line.trim()
            if (t.isEmpty() || t.startsWith("#")) continue
            list.add(t[0])
        }
        if (list.isEmpty()) return null
        val arr = list.toCharArray()
        arr.sort()
        return arr
    }
}
