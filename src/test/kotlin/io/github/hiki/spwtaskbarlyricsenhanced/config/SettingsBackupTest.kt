package io.github.hiki.spwtaskbarlyricsenhanced.config

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 设置备份的文本格式与类型转换。
 *
 * 备份是纯文本 `key=value`，导入要按「默认值类型」写回：布尔不能写成字符串、
 * 数字不能写成文本——否则宿主读出来会退回默认值，表现为"导入了但没生效"。
 */
class SettingsBackupTest {

    @Test
    fun `format and parse round trip`() {
        val entries = listOf(
            "general.anchor" to "center",
            "typography.fontFamily" to "Source Han Sans SC",
            "display.widthPercent" to "37",
            "viz.glow" to "true"
        )
        val text = SettingsBackup.format(entries)
        assertTrue(text.startsWith(SettingsBackup.HEADER))
        assertEquals(entries, SettingsBackup.parse(text))
    }

    @Test
    fun `parse ignores comments blank lines and malformed lines`() {
        val text = """
            # 注释
            ${SettingsBackup.HEADER}

            general.anchor=left
            坏行没有等号
            =只有值
            display.widthPercent=37
        """.trimIndent()
        assertEquals(
            listOf("general.anchor" to "left", "display.widthPercent" to "37"),
            SettingsBackup.parse(text)
        )
    }

    @Test
    fun `value with spaces is kept`() {
        val text = SettingsBackup.format(listOf("typography.fontFamily" to "Microsoft YaHei"))
        assertEquals("Microsoft YaHei", SettingsBackup.parse(text).single().second)
    }

    @Test
    fun `converts values by default type`() {
        assertEquals(true, SettingsBackup.convert("true", true))
        assertEquals(false, SettingsBackup.convert("false", true))
        assertEquals(37, SettingsBackup.convert("37", 100))
        assertEquals(3.5, SettingsBackup.convert("3.5", 1.0))
        assertEquals("center", SettingsBackup.convert("center", "left"))
    }

    @Test
    fun `invalid values fall back to the default`() {
        assertEquals(true, SettingsBackup.convert("不是布尔", true))
        assertEquals(100, SettingsBackup.convert("abc", 100))
        assertEquals(1.0, SettingsBackup.convert("x", 1.0))
    }

    @Test
    fun `numeric values are clamped to the registered range`() {
        // translationGap 的范围是 0..300
        assertEquals(300, SettingsBackup.clampNumeric("typography.translationGap", 999))
        assertEquals(0, SettingsBackup.clampNumeric("typography.translationGap", -5))
        assertEquals(120, SettingsBackup.clampNumeric("typography.translationGap", 120))
        // 未登记的键原样返回
        assertEquals(999, SettingsBackup.clampNumeric("unknown.key", 999))
    }

    @Test
    fun `empty text imports nothing`() {
        assertEquals(emptyList(), SettingsBackup.parse(""))
        assertEquals(emptyList(), SettingsBackup.parse("# 只有注释\n"))
    }
}
