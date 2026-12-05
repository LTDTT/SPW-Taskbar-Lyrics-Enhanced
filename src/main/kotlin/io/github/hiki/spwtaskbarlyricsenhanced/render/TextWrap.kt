package io.github.hiki.spwtaskbarlyricsenhanced.render

/**
 * 长句折行。
 *
 * 任务栏是横条，一行放不下的歌词以前直接省略号截断——后半句永远看不到。
 * 这里把超长行按可用宽度折成最多 [maxLines] 行：
 *
 * - 优先在**空格**处断开（英文/带空格的歌词）；
 * - 其次在**中文/日文标点**处断开（`，。、！？；：」』`）；
 * - 再不行就按字符硬断（CJK 每字等宽，硬断不算难看）；
 * - 折到上限还放不下时，最后一行用省略号收尾。
 *
 * 故意做成纯函数（宽度用 [measure] 注入）：绘制端传字体度量，测试传假度量，
 * 这样断行规则能被单测盯住，不依赖本机字体。
 */
object TextWrap {

    /** 适合作为断点的标点（断开后标点归前一行）。 */
    private const val BREAK_PUNCTUATION = "，。、！？；：,.;:!?）)」』】》 \t"

    /** 不允许出现在行首的标点（避头尾规则）：它们会贴到上一行末尾。 */
    private const val NO_LINE_START = "，。、！？；：,.;:!?）)」』】》"

    /**
     * @param maxWidth 单行可用宽度（像素）
     * @param maxLines 最多折几行
     * @param measure 量宽函数（文本 → 像素）
     * @return 折好的各行；整行放得下时返回单元素列表
     */
    fun wrap(
        text: String,
        maxWidth: Double,
        maxLines: Int,
        measure: (String) -> Double
    ): List<String> {
        if (text.isEmpty() || maxWidth <= 0.0 || maxLines <= 0) return listOf(text)
        if (measure(text) <= maxWidth) return listOf(text)

        val out = ArrayList<String>(maxLines)
        var remaining = text
        while (out.size < maxLines - 1 && remaining.isNotEmpty()) {
            val fit = longestPrefix(remaining, maxWidth, measure)
            if (fit >= remaining.length) break
            val cut = breakPoint(remaining, fit)
            if (cut <= 0) break
            out.add(remaining.substring(0, cut).trim())
            remaining = remaining.substring(cut).trimStart()
        }
        if (remaining.isNotEmpty()) {
            // 最后一行：放不下才截断并加省略号
            out.add(if (measure(remaining) <= maxWidth) remaining else ellipsize(remaining, maxWidth, measure))
        }
        return out.filter { it.isNotEmpty() }.ifEmpty { listOf(text) }
    }

    /** 在 [limit] 以内能量到的最长前缀长度（字符数）。 */
    private fun longestPrefix(text: String, maxWidth: Double, measure: (String) -> Double): Int {
        var low = 0
        var high = text.length
        while (low < high) {
            val mid = (low + high + 1) / 2
            if (measure(text.substring(0, mid)) <= maxWidth) low = mid else high = mid - 1
        }
        return low
    }

    /** 在 [fit] 附近找合适的断点；返回断开位置（前一段的结束下标）。 */
    private fun breakPoint(text: String, fit: Int): Int {
        if (fit >= text.length) return text.length
        // 从后往前找标点（最多回退 1/3 行宽，避免把句子断得太碎）
        val back = maxOf(0, fit - fit / 3)
        for (i in fit downTo back) {
            if (i > 0 && BREAK_PUNCTUATION.indexOf(text[i - 1]) >= 0) return i
        }
        // 避头尾：如果断点后是句读标点，把它拉回前一行
        var cut = fit
        while (cut > 1 && cut < text.length && NO_LINE_START.indexOf(text[cut]) >= 0) {
            cut--
        }
        return cut
    }

    private fun ellipsize(text: String, maxWidth: Double, measure: (String) -> Double): String {
        if (measure("…") > maxWidth) return "…"
        var low = 0
        var high = text.length
        while (low < high) {
            val mid = (low + high + 1) / 2
            if (measure(text.substring(0, mid) + "…") <= maxWidth) low = mid else high = mid - 1
        }
        return text.substring(0, low) + "…"
    }
}
