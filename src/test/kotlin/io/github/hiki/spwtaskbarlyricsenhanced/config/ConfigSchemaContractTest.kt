package io.github.hiki.spwtaskbarlyricsenhanced.config

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 设置 schema 与「默认值表」的契约。
 *
 * 升级清理按默认值表的键集合判断「未知键」。表里少一个键，那个设置就会在
 * 升级时被当成无用配置删掉——v1.13.0 的封面迁移标记事故就是这类问题的变体。
 */
class ConfigSchemaContractTest {

    private fun schemaKeys(): Set<String> {
        val text = ConfigSchemaContractTest::class.java
            .getResourceAsStream("/preference_config.json")!!
            .use { it.readBytes().decodeToString() }
        val root = MiniJson.parse(text) as Map<*, *>
        val configs = root["configs"] as List<*>
        return configs.flatMap { config ->
            val prefs = (config as Map<*, *>)["preferences"] as List<*>
            prefs.mapNotNull { (it as Map<*, *>)["key"] as? String }
        }.toSet()
    }

    @Test
    fun `schema keys equal default table keys`() {
        val schema = schemaKeys()
        val defaults = PluginSettings.defaultSettingValues().map { it.first }.toSet()
        assertEquals(
            schema, defaults,
            "preference_config.json 与默认值表不一致：多出来的键会在升级清理时被误删"
        )
    }

    @Test
    fun `default table has no duplicates`() {
        val keys = PluginSettings.defaultSettingValues().map { it.first }
        assertEquals(keys.size, keys.toSet().size, "默认值表有重复键")
    }

    @Test
    fun `internal keys are protected and hidden from the UI`() {
        val schema = schemaKeys()
        for (key in PluginSettings.INTERNAL_CONFIG_KEYS) {
            assertFalse(key in schema, "内部键 $key 不应出现在设置界面")
        }
        // 封面迁移标记必须一直在保护名单里（删掉会让旧迁移把百分比当像素）
        assertTrue("cover.sizeMode" in PluginSettings.INTERNAL_CONFIG_KEYS)
        assertTrue("cover.cornerRadiusMode" in PluginSettings.INTERNAL_CONFIG_KEYS)
        assertTrue("general.configVersion" in PluginSettings.INTERNAL_CONFIG_KEYS)
    }

    @Test
    fun `known keys cover schema plus internal keys`() {
        val known = PluginSettings.defaultSettingValues().map { it.first }.toSet() +
            PluginSettings.INTERNAL_CONFIG_KEYS
        assertEquals(schemaKeys(), known - PluginSettings.INTERNAL_CONFIG_KEYS)
    }
}
