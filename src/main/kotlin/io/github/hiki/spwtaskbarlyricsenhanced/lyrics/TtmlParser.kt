package io.github.hiki.spwtaskbarlyricsenhanced.lyrics

/**
 * TTML 歌词解析（Apple Music / QQ 音乐等导出的 `.ttml`、内嵌在 m4a 里的 TTML）。
 *
 * ## 形状
 *
 * ```xml
 * <tt><body><div>
 *   <p begin="00:12.345" end="00:16.000">
 *     <span begin="00:12.345" end="00:12.800">我</span>
 *     <span begin="00:12.800" end="00:13.400">们</span>
 *   </p>
 * </div></body></tt>
 * ```
 *
 * - `<p>` 是一行，`<span>` 是**字级**时间（正是本插件想要的粒度）；
 * - 时间可以是 `hh:mm:ss.mmm`、`mm:ss.mmm`、`12.345s`、`12345ms`、纯秒数；
 * - `<br/>` 当空格；XML 实体（`&amp;` 等）要还原；
 * - 有些实现用 `ttm:role="x-translation"` 的 `<p>` 放译文 → 挂到同一时间点的原文行上。
 *
 * ## 为什么手写而不用 `javax.xml`
 *
 * 宿主的 JVM 是**裁剪过的 jlink 镜像**，可用模块很少，`java.xml` 不保证存在；
 * 再者 TTML 的实际文件里常混着未声明的命名空间前缀，严格解析器反而会整份拒收。
 * 这里只做「找 `<p>`、找 `<span>`、读属性、收文本」，遇到不认识的标签就跳过，
 * 单个坏块不会毁掉整份歌词。
 */
internal object TtmlParser {

