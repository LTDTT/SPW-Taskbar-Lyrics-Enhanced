package io.github.hiki.spwtaskbarlyricsenhanced.config

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 升级清理的边界：版本比较、降级保护、只裁已知分组。
 */
class ConfigPruneGuardTest {

    @Test
    fun `version comparison`() {
        assertEquals(-1, ConfigMigration.compareVersions("1.13.0", "1.13.1"))
        assertEquals(0, ConfigMigration.compareVersions("1.13.1", "1.13.1"))
        assertEquals(1, ConfigMigration.compareVersions("1.10.0", "1.9.0"))
        assertEquals(-1, ConfigMigration.compareVersions("1.9.0", "1.10.0"))
        assertEquals(1, ConfigMigration.compareVersions("2.0", "1.99.99"))
    }

    @Test
    fun `prune only when older or unversioned`() {
        assertTrue(ConfigMigration.shouldPrune("", "1.13.2"))
        assertTrue(ConfigMigration.shouldPrune("1.13.1", "1.13.2"))
        // 降级：新版本配置装回旧插件，不能删新键
        assertFalse(ConfigMigration.shouldPrune("1.14.0", "1.13.2"))
        // 拿不到当前版本：不动配置
        assertFalse(ConfigMigration.shouldPrune("1.13.1", "unknown"))
    }

    @Test
    fun `unknown groups are left untouched`() {
        val known = setOf("general.anchor", "general.configVersion")
        val json = """{"general":{"anchor":"left","legacy":1},"hostMeta":{"schema":3,"flags":["a"]}}"""
        val pruned = requireNotNull(ConfigMigration.prune(json, known))
        val root = MiniJson.parse(pruned) as Map<*, *>
        val general = root["general"] as Map<*, *>
        val hostMeta = root["hostMeta"] as Map<*, *>
        assertEquals("left", general["anchor"])
        assertFalse(general.containsKey("legacy"))
        assertEquals(3L, hostMeta["schema"], "非设置分组必须原样保留")
        assertEquals(listOf("a"), hostMeta["flags"])
    }

    @Test
    fun `nothing to prune returns null`() {
        val known = setOf("general.anchor")
        assertNull(ConfigMigration.prune("""{"general":{"anchor":"left"}}""", known))
    }
}
