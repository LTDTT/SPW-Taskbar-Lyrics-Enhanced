package io.github.hiki.spwtaskbarlyricsenhanced.render

import io.github.hiki.spwtaskbarlyricsenhanced.lyrics.LyricCell
import java.text.Normalizer

/**
 * 显示文本规范化：把 MiSans VF 缺字形、但有视觉等价字符的日文标点 / 半角假名换掉。
 *
 * 背景：缺字回退是**整行**回退（一行里只要有一个 MiSans 没有的字符，整行都会用系统字体）。
 * 内置 MiSans VF 对日语覆盖其实很好（平假名 / 片假名 / 常用汉字全有），但缺
 * `・`(U+30FB)、`〜`(U+301C)、半角假名（U+FF61–FF9F）等；这些恰好常出现在日文歌词里。
 * 直接换成语义等价、MiSans 支持的字符，整行就能继续用 MiSans，而不是切到系统字体。
 *
 * 只做**显示层**替换（不改宿主歌词数据 / 不写回配置）；逐字时间单元同步替换，
 * 保证字级扫描仍能对上行内位置。
 */
internal object DisplayText {

    /** 半角假名/半角标点出现时先做 NFKC（ｶﾞ→ガ、ｰ→ー、｡→。 等）。 */
    private fun hasHalfwidth(text: String): Boolean =
        text.any { it.code in 0xFF61..0xFF9F }

    fun normalize(text: String): String {
        if (text.isEmpty()) return text
        var s = if (hasHalfwidth(text)) {
            Normalizer.normalize(text, Normalizer.Form.NFKC)
        } else {
            text
        }
        // ・ → •（MiSans 有 •，且同为全角宽 20px）
        if (s.indexOf('\u30FB') >= 0) s = s.replace('\u30FB', '\u2022')
        // 〜 → ～（MiSans 有 ～，同为全角宽）
        if (s.indexOf('\u301C') >= 0) s = s.replace('\u301C', '\uFF5E')
        return s
    }

    private fun normalizeCell(cell: LyricCell): LyricCell {
        val t = normalize(cell.text)
        return if (t == cell.text) cell else cell.copy(text = t)
    }

    /**
     * 这一帧实际要用的文本：只有内置 MiSans 才做显示层规范化。
     *
     * 用户自定义的系统字体（如 Yu Gothic / 思源黑体）本来就有 `・` `〜` 和半角假名，
     * 不能把用户的文字换掉；规范化只针对「内置字体缺字」这个场景。
     */
    fun frameForPaint(s: RenderSettings, f: LyricsFrame): LyricsFrame =
        if (EmbeddedFont.isEmbedded(s.fontFamily)) normalizeFrame(f) else f

    /** 规范化一帧里所有用于显示的文本；未变化时返回原对象（避免每帧分配）。 */
    fun normalizeFrame(f: LyricsFrame): LyricsFrame {
        val main = normalize(f.mainText)
        val second = f.secondText?.let { normalize(it) }
        val romaji = f.romajiText?.let { normalize(it) }
        val changedCells = f.cells.any { normalize(it.text) != it.text }
        val changedRomajiCells = f.romajiCells.any { normalize(it.text) != it.text }
        if (main == f.mainText && second == f.secondText && romaji == f.romajiText &&
            !changedCells && !changedRomajiCells
        ) {
            return f
        }
        return f.copy(
            mainText = main,
            secondText = second,
            cells = if (changedCells) f.cells.map(::normalizeCell) else f.cells,
            romajiText = romaji,
            romajiCells = if (changedRomajiCells) f.romajiCells.map(::normalizeCell) else f.romajiCells
        )
    }
}
