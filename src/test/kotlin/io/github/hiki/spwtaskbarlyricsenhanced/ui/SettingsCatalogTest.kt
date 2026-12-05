package io.github.hiki.spwtaskbarlyricsenhanced.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 设置目录解析 + 搜索。
 *
 * 搜索窗的价值在「搜到就能直接改」，所以解析必须拿到：组、键、控件类型、
 * 当前值默认值、list 的选项与选项值。任何一项丢了，窗口就只能看不能改。
 */
class SettingsCatalogTest {

    private val raw = """
        {
          "configs": [
            {
              "title": "通用（位置、歌词来源与工具）",
              "config": "general.json",
              "preferences": [
                {
                  "type": "switch",
                  "key": "general.showNoLyricsHint",
                  "title": "无歌词时显示提示",
                  "summary": "纯音乐显示提示",
                  "default_value": true
                },
                {
                  "type": "button",
                  "title": "显示当前状态",
                  "summary": "提示显示位置",
                  "arrow_type": "none",
                  "on_click": "io.example.Action.show"
                }
              ]
            },
            {
              "title": "排版（字体、字幕与时间）",
              "config": "typography.json",
              "preferences": [
                {
                  "type": "list",
                  "key": "typography.romaji",
                  "title": "风味日语罗马音",
                  "summary": "注音式",
                  "default_value": "off",
                  "entries": ["关闭", "开启"],
                  "entry_values": ["off", "on"]
                },
                {
                  "type": "seekbar",
                  "key": "typography.translationGap",
                  "title": "译文间距（% 字号）",
                  "summary": "0 = 贴着",
                  "default_value": 40,
                  "min": 0,
                  "max": 300
                }
              ]
            }
          ]
        }
    """.trimIndent()

    @Test
    fun `parses groups types keys and defaults`() {
        val entries = SettingsCatalog.parse(raw)
        assertEquals(4, entries.size)

        val hint = entries.first { it.key == "general.showNoLyricsHint" }
        assertEquals("通用（位置、歌词来源与工具）", hint.group)
        assertEquals("switch", hint.type)
        assertEquals("true", hint.default)
        assertTrue(hint.editable)

        val gap = entries.first { it.key == "typography.translationGap" }
        assertEquals("40", gap.default)
        assertEquals(2, entries.count { it.group.startsWith("排版") })
    }

    @Test
    fun `list options keep display names and values aligned`() {
        val romaji = SettingsCatalog.parse(raw).first { it.key == "typography.romaji" }
        assertEquals(listOf("关闭", "开启"), romaji.entries)
        assertEquals(listOf("off", "on"), romaji.entryValues)
        assertEquals("off", romaji.default)
    }

    @Test
    fun `buttons are not editable`() {
        val button = SettingsCatalog.parse(raw).first { it.type == "button" }
        assertTrue(!button.editable, "按钮类设置只能在播放器设置页里点")
    }

    @Test
    fun `search ranks title matches first`() {
        val entries = SettingsCatalog.parse(raw)
        val result = SettingsCatalog.search(entries, "罗马音")
        assertEquals("typography.romaji", result.first().key)
    }

    @Test
    fun `search matches summary and group and blank returns all`() {
        val entries = SettingsCatalog.parse(raw)
        assertEquals(4, SettingsCatalog.search(entries, "").size)
        // 说明里包含「提示」
        assertTrue(SettingsCatalog.search(entries, "提示").any { it.key == "general.showNoLyricsHint" })
        // 组名包含「排版」
        assertTrue(SettingsCatalog.search(entries, "排版").all { it.group.startsWith("排版") })
    }

    @Test
    fun `parses the real packaged catalog`() {
        val text = SettingsCatalog::class.java.getResourceAsStream("/preference_config.json")
            ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
            ?: error("找不到 preference_config.json")
        val entries = SettingsCatalog.parse(text)
        assertTrue(entries.size > 60, "真实配置应有 60 个以上设置项，实际 ${entries.size}")
        // 每个可编辑项都必须有 key，否则没法读写
        assertTrue(entries.filter { it.editable }.all { it.key.contains('.') })
        assertTrue(entries.any { it.key == "typography.romaji" && it.entries.size == 2 })
    }
}
