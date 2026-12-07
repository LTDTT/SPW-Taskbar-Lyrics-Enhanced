package io.github.hiki.spwtaskbarlyricsenhanced.render

import io.github.hiki.spwtaskbarlyricsenhanced.lyrics.LyricCell
import io.github.hiki.spwtaskbarlyricsenhanced.lyrics.LyricLine
import io.github.hiki.spwtaskbarlyricsenhanced.lyrics.ReadingDictionary
import io.github.hiki.spwtaskbarlyricsenhanced.lyrics.Romaji

/** 某一时刻该显示的内容：主行 + （可能的）第二行 + （可能的）罗马音行。 */
data class LyricSelection(
    /** 主行在时间轴里的下标。 */
    val index: Int,
    val mainText: String,
    val secondText: String?,
    val secondKind: SecondLineKind,
    /** 罗马音（显示在**主行上方**），没有就是 null。 */
    val romajiText: String? = null,
    /** 罗马音的字级时间：和原文同一套时间戳，用于逐字扫描。 */
    val romajiCells: List<LyricCell> = emptyList()
)

/**
 * 从完整时间轴里挑出「这一刻要显示的内容」。
 *
 * 单独抽出来是因为这段是**显示错位的常见来源**，必须能被探针直接调用验证：
 * 双语歌词如果在解析阶段没把「原文 + 译文」配成一对，两条记录会有相同的 `startMs`，
 * 而 [indexOfLine] 取的是「最后一个 `startMs <= 当前位置`」——正好取到后一条（译文），
 * 于是主行显示译文、第二行显示下一句原文，整体错位一行。
 *
 * 换句话说：[pick] 本身是对的，它依赖 [LyricLine] 的时间轴是「一行一次」的。
 * 前提由 `LrcParser` 的双语配对保证。
 */
object LyricLineSelector {

