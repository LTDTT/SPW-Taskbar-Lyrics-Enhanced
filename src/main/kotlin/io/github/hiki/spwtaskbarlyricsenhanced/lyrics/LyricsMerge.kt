package io.github.hiki.spwtaskbarlyricsenhanced.lyrics

import kotlin.math.abs

/**
 * 把「原文 / 译文两份歌词」合并成一份双语 LRC。
 *
 * 内嵌标签里双语有两种常见存法：
 * - Vorbis Comment：`LYRICS` 放原文、`UNSYNCEDLYRICS`（或 `LYRICS_TRANSLATION`）放译文；
 * - ID3：两条不同语言的 `USLT` 帧。
 *
 * 插件侧的解析器本来就是按「同一时间戳两行 = 原文 + 译文」配对双语的
 * （见 `LrcParser.groupByTimestamp`），所以这里只要把两份文档按行
 * **交错成同时间戳的两行**即可，不需要另开一条解析路径。
 *
 * ## 对齐规则（v1.4.2 起放宽）
 *
 * 早先要求两份文档**时间戳逐行完全一致**，对不齐就不合并——那样会漏掉大量
 * 手工制作的译文（导出工具常把时间戳重写成自己的）。现在的规则：
 *
 * | 译文形态 | 处理 |
 * |---|---|
 * | 每行都带时间戳、且逐行偏差 ≤ [TOLERANCE_MS] | 按行合并，采用**原文**时间戳 |
 * | 完全不带时间戳的纯文本（每行一句） | 按行号配对 |
 * | 带时间戳但偏差超出容差 | 不合并 |
 * | 行数不同 / 有时间戳和无时间戳混在一起 | 不合并 |
 *
 * 容差的取法：LRC 行级手工微调通常在一两百毫秒内；超过半秒就说明两份文档
 * 说的不是同一件事，硬合会得到"这句原文配下一句译文"，比没有译文更糟。
 */
internal object LyricsMerge {

    /** 行首时间戳 + 正文（与解析器同一形状，但这里只需要两个分量）。 */
    private val LINE_TAG = Regex(
        """^\[(\d{1,3})[:：](\d{1,2})(?:[.．:：,，](\d*))?](.*)$"""
    )

    /** 少于这么多行就不值得合并（也避免把零星的间奏提示当成译文）。 */
    private const val MIN_LINES = 3

    /** 逐行允许的时间偏差。 */
    internal const val TOLERANCE_MS = 500L

    private class Line(val ms: Long, val text: String)

    /**
     * @return 合并后的双语 LRC；不满足对齐条件时返回 null（调用方保留原文）。
     */
    fun merge(original: String, translation: String): String? {
        if (original.isBlank() || translation.isBlank()) return null
        if (original.trim() == translation.trim()) return null

        val a = timeline(original)
        if (a.size < MIN_LINES) return null

        val b = translationTimeline(translation) ?: return null
        if (a.size != b.size) return null

        // 只有带时间戳的译文才需要检查偏差；纯文本译文按行号配对
        val timed = b.first().ms >= 0
        if (timed) {
            for (i in a.indices) {
                if (abs(a[i].ms - b[i].ms) > TOLERANCE_MS) return null
            }
        }

        val sb = StringBuilder(original.length + translation.length + 64)
        for (i in a.indices) {
            sb.append('[').append(format(a[i].ms)).append(']').append(a[i].text).append('\n')
            // 译文统一采用原文的时间戳：解析器靠"同时间戳两行"配对，
            // 保留两边的微小差值反而会让它们配不上
            sb.append('[').append(format(a[i].ms)).append(']').append(b[i].text).append('\n')
        }
        return sb.toString()
    }

    /**
     * 译文的两种可接受形态；混在一起（部分带标签、部分不带）一律放弃。
     */
    private fun translationTimeline(raw: String): List<Line>? {
        val plain = raw.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        val tagged = timeline(raw)
        return when {
            tagged.size == plain.size -> tagged
            tagged.isEmpty() -> plain.map { Line(-1L, it) }
            else -> null
        }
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
