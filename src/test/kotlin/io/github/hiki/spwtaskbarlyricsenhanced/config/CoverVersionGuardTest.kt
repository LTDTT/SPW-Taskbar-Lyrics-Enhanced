package io.github.hiki.spwtaskbarlyricsenhanced.config

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 封面迁移不再依赖「标记键是否还在」：只要配置里有版本号记录，
 * 值就已经是百分比，绝不能再换算。
 */
class CoverVersionGuardTest {

    @Test
    fun `versioned configs are treated as percent`() {
        assertTrue(ConfigMigration.configManagedByVersion("1.13.0"))
        assertTrue(ConfigMigration.configManagedByVersion("1.13.1"))
        // 旧配置（没有版本号）才需要像素 → 百分比换算
        assertFalse(ConfigMigration.configManagedByVersion(""))
    }

    @Test
    fun `managed configs never report migration needed twice`() {
        // 已经是当前版本：不应再触发迁移
        assertFalse(ConfigMigration.shouldMigrate("1.13.1", "1.13.1"))
        // 新版本上来：触发一次（清理 + 写版本）
        assertTrue(ConfigMigration.shouldMigrate("1.13.0", "1.13.1"))
    }

    @Test
    fun `repair does not touch user values outside the broken version`() {
        // 用户真的想要正圆（50）：1.13.1 之后不再修复，保留
        assertEquals(
            null,
            ConfigMigration.repairCoverAfterBrokenPrune(
                previousVersion = "1.13.1",
                size = 100,
                corner = 50,
                defaultSize = 80,
                defaultCorner = 18,
                maxSize = 100,
                maxCorner = 50
            )
        )
    }
}
