package io.github.hiki.spwtaskbarlyricsenhanced.config

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 配置版本迁移：删掉已移除功能的旧键，保留当前 schema 与内部键。
 */
class ConfigMigrationTest {

    private val known = setOf(
        "general.anchor",
        "general.configVersion",
        "display.frameRate",
        "cover.size",
        "typography.fontFamily",
        "typography.wrapLongLines", // 故意保留一个「已移除但这里当作已知」的对照
    )

    @Test
    fun `should migrate when version missing or changed`() {
        assertTrue(ConfigMigration.shouldMigrate("", "1.13.0"))
        assertTrue(ConfigMigration.shouldMigrate("1.12.1", "1.13.0"))
        assertTrue(!ConfigMigration.shouldMigrate("1.13.0", "1.13.0"))
        // 拿不到版本号（宿主异常）时不要动用户配置
        assertTrue(!ConfigMigration.shouldMigrate("", "unknown"))
        assertTrue(!ConfigMigration.shouldMigrate("1.13.0", ""))
    }

    @Test
    fun `prunes removed keys and keeps known ones`() {
        val json = """
            {"general":{"anchor":"left","configVersion":"1.13.0","gestureThreshold":69},
             "cover":{"sizeMode":"percent","size":84},
             "typography":{"fontFamily":"MiSans VF","wrapLongLines":true},
             "display":{"frameRate":"120"}}
        """.trimIndent()
        val pruned = ConfigMigration.prune(json, known)
        requireNotNull(pruned) { "应删掉 cover.sizeMode" }

        val root = MiniJson.parse(pruned) as Map<*, *>
        val general = root["general"] as Map<*, *>
        val cover = root["cover"] as Map<*, *>
        val typography = root["typography"] as Map<*, *>
        val display = root["display"] as Map<*, *>

        assertEquals("left", general["anchor"])
        assertEquals("1.13.0", general["configVersion"])
        assertEquals(false, general.containsKey("gestureThreshold"), "未知键应被删")
        assertEquals(false, cover.containsKey("sizeMode"), "已移除功能键应被删")
        assertEquals(84L, cover["size"])
        assertEquals("MiSans VF", typography["fontFamily"])
        assertEquals(true, typography["wrapLongLines"])
        assertEquals("120", display["frameRate"])
    }

    @Test
    fun `returns null when nothing to prune`() {
        val json = """{"general":{"anchor":"center","configVersion":"1.13.0"}}"""
        assertNull(ConfigMigration.prune(json, known))
    }

    @Test
    fun `keeps top level non object values untouched`() {
        val json = """{"meta":"keep-me","general":{"anchor":"left"}}"""
        val pruned = ConfigMigration.prune(json, known)
        // anchor 是已知键、meta 不是对象 → 无需修改
        assertNull(pruned)
    }

    @Test
    fun `accepts prefixed keys inside a group`() {
        val json = """{"general":{"general.anchor":"left","general.legacyKey":1}}"""
        val pruned = ConfigMigration.prune(json, known)
        requireNotNull(pruned)
        val general = (MiniJson.parse(pruned) as Map<*, *>)["general"] as Map<*, *>
        assertEquals("left", general["general.anchor"])
        assertEquals(false, general.containsKey("general.legacyKey"))
    }

    @Test
    fun `mini json round trips values`() {
        val json = """{"a":"\"quoted\"\nline","b":[1,2.5,true,null],"c":{"d":false}}"""
        val parsed = MiniJson.parse(json)
        val written = MiniJson.write(parsed)
        assertEquals(parsed, MiniJson.parse(written))
    }
}
