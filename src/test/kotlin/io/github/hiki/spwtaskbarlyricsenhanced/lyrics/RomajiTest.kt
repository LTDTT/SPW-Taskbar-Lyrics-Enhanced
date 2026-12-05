package io.github.hiki.spwtaskbarlyricsenhanced.lyrics

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 假名 → 罗马音。
 *
 * 这里的用例都是拿真实歌词的形状写的；汉字行**不应该**被当成可转写对象，
 * 否则会输出「汉字 + 罗马音」的混合体，比不显示更糟。
 */
class RomajiTest {

    private fun r(text: String) = Romaji.convert(text)

    @Test
    fun `basic kana`() {
        // spaced = 每个音节后加空格（宿主那种观感）；默认关闭
        assertEquals("ko no so ra no a o",
            Romaji.convert("このそらのあお", spaced = true))
        assertEquals("konosoranoao", r("このそらのあお"))
    }

    @Test
    fun `katakana is folded to hiragana`() {
        assertEquals("doramachikku", r("ドラマチック"))
        assertEquals("saa", r("さぁ"))
    }

    @Test
    fun `digraphs and small tsu`() {
        assertEquals("kyou", r("きょう"))
        assertEquals("shashin", r("しゃしん"))
        assertEquals("kitte", r("きって"))       // っ 双写 t
        assertEquals("gakkou", r("がっこう"))     // っ 双写 k
        assertEquals("matcha", r("まっちゃ"))     // っ 在拗音前
    }

    @Test
    fun `long vowel mark extends the previous vowel`() {
        assertEquals("koohii", r("コーヒー"))
        assertEquals("meeru", r("メール"))
    }

    @Test
    fun `n before vowel gets an apostrophe`() {
        assertEquals("shin'ichi", r("しんいち"))
        assertEquals("konna", r("こんな"))
        assertEquals("gen'in", r("げんいん"))
    }

    @Test
    fun `kanji is preserved and marked as not kana only`() {
        assertEquals("kono空no青", r("この空の青"), "汉字原样保留")
        assertFalse(Romaji.isKanaOnly("この空の青さも気の所為だ"), "汉字行不能整行转写")
        assertTrue(Romaji.isKanaOnly("ドラマチック"), "纯片假名可以")
        assertTrue(Romaji.isKanaOnly("ららら"), "纯平假名可以")
        assertFalse(Romaji.isKanaOnly("ABC"), "没有假名就不是罗马音对象")
    }

    @Test
    fun `punctuation and latin survive`() {
        assertEquals("saa, ikou!", r("さぁ、いこう！").trim())
        assertEquals("Hello rarara", r("Hello ららら"))
    }

    @Test
    fun `has kana detection`() {
        assertTrue(Romaji.hasKana("あ"))
        assertTrue(Romaji.hasKana("カ"))
        assertFalse(Romaji.hasKana("汉字 and latin"))
    }
}
