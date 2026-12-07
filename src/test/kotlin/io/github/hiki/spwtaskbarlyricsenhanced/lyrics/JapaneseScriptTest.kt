package io.github.hiki.spwtaskbarlyricsenhanced.lyrics

import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 日文汉字字符集：用来逐行区分中文/日文。
 */
class JapaneseScriptTest {

    @BeforeTest
    fun setUp() = JapaneseScript.resetForTest()

    @AfterTest
    fun tearDown() = JapaneseScript.resetForTest()

    @Test
    fun `packaged charset loads`() {
        assertTrue(JapaneseScript.size > 12_000, "字符集大小异常：${JapaneseScript.size}")
    }

    @Test
    fun `japanese kanji are recognized`() {
        for (ch in "東京空青我心跳愛見時") {
            assertTrue(JapaneseScript.isJapaneseKanji(ch), "「$ch」应属于日文汉字集")
        }
    }

    @Test
    fun `simplified-only characters are rejected`() {
        // 简化字：日文不使用这些字形
        for (ch in "们这说吗谁对开关爱见") {
            assertFalse(JapaneseScript.isJapaneseKanji(ch), "「$ch」是中文专用字")
        }
    }

    @Test
    fun `some traditional forms are also in kanjidic`() {
        // KANJIDIC2 收录了不少繁体/异体字形（們、這、嗎…），所以繁体中文不能只靠字符集判断，
        // 还要看「这行能不能被日文词典读出读音」——见 RomajiLanguageGateTest
        assertTrue(JapaneseScript.isJapaneseKanji('們'))
        assertFalse(JapaneseScript.isJapaneseKanji('說'))
    }

    @Test
    fun `hasNonJapaneseHan finds simplified chinese lines`() {
        assertTrue(JapaneseScript.hasNonJapaneseHan("我们的爱"))
        assertTrue(JapaneseScript.hasNonJapaneseHan("这正是"))
        assertFalse(JapaneseScript.hasNonJapaneseHan("我的心"))
        assertFalse(JapaneseScript.hasNonJapaneseHan("この空"))
    }

    @Test
    fun `test injection overrides the resource`() {
        JapaneseScript.attachForTest(setOf('空', '東'))
        assertTrue(JapaneseScript.isJapaneseKanji('空'))
        assertFalse(JapaneseScript.isJapaneseKanji('京'))
    }
}
