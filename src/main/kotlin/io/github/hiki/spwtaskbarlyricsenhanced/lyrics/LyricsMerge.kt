package io.github.hiki.spwtaskbarlyricsenhanced.lyrics

/**
 * 把「原文 / 译文两份歌词」合并成一份双语 LRC。
 *
 * 内嵌标签里双语有两种常见存法：
 * - Vorbis Comment：`LYRICS` 放原文、`UNSYNCEDLYRICS`（或 `LYRICS_TRANSLATION`）放译文；
 * - ID3：两条不同语言的 `USLT` 帧。
 *
 * 插件侧的解析器本来就是按「同一时间戳两行 = 原文 + 译文」配对双语的
 * （见 `LrcParser.groupByTimestamp`），所以这里只要把两份文档按时间戳
 * **交错成同时间戳的两行**即可，不需要另开一条解析路径。
 *
 * ⚠️ 合并的前提是两份文档的**时间戳逐行完全对齐**。对不齐就绝不合并——
 * 强行合会得到"这句原文配下一句译文"，比没有译文更糟。
 * 行数不同、任何一行时间戳不一致，都退回只保留原文。
 */
internal object LyricsMerge {

    /** 行首时间戳 + 正文（与解析器同一形状，但这里只需要两个分量）。 */
    private val LINE_TAG = Regex(
        """^\[(\d{1,3})[:：](\d{1,2})(?:[.．:：,，](\d*))?](.*)$"""
    )

    /** 少于这么多行就不值得合并（也避免把零星的间奏提示当成译文）。 */
    private const val MIN_LINES = 3

    private class Line(val ms: Long, val text: String)

    /**
     * @return 合并后的双语 LRC；不满足对齐条件时返回 null（调用方保留原文）。
     */
    fun merge(original: String, translation: String): String? {
        if (original.isBlank() || translation.isBlank()) return null
        if (original.trim() == translation.trim()) return null
        val a = timeline(original)
        val b = timeline(translation)
        if (a.size < MIN_LINES || a.size != b.size) return null
        for (i in a.indices) {
            if (a[i].ms != b[i].ms) return null
        }
        val sb = StringBuilder(original.length + translation.length + 64)
        for (i in a.indices) {
            sb.append('[').append(format(a[i].ms)).append(']').append(a[i].text).append('\n')
            sb.append('[').append(format(b[i].ms)).append(']').append(b[i].text).append('\n')
        }
        return sb.toString()
    }

    private fun timeline(raw: String): List<Line> = raw.lineSequence()
        .mapNotNull { line ->
            val m = LINE_TAG.find(line.trim()) ?: return@mapNotNull null
            val minutes = m.groupValues[1].toLongOrNull() ?: return@mapNotNull null
            val seconds = m.groupValues[2].toLongOrNull() ?: 0L
            val ms = (minutes * 60 + seconds) * 1_000 + fractionMillis(m.groupValues[3])
            Line(ms, m.groupValues[4].trim())
        }
        .filter { it.text.isNotEmpty() }
        .toList()

    private fun fractionMillis(fraction: String): Long = when {
        fraction.isEmpty() -> 0L
        fraction.length == 1 -> fraction.toLong() * 100
        fraction.length == 2 -> fraction.toLong() * 10
        else -> fraction.substring(0, 3).toLong()
    }

    /** 统一写成 `mm:ss.mmm`，与解析器的取整口径一致。 */
    private fun format(ms: Long): String {
        val total = ms.coerceAtLeast(0L)
        val minutes = total / 60_000
        val seconds = (total % 60_000) / 1_000
        val millis = total % 1_000
        return "%02d:%02d.%03d".format(minutes, seconds, millis)
    }
}
