package io.github.hiki.spwtaskbarlyricsenhanced.config

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 配置键改名：值要先搬到新键，再参与未知键清理；新键已有值时保留新值。
 */
class ConfigRenameTest {

    @Test
    fun `old value is moved to the new key`() {
        val json = """{"appearance":{"oldRadius":42,"other":1}}"""
        val out = ConfigMigration.renameKeys(
            json, mapOf("appearance.oldRadius" to "appearance.cornerRadius")
        )
        assertTrue(out != null)
        val root = MiniJson.parse(out) as Map<*, *>
        val group = root["appearance"] as Map<*, *>
        assertEquals(42L, group["cornerRadius"])
        assertEquals(null, group["oldRadius"])
        assertEquals(1L, group["other"])
    }

    @Test
    fun `existing new value wins over the old one`() {
        val json = """{"appearance":{"oldRadius":42,"cornerRadius":18}}"""
        val out = ConfigMigration.renameKeys(
            json, mapOf("appearance.oldRadius" to "appearance.cornerRadius")
        )
        val group = (MiniJson.parse(out!!) as Map<*, *>)["appearance"] as Map<*, *>
        assertEquals(18L, group["cornerRadius"])
    }

    @Test
    fun `no renames means no rewrite`() {
        assertNull(ConfigMigration.renameKeys("""{"appearance":{"a":1}}""", emptyMap()))
        // 不存在的键也不会被无意义写入
        assertNull(
            ConfigMigration.renameKeys(
                """{"appearance":{"a":1}}""",
                mapOf("appearance.missing" to "appearance.newName")
            )
        )
    }
}
