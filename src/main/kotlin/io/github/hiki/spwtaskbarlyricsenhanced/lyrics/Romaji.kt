package io.github.hiki.spwtaskbarlyricsenhanced.lyrics

/**
 * 假名 → 罗马音（Hepburn 式转写）。
 *
 * ## 先说清楚它做不到什么
 *
 * 这个转换器**只处理假名**。汉字它读不出来——那是歌词库/词典的活。
 * 宿主 SPW 1.20.0 EA 能显示汉字歌词的罗马音，是因为它自带读音数据；
 * 它没有把罗马音交给插件（`LyricsLine` 只有 `pureMainText` / `pureSubText`），
 * 所以插件侧只能做到「假名能转，汉字原样保留」。
 *
 * 用途限定两种场景：
 * - 整行都是假名（片假名歌词、拟声词、副歌的「ららら」）——转写结果可直接显示；
 * - 假名 + 汉字混排时假名部分能转，调用方用 [isKanaOnly] 判断要不要显示。
 *
 * ## 规则
 *
 * - 平假名/片假名同一张表（片假名先折算成平假名）；
 * - 拗音（きゃ/しゅ/ちょ…）与常见外来音（ファ/ティ/ジェ…）走二字表；
 * - 小っ/ッ 双写后一个辅音；ー 延续前一个元音；ん 在元音/や行前写 `n'`；
 * - 汉字、标点、拉丁字母原样保留。
 *
 * ⚠️ 表必须**逐字显式列出**：五十音的浊音行不是连续码位（か が き ぎ…），
 * 用「基准码位 + 偏移」生成会互相覆盖（曾经把 ち 覆盖成 ji、っ 覆盖成 de）。
 */
object Romaji {

    /** 平假名与罗马音一一对应（顺序必须一致）。 */
    private const val KANA =
        "あいうえお" +
            "かきくけこ" + "がぎぐげご" +
            "さしすせそ" + "ざじずぜぞ" +
            "たちつてと" + "だぢづでど" +
            "なにぬねの" +
            "はひふへほ" + "ばびぶべぼ" + "ぱぴぷぺぽ" +
            "まみむめも" +
            "やゆよ" +
            "らりるれろ" +
            "わゐゑを" +
            "んゔゎ" +
            "ぁぃぅぇぉゃゅょっ"

    private val ROMAJI = listOf(
        "a", "i", "u", "e", "o",
        "ka", "ki", "ku", "ke", "ko", "ga", "gi", "gu", "ge", "go",
        "sa", "shi", "su", "se", "so", "za", "ji", "zu", "ze", "zo",
        "ta", "chi", "tsu", "te", "to", "da", "ji", "zu", "de", "do",
        "na", "ni", "nu", "ne", "no",
        "ha", "hi", "fu", "he", "ho", "ba", "bi", "bu", "be", "bo",
        "pa", "pi", "pu", "pe", "po",
        "ma", "mi", "mu", "me", "mo",
        "ya", "yu", "yo",
        "ra", "ri", "ru", "re", "ro",
        "wa", "i", "e", "o",
        "n", "vu", "wa",
        "a", "i", "u", "e", "o", "ya", "yu", "yo", ""
    )

    private val SINGLE: Map<Char, String> = buildMap {
        require(KANA.length == ROMAJI.size) { "假名表与罗马音表长度不一致" }
        KANA.forEachIndexed { i, ch -> put(ch, ROMAJI[i]) }
    }

    /** 二字组合（拗音、外来音），键已折算成平假名。 */
    private val DIGRAPHS: Map<String, String> = buildMap {
        val ya = listOf("ゃ", "ゅ", "ょ")
        fun add(head: String, sounds: List<String>) {
            ya.forEachIndexed { i, t -> put(head + t, sounds[i]) }
        }
        add("き", listOf("kya", "kyu", "kyo"))
        add("ぎ", listOf("gya", "gyu", "gyo"))
        add("し", listOf("sha", "shu", "sho"))
        add("じ", listOf("ja", "ju", "jo"))
        add("ち", listOf("cha", "chu", "cho"))
        add("ぢ", listOf("ja", "ju", "jo"))
        add("に", listOf("nya", "nyu", "nyo"))
        add("ひ", listOf("hya", "hyu", "hyo"))
        add("び", listOf("bya", "byu", "byo"))
        add("ぴ", listOf("pya", "pyu", "pyo"))
        add("み", listOf("mya", "myu", "myo"))
        add("り", listOf("rya", "ryu", "ryo"))

        put("ふぁ", "fa"); put("ふぃ", "fi"); put("ふぇ", "fe"); put("ふぉ", "fo")
        put("うぃ", "wi"); put("うぇ", "we"); put("うぉ", "wo")
        put("ゔぁ", "va"); put("ゔぃ", "vi"); put("ゔぇ", "ve"); put("ゔぉ", "vo")
        put("てぃ", "ti"); put("でぃ", "di"); put("でゅ", "dyu")
        put("とぅ", "tu"); put("どぅ", "du")
        put("つぁ", "tsa"); put("つぃ", "tsi"); put("つぇ", "tse"); put("つぉ", "tso")
        put("しぇ", "she"); put("じぇ", "je"); put("ちぇ", "che")
        put("すぃ", "si"); put("ずぃ", "zi")
        put("いぇ", "ye")
    }

    private const val VOWELS = "aiueo"
    private const val Y_ROW = "やゆよ"
    private const val SMALL_VOWELS = "ぁぃぅぇぉ"
    private const val PUNCTUATION = "、。，．！？!?…・「」『』（）()〜~ー"

