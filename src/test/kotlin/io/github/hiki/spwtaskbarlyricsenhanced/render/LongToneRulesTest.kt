package io.github.hiki.spwtaskbarlyricsenhanced.render

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 长音语种规则回归测试。 */
class LongToneRulesTest {

    @Test
    fun hanSingleCharThreshold() {
        assertTrue(LongToneRules.isLongTone("啊", 1_200L))
        assertFalse(LongToneRules.isLongTone("啊", 800L))
    }

    @Test
    fun lettersNeedLonger() {
        assertTrue(LongToneRules.isLongTone("a", 1_300L))
        assertFalse(LongToneRules.isLongTone("a", 1_000L))
    }

    @Test
    fun punctuationNeverLongTone() {
        assertFalse(LongToneRules.isLongTone("，", 5_000L))
        assertFalse(LongToneRules.isLongTone(" ", 5_000L))
        assertFalse(LongToneRules.isLongTone("", 5_000L))
    }

    @Test
    fun multiCharWordCell() {
        assertTrue(LongToneRules.isLongTone("hello", 1_500L))
        assertFalse(LongToneRules.isLongTone("hello!", 1_500L))
        assertFalse(LongToneRules.isLongTone("你好", 800L))
    }
}