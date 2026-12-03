package io.github.hiki.spwtaskbarlyricsenhanced.render

/**
 * 长音判定（独立设计，MIT）：不同文字体系的「一个字唱多久」差异很大，
 * 用语种阈值分开判——
 *
 * · 表意/音节文字（汉字 / 假名 / 谚文）：单个字符 + ≥ 1s 即视为长音
 *   （这类文字一字一音节，拖长音就是单字长时值）；
 * · 字母 / 数字：≥ 1.2s（英文拖音常落在元音上，辅音长持罕见，阈值略高）；
 * · 空白 / 标点：永不——它们只是排版，不是唱出来的。
 *
 * 多字符单元（真实逐字时间切出的词）整词都是字母/表意文字才参与判定。
 */
internal object LongToneRules {

    private const val HAN_MIN_MS = 1_000L
    private const val LETTER_MIN_MS = 1_200L

    fun isLongTone(text: String, durationMs: Long): Boolean {
        if (text.isEmpty() || durationMs <= 0) return false
        val count = text.codePointCount(0, text.length)
        if (count == 0) return false
        val first = text.codePointAt(0)
        if (!Character.isLetterOrDigit(first)) return false

        if (count == 1) {
            return when (Character.UnicodeScript.of(first)) {
                Character.UnicodeScript.HAN,
                Character.UnicodeScript.HIRAGANA,
                Character.UnicodeScript.KATAKANA,
                Character.UnicodeScript.HANGUL -> durationMs >= HAN_MIN_MS
                else -> durationMs >= LETTER_MIN_MS
            }
        }
        // 多字符单元：全部是文字（无标点空白）才认，走字母阈值
        if (!text.codePoints().allMatch { Character.isLetterOrDigit(it) }) return false
        return durationMs >= LETTER_MIN_MS
    }
}