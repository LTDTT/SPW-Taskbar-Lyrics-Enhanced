package io.github.hiki.spwtaskbarlyricsenhanced

import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 语言解析、系统语言判定与三语字符串表的完整性。
 */
class I18nTest {

    @Test
    fun parsesLanguageValues() {
        assertEquals(AppLanguage.ZH_CN, AppLanguage.of("zh-cn"))
        assertEquals(AppLanguage.ZH_CN, AppLanguage.of("zh_CN"))
        assertEquals(AppLanguage.ZH_TW, AppLanguage.of("zh-tw"))
        assertEquals(AppLanguage.ZH_TW, AppLanguage.of("zh-HK"))
        assertEquals(AppLanguage.ZH_TW, AppLanguage.of("zh-Hant"))
        assertEquals(AppLanguage.EN, AppLanguage.of("en"))
        assertEquals(AppLanguage.EN, AppLanguage.of("en-US"))
        assertEquals(AppLanguage.SYSTEM, AppLanguage.of("system"))
        assertEquals(AppLanguage.SYSTEM, AppLanguage.of("garbage"))
        assertEquals(AppLanguage.SYSTEM, AppLanguage.of(null))
    }

    @Test
    fun detectsSystemLanguage() {
        assertEquals(AppLanguage.ZH_TW, AppLanguage.of(Locale.TAIWAN))
        assertEquals(AppLanguage.ZH_TW, AppLanguage.of(Locale("zh", "HK")))
        assertEquals(AppLanguage.ZH_TW, AppLanguage.of(Locale("zh", "MO")))
        assertEquals(AppLanguage.ZH_CN, AppLanguage.of(Locale.CHINA))
        assertEquals(AppLanguage.ZH_CN, AppLanguage.of(Locale("zh")))
        assertEquals(AppLanguage.EN, AppLanguage.of(Locale.US))
        assertEquals(AppLanguage.EN, AppLanguage.of(Locale("fr", "FR")))
    }

    @Test
    fun tableIsComplete() {
        for (s in Str.entries) {
            assertTrue(s.zhCN.isNotBlank(), "${s.name} zhCN 缺失")
            assertTrue(s.zhTW.isNotBlank(), "${s.name} zhTW 缺失")
            assertTrue(s.en.isNotBlank(), "${s.name} en 缺失")
        }
    }

    @Test
    fun traditionalDiffersFromSimplifiedOnKeyStrings() {
        // 防繁体条目直接复制简体了事
        for (s in listOf(
            Str.NO_LYRICS_HINT, Str.STARTED, Str.STATUS_NOT_STARTED,
            Str.PANE_PRIMARY, Str.MODE_EMBED, Str.RESET_DONE
        )) {
            assertTrue(s.zhCN != s.zhTW, "${s.name} 繁体与简体完全相同")
        }
    }

    @Test
    fun placeholdersReplaceByPosition() {
        I18n.language = AppLanguage.EN
        assertEquals("Display 2: ", I18n.t(Str.PANE_SECONDARY, 2))
        I18n.language = AppLanguage.ZH_TW
        assertEquals("副顯示器3：", I18n.t(Str.PANE_SECONDARY, 3))
        I18n.language = AppLanguage.ZH_CN
        assertEquals("副屏1：", I18n.t(Str.PANE_SECONDARY, 1))
        I18n.language = AppLanguage.SYSTEM
    }

    @Test
    fun languageEnumRoundTrip() {
        for (lang in AppLanguage.entries) {
            if (lang == AppLanguage.SYSTEM) continue
            assertEquals(lang, AppLanguage.of(lang.value))
        }
    }
}