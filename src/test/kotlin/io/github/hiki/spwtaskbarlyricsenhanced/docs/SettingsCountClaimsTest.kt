package io.github.hiki.spwtaskbarlyricsenhanced.docs

import io.github.hiki.spwtaskbarlyricsenhanced.config.MiniJson
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 设置数量声明必须和设置页 schema 一致（防止文档漂移）。
 */
class SettingsCountClaimsTest {

    @Test
    fun `README settings count matches schema`() {
        val readme = File("README.md").readText(Charsets.UTF_8)
        val m = Regex("""\*\*(\d+) 项设置\*\*（(\d+) 组 / (\d+) 个控件）""").find(readme)
        assertTrue(m != null, "README 里应有设置数量声明")

        val raw = javaClass.getResourceAsStream("/preference_config.json")!!
            .use { it.readBytes().toString(Charsets.UTF_8) }
        val root = MiniJson.parse(raw) as Map<*, *>
        val groups = root["configs"] as List<*>
        var keys = LinkedHashSet<String>()
        var controls = 0
        for (g in groups) {
            val prefs = (g as Map<*, *>)["preferences"] as List<*>
            controls += prefs.size
            for (p in prefs) {
                val k = (p as Map<*, *>)["key"]?.toString()
                if (k != null) keys.add(k)
            }
        }
        assertEquals(keys.size.toString(), m!!.groupValues[1], "设置项数量声明不一致")
        assertEquals(groups.size.toString(), m.groupValues[2], "分组数量声明不一致")
        assertEquals(controls.toString(), m.groupValues[3], "控件数量声明不一致")
    }
}
