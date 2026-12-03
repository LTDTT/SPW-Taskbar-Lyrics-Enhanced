package io.github.hiki.spwtaskbarlyricsenhanced.config

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * 配置界面（`preference_config.json`）与代码之间的**契约测试**。
 *
 * 这类漂移以前只能靠人工发现，而且都真实发生过：
 * - `viz.bars` 是滑块，却没进 `PluginSettings.NUMERIC_KEYS` → 滑块浮点长期留在盘上，
 *   界面显示 `4.7` 这种小数；
 * - `viz.bars` 的手动输入框漏了 `default_value` → 输入框初始值是空的；
 * - 键写进了错误的分组文件（`typography.adaptiveWordTiming` 曾被放进 general 的重置表）。
 *
 * 这里用正则逐条解析 JSON（宿主 schema 是固定格式，且对象是扁平的），
 * 断言：类型合法、键唯一、滑块已登记且范围一致、输入框有默认值、键前缀与所在文件一致。
 */
class PreferenceConfigContractTest {

    private val file = File("src/main/resources/preference_config.json")
    private val text: String by lazy { file.readText() }

    private class Pref(
        val pos: Int,
        val type: String,
        val key: String?,
        val min: Int?,
        val max: Int?,
        val default: String?,
        val inputType: String?
    )

    /** 每个偏好对象从它的 `"type":` 开始，到下一个 `"type":` 之前结束（对象是扁平的）。 */
    private fun prefs(): List<Pref> {
        val out = ArrayList<Pref>()
        var idx = text.indexOf("\"type\":")
        while (idx >= 0) {
            val next = text.indexOf("\"type\":", idx + 1)
            val end = if (next < 0) text.length else next
            val chunk = text.substring(idx, end)
            fun field(name: String): String? =
                Regex("""(?m)"$name":\s*"([^"]*)"""").find(chunk)?.groupValues?.get(1)
            fun number(name: String): Int? =
                Regex("""(?m)"$name":\s*(-?\d+)""").find(chunk)?.groupValues?.get(1)?.toIntOrNull()

            /** 默认值可能是字符串（`"center"`）也可能是数字（`0`）——两种都要读。 */
            fun defaultOf(name: String): String? {
                val m = Regex("""(?m)"$name":\s*(?:"([^"]*)"|(-?\d+(?:\.\d+)?))""")
                    .find(chunk) ?: return null
                return m.groupValues[1].ifEmpty { m.groupValues[2] }
            }

            val type = field("type") ?: ""
            out.add(
                Pref(
                    pos = idx,
                    type = type,
                    key = field("key"),
                    min = number("min"),
                    max = number("max"),
                    default = defaultOf("default_value"),
                    inputType = field("input_type")
                )
            )
            idx = next
        }
        return out
    }

    /** `(文件起点, 组名)`：键的前缀必须与所属文件一致。 */
    private fun groupMarkers(): List<Pair<Int, String>> =
        Regex(""""config":\s*"([a-z]+)\.json"""").findAll(text)
            .map { it.range.first to it.groupValues[1] }
            .toList()

    @Test
    fun `json is parseable and has all supported control types`() {
        val all = prefs()
        assertTrue(all.isNotEmpty(), "没解析出任何偏好项，说明 JSON 结构变了，测试需要同步更新")
        val types = all.map { it.type }.toSet()
        assertTrue(
            types.all { it in setOf("switch", "list", "seekbar", "edittext", "button") },
            "出现了未支持/未处理的控件类型：$types"
        )
        assertTrue("seekbar" in types && "edittext" in types, "滑块与输入框都应存在")
    }

    @Test
    fun `every non-button preference has a unique key`() {
        val seen = HashSet<String>()
        for (p in prefs().filter { it.type != "button" }) {
            val key = p.key
            assertNotNull(key, "${p.type} 缺少 key")
            assertTrue(seen.add("${p.type}|$key"), "重复的控件：${p.type} / $key")
        }
    }

    @Test
    fun `every seekbar is registered as a numeric key with matching range`() {
        val numeric = PluginSettings.NUMERIC_KEYS.toMap()
        for (p in prefs().filter { it.type == "seekbar" }) {
            val key = p.key!!
            val range = numeric[key]
            assertNotNull(
                range, "滑块 `$key` 没有登记进 NUMERIC_KEYS：它的浮点值不会被吸附成整数"
            )
            assertEquals(range.first, p.min, "`$key` 的 min 与代码范围不一致")
            assertEquals(range.last, p.max, "`$key` 的 max 与代码范围不一致")
            val def = p.default?.toIntOrNull()
            assertNotNull(def, "滑块 `$key` 的 default_value 不是整数：${p.default}")
            assertTrue(
                def in range,
                "`$key` 的默认值 $def 不在范围 $range 内"
            )
        }
    }

    @Test
    fun `every numeric key registered in code has a seekbar`() {
        val seekbars = prefs().filter { it.type == "seekbar" }.mapNotNull { it.key }.toSet()
        val missing = PluginSettings.NUMERIC_KEYS.map { it.first }.filter { it !in seekbars }
        assertEquals(emptyList(), missing, "这些键在代码里要求吸附，但界面上没有对应的滑块：$missing")
    }

    @Test
    fun `every edittext has a default value and int fields look numeric`() {
        for (p in prefs().filter { it.type == "edittext" }) {
            val key = p.key!!
            assertNotNull(p.default, "输入框 `$key` 缺少 default_value（界面初始会是空的）")
            if (p.inputType == "int") {
                assertNotNull(
                    p.default!!.toIntOrNull(),
                    "整数输入框 `$key` 的默认值不是整数：${p.default}"
                )
            }
        }
    }

    @Test
    fun `key prefix matches its config file group`() {
        val markers = groupMarkers()
        assertTrue(markers.size >= 7, "分组数量异常（${markers.size}），检查 JSON 结构")
        for (p in prefs()) {
            val key = p.key ?: continue
            val prefix = key.substringBefore('.')
            val group = markers.lastOrNull { it.first < p.pos }?.second
            assertEquals(
                group, prefix,
                "键 `$key` 写在了 `$group.json` 里：前缀与文件不一致"
            )
        }
    }
}