    /** 最后一个 `startMs <= positionMs` 的行；位置早于首行时返回 0。 */
    fun indexOfLine(lines: List<LyricLine>, positionMs: Long): Int {
        var low = 0
        var high = lines.size - 1
        var answer = 0
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (lines[mid].startMs <= positionMs) {
                answer = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return answer
    }

    /** 下一句可显示的内容，跳过空行——LRC 里常用空行标间奏。 */
    fun nextLineText(lines: List<LyricLine>, index: Int): String? {
        for (i in index + 1 until lines.size) {
            val text = lines[i].text
            if (text.isNotBlank()) {
                return text
            }
        }
        return null
    }

    /**
     * 组装这一帧的歌词内容；返回 null 表示「什么都不显示」。
     *
     * 第二行按 [SecondLineMode] 取内容，并且要把「类型」一起带回给绘制端——
     * 原版对译文、下一句、占位符用了三档不同的透明度（见 [SecondLineKind]）。
     *
     * 罗马音（[RomajiMode]）**不占第二行**：它单独放在主行上方，和原文共用同一套
     * 字级时间，所以能跟着逐字扫描。汉字读音插件拿不到，[RomajiMode.AUTO] 只转整行假名。
     *
     * @param trackHasTranslation 整首是否有翻译。生产路径由 `LyricsStore` 在解析时
     *     算好传进来，避免每帧把整首歌词扫一遍；默认值只为探针/单元测试保留。
     */
    @JvmOverloads
    fun pick(
        lines: List<LyricLine>,
        positionMs: Long,
        mode: SecondLineMode,
        trackHasTranslation: Boolean = lines.any { !it.translation.isNullOrBlank() },
        romajiMode: RomajiMode = RomajiMode.OFF
    ): LyricSelection? {
        if (lines.isEmpty()) {
            return null
        }

        val index = indexOfLine(lines, positionMs)
        val line = lines[index]
        if (line.text.isBlank()) {
            return null
        }

        val translation = line.translation?.takeIf { it.isNotBlank() }
        // 原版只有「整首歌词里有翻译」时才进入翻译模式：
        // `MainWindow.xaml.cs`: translationMode = ShowLyricTranslation && HasTrackTranslation

        val secondText: String?
        val secondKind: SecondLineKind
        when (mode) {
            SecondLineMode.NONE -> {
                secondText = null
                secondKind = SecondLineKind.NEXT
            }

            SecondLineMode.TRANSLATION -> {
                // 翻译模式下原版**只取本句翻译，不回落成下一句**
                // （app.js: visibleSecondary = 翻译模式 ? currentTranslation : next）。
                // 本句没有翻译时渲染成 `…` 占位，透明度 0.70 × 0.55。
                secondText = translation ?: ELLIPSIS.takeIf { trackHasTranslation }
                secondKind = if (translation != null) {
                    SecondLineKind.TRANSLATION
                } else {
                    SecondLineKind.PLACEHOLDER
                }
            }

            SecondLineMode.NEXT -> {
                secondText = nextLineText(lines, index)
                secondKind = SecondLineKind.NEXT
            }

            SecondLineMode.AUTO -> when {
                // 本句有翻译 → 显示译文
                translation != null -> {
                    secondText = translation
                    secondKind = SecondLineKind.TRANSLATION
                }

                // 整首有翻译但本句没有（LRC 里通常写作 `[mm:ss.xx]//`）→ 原版显示 `…` 占位。
                // 不回落成下一句，否则第二行会在「译文」和「下一句」之间来回跳。
                trackHasTranslation -> {
                    secondText = ELLIPSIS
                    secondKind = SecondLineKind.PLACEHOLDER
                }

                // 整首都没有翻译 → 等价于原版的 SINGLE 布局，第二行就是下一句
                // （`.next-line { color: var(--secondary) 0.60; opacity: 0.72 }`）
                else -> {
                    secondText = nextLineText(lines, index)
                    secondKind = SecondLineKind.NEXT
                }
            }
        }

        val romaji = romajiFor(line, romajiMode, trackIsJapanese(lines))
        return LyricSelection(
            index = index,
            mainText = line.text,
            secondText = secondText,
            secondKind = secondKind,
            romajiText = romaji?.first,
            romajiCells = romaji?.second ?: emptyList()
        )
    }

    /**
     * 这一行要不要转罗马音。
     *
     * [RomajiMode.AUTO] 只转**整行假名**（汉字读音拿不到，半转写会输出中英混排）；
     * [RomajiMode.ON] 对混排也转——汉字原样保留，用户自己接受这个折中。
     *
     * @return 罗马音整行文本 + 按原字级时间切好的罗马音单元
     */
    // ── 整曲语言判定 ───────────────────────────────────────────────
    //
    // 内置读音表是日语的：中文歌词（没有假名）里「我、心、天」这类同形汉字
    // 会被读成日语音，必须按整首歌区分。规则：全曲**任何一行含假名**才认为
    // 是日语歌；纯中文歌整首不启用读音表（恢复旧行为）。
    private var cachedLinesRef: List<LyricLine>? = null
    private var cachedTrackJapanese = false

    private fun trackIsJapanese(lines: List<LyricLine>): Boolean {
        if (cachedLinesRef === lines) return cachedTrackJapanese
        val japanese = lines.any { Romaji.hasKana(it.text) }
        cachedLinesRef = lines
        cachedTrackJapanese = japanese
        return japanese
    }

    // ── 行级注音缓存 ────────────────────────────────────────────────
    //
    // pick() 是逐帧调用的，而注音要转写每个字级单元——每帧重算等于白白分配
    // 一堆字符串。同一行的对象在时间轴里是稳定的，所以直接按引用缓存。
    private var cachedLine: LyricLine? = null
    private var cachedMode: RomajiMode = RomajiMode.OFF
    private var cachedAllowDictionary = false
    private var cachedValue: Pair<String, List<LyricCell>>? = null

    private fun romajiFor(
        line: LyricLine,
        mode: RomajiMode,
        allowDictionary: Boolean
    ): Pair<String, List<LyricCell>>? {
        if (mode == RomajiMode.OFF) return null
        if (cachedLine === line && cachedMode == mode &&
            cachedAllowDictionary == allowDictionary
        ) {
            return cachedValue
        }
        val value = computeRomaji(line, mode, allowDictionary)
        cachedLine = line
        cachedMode = mode
        cachedAllowDictionary = allowDictionary
        cachedValue = value
        return value
    }

    private fun computeRomaji(
        line: LyricLine,
        mode: RomajiMode,
        allowDictionary: Boolean
    ): Pair<String, List<LyricCell>>? {
        // 有用户词典时，汉字也能注音：先用词典把查得到的词换成读音，再转罗马音
        // 注音来源优先级：歌词自带 ruby（TTML，最准）> 内置读音表（汉字词查假名）> 假名直转。
        // 内置读音表由 JMdict 生成，查不到的生僻字留空，不会硬凑。
        val hasRuby = line.cells.any { !it.ruby.isNullOrBlank() }
        // 读音表是日语数据：纯中文（整曲无假名）不许用，否则「我、心、天」会被注成日语音
        val dictionaryReady = allowDictionary && ReadingDictionary.isAvailable()
        if (!Romaji.hasKana(line.text) && !hasRuby && !dictionaryReady) return null
        val annotations = if (dictionaryReady) ReadingDictionary.perCharAnnotations(line.text) else null
        val annotated = when {
            hasRuby -> line.cells.joinToString("") { cell ->
                cell.ruby?.takeIf { it.isNotBlank() } ?: cell.text
            }
            annotations != null -> buildString(line.text.length * 2) {
                for (i in line.text.indices) {
                    append(annotations.getOrNull(i) ?: line.text[i].toString())
                }
            }
            else -> line.text
        }
        val text = Romaji.convertCached(annotated).trim()
        if (text.isEmpty()) return null
        // 注音是**按字对齐**的：保留与原文 cells 一一对应的关系（长度相同）。
        // 字级单元可能把一个汉字词拆开（如 所 為），这里按整行逐字注音表摊到单元上。
        val cells = ArrayList<LyricCell>(line.cells.size)
        var cursor = 0
        for (cell in line.cells) {
            val found = line.text.indexOf(cell.text, cursor)
            val index = if (found < 0) cursor else found
            val romaji = when {
                !cell.ruby.isNullOrBlank() -> Romaji.convertCached(cell.ruby)
                Romaji.isKanaOnly(cell.text) -> Romaji.convertCached(cell.text)
                annotations != null && cell.text.isNotEmpty() -> {
                    val end = (index + cell.text.length).coerceAtMost(annotations.size)
                    var covered = index < end
                    val sb = StringBuilder()
                    for (j in index until end) {
                        val a = annotations.getOrNull(j)
                        if (a == null) {
                            covered = false
                            break
                        }
                        sb.append(a)
                    }
                    if (covered && sb.isNotEmpty()) Romaji.convertCached(sb.toString()) else ""
                }
                else -> ""
            }
            cells.add(cell.copy(text = romaji))
            if (found >= 0) cursor = index + cell.text.length
        }
        return text to cells
    }

    /** 原版 `resolveTranslationDisplay()` 在译文为空时用的占位符。 */
    private const val ELLIPSIS = "…"
}