    private val P_BLOCK = Regex("""<p\b([^>]*)>(.*?)</p\s*>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
    private val SPAN_BLOCK = Regex("""<span\b([^>]*)>(.*?)</span\s*>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
    private val ATTR = Regex("""([\w:.-]+)\s*=\s*"([^"]*)"|([\w:.-]+)\s*=\s*'([^']*)'""")
    private val ANY_TAG = Regex("""<[^>]*>""")
    private val TAG_OR_BR = Regex("""<[^>]*>""")
    private val WHITESPACE = Regex("""\s+""")
    /** TTML2 的注音：`<ruby>基准<rt>注音</rt></ruby>`。 */
    private val RUBY_BLOCK = Regex(
        """<ruby\b[^>]*>(.*?)</ruby\s*>""",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
    )
    private val RT_BLOCK = Regex(
        """<rt\b[^>]*>(.*?)</rt\s*>""",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
    )

    private val CLOCK = Regex("""^(?:(\d+):)?(\d{1,3}):(\d{1,2})(?:[.,](\d{1,6}))?$""")
    private val OFFSET = Regex("""^(-?\d+(?:[.,]\d+)?)\s*(h|m|s|ms|f|t)?$""", RegexOption.IGNORE_CASE)

    /** 一份内容像不像 TTML：有 `<tt` 且有 `<p`。 */
    fun looksLikeTtml(raw: String): Boolean =
        raw.contains("<tt", ignoreCase = true) && raw.contains("<p", ignoreCase = true)

    fun parse(raw: String): List<LyricLine> {
        val blocks = P_BLOCK.findAll(raw).toList()
        if (blocks.isEmpty()) return emptyList()

        // 第一遍：译文段（`ttm:role="x-translation"`）先收起来。
        // 译文段通常排在原文之后，边解析边挂会挂不上。
        val translations = HashMap<Long, String>()
        for (block in blocks) {
            val attrs = attributes(block.groupValues[1])
            val role = attrs["ttm:role"] ?: continue
            if (!role.contains("translation", ignoreCase = true)) continue
            val begin = parseTime(attrs["begin"]) ?: continue
            val text = normalize(unescape(stripTags(block.groupValues[2])))
            if (text.isNotEmpty()) translations[begin] = text
        }

        val lines = ArrayList<LyricLine>(blocks.size)
        for (block in blocks) {
            val attrs = attributes(block.groupValues[1])
            val begin = parseTime(attrs["begin"]) ?: continue
            val role = attrs["ttm:role"] ?: ""
            if (role.contains("translation", ignoreCase = true)) continue

            val end = parseTime(attrs["end"]) ?: parseTime(attrs["dur"])?.let { begin + it } ?: -1L
            val body = block.groupValues[2]

            val cells = ArrayList<LyricCell>()
            val textParts = StringBuilder()

            // 把文本节点和 span 按出现顺序拼起来
            var cursor = 0
            for (span in SPAN_BLOCK.findAll(body)) {
                appendRun(textParts, body.substring(cursor, span.range.first), outsideSpan = true)
                cursor = span.range.last + 1

                val sAttrs = attributes(span.groupValues[1])
                val inner = span.groupValues[2]
                // 注音有两种写法：<ruby>漢<rt>かん</rt></ruby>，或 ttm:ruby="かん" 属性。
                // 正文只取基准文本，注音单独存进单元里（渲染端直接用它转罗马音）。
                val ruby = rubyOf(inner) ?: sAttrs["ttm:ruby"]?.trim()?.takeIf { it.isNotEmpty() }
                val spanText = normalize(unescape(stripTags(stripRuby(inner))))
                if (spanText.isEmpty()) continue
                // 追加时**不做 trim**：<span> world</span> 的前导空格是内容的一部分
                appendRun(textParts, unescape(stripRuby(inner)), outsideSpan = false)

                val sBegin = parseTime(sAttrs["begin"]) ?: begin
                val sEnd = parseTime(sAttrs["end"]) ?: parseTime(sAttrs["dur"])?.let { sBegin + it } ?: -1L
                cells.add(
                    LyricCell(
                        sBegin,
                        if (sEnd > sBegin) sEnd else sBegin,
                        spanText,
                        ruby?.let { unescape(ANY_TAG.replace(it, "")).trim() }?.takeIf { it.isNotEmpty() }
                    )
                )
            }
            appendRun(textParts, body.substring(cursor), outsideSpan = true)

            val text = textParts.toString().replace(WHITESPACE, " ").trim()
            if (text.isBlank()) continue

            // 行时长：有 end 用 end；否则用最后一个字的时间，再不行 +4s
            val lineEnd = when {
                end > begin -> end
                cells.isNotEmpty() && cells.last().endMs > cells.last().startMs -> cells.last().endMs
                else -> begin + DEFAULT_LINE_MS
            }
            lines.add(
                LyricLine(
                    startMs = begin,
                    endMs = lineEnd,
                    text = text,
                    translation = translations[begin],
                    cells = cells
                )
            )
        }

        // 缺失 end 时用下一行的开始补齐，避免最后一句一直亮着
        val fixed = ArrayList<LyricLine>(lines.size)
        for (i in lines.indices) {
            val line = lines[i]
            val next = lines.getOrNull(i + 1)?.startMs
            val end = if (line.endMs > line.startMs) line.endMs else (next ?: (line.startMs + DEFAULT_LINE_MS))
            fixed.add(if (end == line.endMs) line else line.copy(endMs = end))
        }
        return fixed.sortedBy { it.startMs }
    }

    /**
     * 拼接一段文本。
     *
     * - **元素之间的空白是排版用的**（换行 + 缩进），整段丢弃。否则 `<span>我</span>\n
     *   <span>们</span>` 会拼成「我 们」；
     * - span 内部的空白是内容（`<span> world</span>` 的前导空格要留），压成单个空格。
     */
    private fun appendRun(sb: StringBuilder, raw: String, outsideSpan: Boolean) {
        if (raw.isEmpty()) return
        val decoded = unescape(
            stripRuby(raw.replace("<br/>", " ").replace("<br />", " "))
        ).replace(TAG_OR_BR, " ")
        if (outsideSpan && decoded.isBlank()) return
        sb.append(decoded.replace(WHITESPACE, " "))
    }

    /**
     * 把 `<ruby>基准<rt>注音</rt></ruby>` 还原成只有基准文本。
     *
     * `<rt>` 里的内容不能在正文里重复出现，否则会显示成「漢かん」这种双份。
     */
    private fun stripRuby(raw: String): String {
        if (!raw.contains("<ruby", ignoreCase = true) && !raw.contains("<rt", ignoreCase = true)) {
            return raw
        }
        var out = raw
        for (m in RUBY_BLOCK.findAll(raw)) {
            out = out.replace(m.value, RT_BLOCK.replace(m.groupValues[1], ""))
        }
        return RT_BLOCK.replace(out, "")
    }

    /** 取出一段 TTML 里的注音文本（多个注音按顺序拼接）。 */
    private fun rubyOf(raw: String): String? {
        if (!raw.contains("<ruby", ignoreCase = true) && !raw.contains("<rt", ignoreCase = true)) {
            return null
        }
        val parts = ArrayList<String>()
        for (m in RUBY_BLOCK.findAll(raw)) {
            for (rt in RT_BLOCK.findAll(m.groupValues[1])) {
                val text = unescape(ANY_TAG.replace(rt.groupValues[1], "")).trim()
                if (text.isNotEmpty()) parts.add(text)
            }
        }
        if (parts.isEmpty()) {
            for (rt in RT_BLOCK.findAll(raw)) {
                val text = unescape(ANY_TAG.replace(rt.groupValues[1], "")).trim()
                if (text.isNotEmpty()) parts.add(text)
            }
        }
        return parts.joinToString("").takeIf { it.isNotEmpty() }
    }

    private fun normalize(raw: String): String = raw.replace(WHITESPACE, " ").trim()

    private fun attributes(raw: String): Map<String, String> {
        val out = HashMap<String, String>()
        for (m in ATTR.findAll(raw)) {
            val key = (m.groupValues[1].ifEmpty { m.groupValues[3] }).lowercase()
            val value = m.groupValues[2].ifEmpty { m.groupValues[4] }
            out[key] = value
        }
        return out
    }

    /**
     * 解析 TTML 时间。
     *
     * 支持 `hh:mm:ss.mmm` / `mm:ss.mmm` / `12.345s` / `345ms` / 纯秒。
     * `f`（帧）与 `t`（tick）需要 `ttp:frameRate`/`ttp:tickRate`，我们不做换算，
     * 直接返回 null —— 调用方会退回按行处理，不至于整份歌词丢掉。
     */
    fun parseTime(value: String?): Long? {
        val text = value?.trim() ?: return null
        if (text.isEmpty()) return null

        CLOCK.matchEntire(text)?.let { m ->
            val hours = m.groupValues[1].toLongOrNull() ?: 0L
            val minutes = m.groupValues[2].toLong()
            val seconds = m.groupValues[3].toLong()
            val fraction = fractionMs(m.groupValues[4])
            return ((hours * 60 + minutes) * 60 + seconds) * 1000 + fraction
        }

        OFFSET.matchEntire(text)?.let { m ->
            val number = m.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return null
            return when (m.groupValues[2].lowercase()) {
                "h" -> (number * 3_600_000).toLong()
                "m" -> (number * 60_000).toLong()
                "ms" -> number.toLong()
                "s", "" -> (number * 1000).toLong()
                else -> null // f / t：缺帧率信息，放弃换算
            }
        }
        return null
    }

    private fun fractionMs(digits: String): Long {
        if (digits.isEmpty()) return 0L
        val padded = (digits + "000").substring(0, 3)
        return padded.toLong()
    }

    private fun stripTags(raw: String): String =
        unescape(ANY_TAG.replace(raw.replace("<br/>", " ").replace("<br />", " "), " "))

    private fun unescape(raw: String): String {
        if (!raw.contains('&')) return raw
        val sb = StringBuilder(raw.length)
        var i = 0
        while (i < raw.length) {
            val c = raw[i]
            if (c == '&') {
                val semi = raw.indexOf(';', i + 1)
                if (semi > i && semi - i <= 8) {
                    val entity = raw.substring(i + 1, semi)
                    val replacement = when (entity.lowercase()) {
                        "amp" -> "&"
                        "lt" -> "<"
                        "gt" -> ">"
                        "quot" -> "\""
                        "apos" -> "'"
                        "nbsp" -> " "
                        else -> null
                    }
                    if (replacement != null) {
                        sb.append(replacement)
                        i = semi + 1
                        continue
                    }
                    if (entity.startsWith("#")) {
                        val code = if (entity.startsWith("#x") || entity.startsWith("#X")) {
                            entity.substring(2).toIntOrNull(16)
                        } else {
                            entity.substring(1).toIntOrNull()
                        }
                        if (code != null && code in 1..0x10FFFF) {
                            sb.appendCodePoint(code)
                            i = semi + 1
                            continue
                        }
                    }
                }
            }
            sb.append(c)
            i++
        }
        return sb.toString()
    }

    /** 行时长缺失时的兜底。 */
    private const val DEFAULT_LINE_MS = 4_000L
}