    /**
     * 转写一段文本。汉字、标点、拉丁字母原样保留。
     *
     * @param spaced 每次转写单元之间加空格（宿主那种「kono sora no」观感）。
     *   默认关闭：任务栏空间紧张，紧凑写法更容易塞进一行。
     */
    @JvmOverloads
    fun convert(text: String, spaced: Boolean = false): String {
        if (text.isEmpty()) return ""
        val sb = StringBuilder(text.length * 2)
        var i = 0
        var lastVowel: Char? = null

        while (i < text.length) {
            val raw = text[i]
            val ch = toHiragana(raw)

            // 小っ：双写后一个音节的辅音
            if (ch == 'っ') {
                val consonant = nextConsonant(text, i + 1)
                if (consonant != null) {
                    sb.append(consonant)
                    if (spaced) sb.append(' ')
                }
                i++
                continue
            }

            // 长音符：延续前一个元音
            if (raw == 'ー') {
                lastVowel?.let { sb.append(it) }
                i++
                continue
            }

            // 二字组合优先
            if (i + 1 < text.length) {
                val pair = ch.toString() + toHiragana(text[i + 1])
                val romaji = DIGRAPHS[pair]
                if (romaji != null) {
                    sb.append(romaji)
                    if (spaced) sb.append(' ')
                    lastVowel = romaji.lastOrNull()?.takeIf { it in VOWELS }
                    i += 2
                    continue
                }
            }

            val single = SINGLE[ch]
            if (single != null) {
                if (ch == 'ん') {
                    val next = if (i + 1 < text.length) toHiragana(text[i + 1]) else null
                    val nextRomaji = next?.let { nc ->
                        val np = if (i + 2 < text.length) nc.toString() + toHiragana(text[i + 2]) else null
                        (np?.let { DIGRAPHS[it] }) ?: SINGLE[nc]
                    }
                    // 后接元音或 y 时写 n'，否则写 n
                    val nextFirst = nextRomaji?.firstOrNull()
                    val needsApostrophe = nextFirst != null &&
                        (nextFirst in VOWELS || nextFirst == 'y')
                    sb.append(if (needsApostrophe) "n'" else "n")
                    if (spaced) sb.append(' ')
                    lastVowel = null
                } else {
                    sb.append(single)
                    if (spaced && single.isNotEmpty()) sb.append(' ')
                    lastVowel = single.lastOrNull()?.takeIf { it in VOWELS }
                }
                i++
                continue
            }

            // 非假名：常见日文标点转成 ASCII，其余原样保留
            sb.append(PUNCT_MAP[raw] ?: raw)
            lastVowel = null
            i++
        }
        return sb.toString().trim().replace(Regex("""\s{2,}"""), " ")
    }

    /** 片假名折算成平假名；之外的原样返回。 */
    private fun toHiragana(ch: Char): Char = when (ch) {
        in 'ァ'..'ヶ' -> (ch.code - 0x60).toChar()
        else -> ch
    }

    /** 下一个音节的辅音首字母（用于 っ）。 */
    private fun nextConsonant(text: String, from: Int): Char? {
        if (from >= text.length) return null
        val ch = toHiragana(text[from])
        if (ch == 'っ') return null
        val pair = if (from + 1 < text.length) ch.toString() + toHiragana(text[from + 1]) else null
        val romaji = (pair?.let { DIGRAPHS[it] }) ?: SINGLE[ch] ?: return null
        // 「ち」「ちゃ」写作 ch，但促音双写的是 t（まっちゃ → matcha）
        if (ch == 'ち' || pair == "ちゃ" || pair == "ちゅ" || pair == "ちょ") return 't'
        if (ch == 'つ' || pair == "つぁ" || pair == "つぃ" || pair == "つぇ" || pair == "つぉ") return 't'
        val first = romaji.firstOrNull() ?: return null
        return if (first in VOWELS || first == 'n') null else first
    }

    /** 最近转写过的文本（渲染每帧都要取，重复转写没有意义）。 */
    private val CACHE = object : LinkedHashMap<String, String>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>): Boolean =
            size > 64
    }

    /** [convert] 的带缓存版本；渲染热路径用这个。 */
    fun convertCached(text: String): String {
        synchronized(CACHE) {
            CACHE[text]?.let { return it }
        }
        val value = convert(text)
        synchronized(CACHE) { CACHE[text] = value }
        return value
    }

    /** 文本里是否含假名。 */
    fun hasKana(text: String): Boolean = text.any { isKana(it) }

    /**
     * 是否适合整行转写：只由假名、拉丁字母、空白与常见标点组成。
     *
     * 汉字行会被判为 false——那正是要避免的「半吊子罗马音」。
     */
    fun isKanaOnly(text: String): Boolean {
        val meaningful = text.filterNot { it.isWhitespace() || it in PUNCTUATION }
        if (meaningful.isEmpty()) return false
        // 必须至少有一个假名：纯拉丁文本（"ABC"）不是罗马音对象
        if (meaningful.none { isKana(it) }) return false
        return meaningful.all { ch ->
            isKana(ch) || (ch.isLetter() && ch.code < 0x2E80)
        }
    }

    /** 罗马音行里的标点换成 ASCII，读起来更顺。 */
    private val PUNCT_MAP: Map<Char, String> = mapOf(
        '、' to ", ", '，' to ", ", '。' to ". ", '．' to ". ",
        '！' to "! ", '？' to "? ", '・' to " ",
        '「' to "\"", '」' to "\"", '『' to "\"", '』' to "\"",
        '（' to " (", '）' to ") ", '〜' to "~"
    )

    private fun isKana(ch: Char): Boolean =
        ch in 'ぁ'..'ゖ' || ch in 'ァ'..'ヶ' || ch == 'ー'
}
