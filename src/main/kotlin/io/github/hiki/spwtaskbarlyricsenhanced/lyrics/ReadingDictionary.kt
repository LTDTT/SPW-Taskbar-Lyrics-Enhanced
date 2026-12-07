package io.github.hiki.spwtaskbarlyricsenhanced.lyrics

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPInputStream

/**
 * 内置日语读音表：汉字词 → 假名读音。
 *
 * ## 数据来源
 *
 * 由 `tools/build_readings.py` 从 **JMdict**（EDRDG）生成：只保留含汉字的词条、
 * 按频率标记择优读音，输出 `词<TAB>假名`。JMdict 采用 CC BY-SA 4.0，
 * 生成的精简表同样是其衍生数据，署名见 `THIRD-PARTY-NOTICES.txt`。
 *
 * ## 为什么不用「词 → String 的 HashMap」
 *
 * 22.7 万条词条直接建成 String 映射要几十 MB 堆；任务栏插件常驻进程，这个代价太大。
 * 这里把 gzip 解压后的原始字节整块留着（约 7MB），再维护两排 int 偏移做**二分查找**：
 * 查词时直接比较 UTF-8 字节，命中后才解码出读音字符串。内存约 9MB，可接受。
 *
 * ## 覆盖与限制
 *
 * - 词条来自词典，歌词里的生僻词、人名、专有名词可能查不到 → 该字不注音；
 * - 只做读音替换，不做分词语法分析；长词优先（最长匹配）。
 */
object ReadingDictionary {

    private const val RESOURCE = "/romaji/readings.tsv.gz"

    private class Table(
        val bytes: ByteArray,
        val keyStart: IntArray,
        val keyLen: IntArray,
        val valStart: IntArray,
        val valLen: IntArray,
        val maxKeyChars: Int
    )

    @Volatile
    private var table: Table? = null

    @Volatile
    private var loadAttempted = false

    /** 测试注入的小词典（null = 用内置资源）。 */
    @Volatile
    private var testMap: Map<String, String>? = null

    val entryCount: Int
        get() = ensureLoaded()?.keyStart?.size ?: 0

    /** 读音表是否可用（资源缺失/损坏/测试禁用时返回 false，功能退回只标假名）。 */
    fun isAvailable(): Boolean = testMap?.isNotEmpty() ?: (ensureLoaded() != null)

    /** 后台预加载：开启罗马音后先把表读进来，避免第一帧卡一下。 */
    private val preloading = java.util.concurrent.atomic.AtomicBoolean(false)

    fun preloadAsync() {
        if (!preloading.compareAndSet(false, true)) return
        Thread {
            runCatching { ensureLoaded() }
        }.apply {
            isDaemon = true
            name = "spw-reading-preload"
            start()
        }
    }

    internal fun preloadForTest() {
        ensureLoaded()
    }

    /**
     * 测试钩子：注入小词典。
     *
     * 传空 map = **禁用读音表**，用于验证「没有词典时的旧行为」。
     */
    internal fun attachForTest(entries: Map<String, String>) {
        testMap = entries
        table = null
        loadAttempted = true
    }

    internal fun resetForTest() {
        testMap = null
        table = null
        loadAttempted = false
    }

    /** 精确查词（词可以含假名，如「食べる」）。 */
    fun lookup(word: String): String? {
        if (word.isEmpty()) return null
        testMap?.let { return it[word] }
        val t = ensureLoaded() ?: return null
        val query = word.toByteArray(Charsets.UTF_8)
        var low = 0
        var high = t.keyStart.size - 1
        while (low <= high) {
            val mid = (low + high) ushr 1
            val cmp = compare(t.bytes, t.keyStart[mid], t.keyLen[mid], query)
            when {
                cmp == 0 -> return String(
                    t.bytes, t.valStart[mid], t.valLen[mid], Charsets.UTF_8
                )
                cmp < 0 -> low = mid + 1
                else -> high = mid - 1
            }
        }
        return null
    }

    /**
     * 把文本里的汉字词替换成假名读音，假名/拉丁/标点原样保留。
     *
     * 最长匹配优先：`所為` 命中后不会再拆成 `所` + `為`。
     */
    fun annotate(text: String): String {
        if (text.isEmpty()) return text
        val annotations = perCharAnnotations(text) ?: return text
        val sb = StringBuilder(text.length * 2)
        for (i in text.indices) {
            sb.append(annotations[i] ?: text[i].toString())
        }
        return sb.toString()
    }

    /**
     * 逐字注音：每个字符对应「假名读音」或 null（查不到）。
     *
     * - 假名、拉丁、标点：返回自身（便于上层直接转换）；
     * - 汉字词按读音**按字数比例摊到每个汉字**，这样跨字级单元也能对齐。
     */
    fun perCharAnnotations(text: String): Array<String?>? {
        if (text.isEmpty()) return emptyArray()
        if (!isAvailable()) return null
        val out = arrayOfNulls<String>(text.length)
        var i = 0
        while (i < text.length) {
            val ch = text[i]
            if (!isKanji(ch)) {
                out[i] = ch.toString()
                i++
                continue
            }
            // 最长匹配（词可含假名，如 食べる / 申し込む）
            val maxLen = minOf(maxKeyChars(), text.length - i)
            var matchedLen = 0
            var reading: String? = null
            var len = maxLen
            while (len >= 1) {
                val candidate = text.substring(i, i + len)
                val r = lookup(candidate)
                if (r != null) {
                    matchedLen = len
                    reading = r
                    break
                }
                len--
            }
            if (matchedLen == 0 || reading == null) {
                // 单字也没查到：该字不注音
                out[i] = null
                i++
                continue
            }
            if (matchedLen == 1) {
                out[i] = reading
            } else {
                // 按字数把读音摊开：2 个字 → 读音对半，便于跨字级单元对齐
                var consumed = 0
                for (k in 0 until matchedLen) {
                    val from = consumed
                    consumed += reading.length / matchedLen +
                        if (k < reading.length % matchedLen) 1 else 0
                    out[i + k] = reading.substring(
                        from.coerceAtMost(reading.length),
                        consumed.coerceAtMost(reading.length)
                    )
                }
            }
            i += matchedLen
        }
        return out
    }

    /**
     * 一行汉字里能被词典读出来的比例（0~1）。
     *
     * 用途：区分中文行。日文句子（哪怕全汉字）基本都能查到读音；中文句子
     * 用了大量中文专用词，覆盖率会很低。
     */
    fun kanjiCoverage(text: String): Double {
        val annotations = perCharAnnotations(text) ?: return 0.0
        var total = 0
        var covered = 0
        for (i in text.indices) {
            if (JapaneseScript.isHan(text[i])) {
                total++
                if (annotations.getOrNull(i) != null) covered++
            }
        }
        return if (total == 0) 0.0 else covered.toDouble() / total
    }

    private fun maxKeyChars(): Int = testMap?.keys?.maxOfOrNull { it.length } ?: (table?.maxKeyChars ?: 1)

    private fun ensureLoaded(): Table? {
        // 测试模式（含"禁用"）一律不读真实资源
        if (testMap != null) return null
        table?.let { return it }
        if (loadAttempted) return table
        synchronized(this) {
            if (loadAttempted) return table
            loadAttempted = true
            table = runCatching { parseResource() }.getOrNull()
            return table
        }
    }

    private fun parseResource(): Table? {
        val stream = ReadingDictionary::class.java.getResourceAsStream(RESOURCE) ?: return null
        val decompressed = ByteArrayOutputStream(8 * 1024 * 1024)
        GZIPInputStream(ByteArrayInputStream(stream.readBytes())).use { gz ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = gz.read(buf)
                if (n <= 0) break
                decompressed.write(buf, 0, n)
            }
        }
        val bytes = decompressed.toByteArray()
        // 第一遍数行（跳过 # 注释行），第二遍填偏移
        var count = 0
        var idx = 0
        var lineStart = 0
        while (idx < bytes.size) {
            if (bytes[idx] == '\n'.code.toByte()) {
                if (idx > lineStart && bytes[lineStart] != '#'.code.toByte()) count++
                lineStart = idx + 1
            }
            idx++
        }
        if (count == 0) return null
        val keyStart = IntArray(count)
        val keyLen = IntArray(count)
        val valStart = IntArray(count)
        val valLen = IntArray(count)
        var maxChars = 1
        var n = 0
        lineStart = 0
        idx = 0
        while (idx <= bytes.size) {
            if (idx == bytes.size || bytes[idx] == '\n'.code.toByte()) {
                if (idx > lineStart && bytes[lineStart] != '#'.code.toByte()) {
                    var tab = lineStart
                    while (tab < idx && bytes[tab] != '\t'.code.toByte()) tab++
                    if (tab < idx) {
                        keyStart[n] = lineStart
                        keyLen[n] = tab - lineStart
                        valStart[n] = tab + 1
                        valLen[n] = idx - tab - 1
                        val chars = utf8CharCount(bytes, lineStart, keyLen[n])
                        if (chars > maxChars) maxChars = chars
                        n++
                    }
                }
                lineStart = idx + 1
            }
            idx++
        }
        if (n == 0) return null
        return Table(bytes, keyStart, keyLen, valStart, valLen, maxChars)
    }

    private fun utf8CharCount(bytes: ByteArray, from: Int, len: Int): Int {
        var count = 0
        var i = from
        val end = from + len
        while (i < end) {
            val b = bytes[i].toInt() and 0xFF
            i += when {
                b < 0x80 -> 1
                b and 0xE0 == 0xC0 -> 2
                b and 0xF0 == 0xE0 -> 3
                else -> 4
            }
            count++
        }
        return count
    }

    /** UTF-8 字节序比较（与 Unicode 码点序一致）。 */
    private fun compare(bytes: ByteArray, offset: Int, len: Int, other: ByteArray): Int {
        val n = minOf(len, other.size)
        for (i in 0 until n) {
            val a = bytes[offset + i].toInt() and 0xFF
            val b = other[i].toInt() and 0xFF
            if (a != b) return a - b
        }
        return len - other.size
    }

    private fun isKanji(ch: Char): Boolean =
        ch in '\u3400'..'\u4DBF' || ch in '\u4E00'..'\u9FFF' || ch in '\uF900'..'\uFAFF'
}
