package io.github.hiki.spwtaskbarlyricsenhanced.config

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * v1.13.0 误删封面迁移标记导致的值被顶满：升级到 1.13.1 时要能自动复位。
 */
class CoverConfigRepairTest {

    @Test
    fun `broken version saturated values are reset to defaults`() {
        val fixed = ConfigMigration.repairCoverAfterBrokenPrune(
            previousVersion = "1.13.0",
            size = 100,
            corner = 50,
            defaultSize = 80,
            defaultCorner = 18,
            maxSize = 100,
            maxCorner = 50
        )
        assertEquals(80 to 18, fixed)
    }

    @Test
    fun `broken version keeps non saturated values`() {
        val fixed = ConfigMigration.repairCoverAfterBrokenPrune(
            previousVersion = "1.13.0",
            size = 60,
            corner = 20,
            defaultSize = 80,
            defaultCorner = 18,
            maxSize = 100,
            maxCorner = 50
        )
        assertNull(fixed)
    }

    @Test
    fun `other versions are never repaired`() {
        assertNull(
            ConfigMigration.repairCoverAfterBrokenPrune(
                previousVersion = "1.12.1",
                size = 100,
                corner = 50,
                defaultSize = 80,
                defaultCorner = 18,
                maxSize = 100,
                maxCorner = 50
            )
        )
        assertNull(
            ConfigMigration.repairCoverAfterBrokenPrune(
                previousVersion = "",
                size = 100,
                corner = 50,
                defaultSize = 80,
                defaultCorner = 18,
                maxSize = 100,
                maxCorner = 50
            )
        )
    }

    @Test
    fun `internal migration markers survive pruning`() {
        val known = setOf(
            "cover.size",
            "cover.cornerRadius",
            "cover.sizeMode",
            "cover.cornerRadiusMode",
            "general.configVersion",
        )
        val json = """{"cover":{"size":80,"cornerRadius":18,"sizeMode":"percent","cornerRadiusMode":"percent","legacyMode":"px"},"general":{"configVersion":"1.13.1"}}"""
        val pruned = requireNotNull(ConfigMigration.prune(json, known))
        val cover = (MiniJson.parse(pruned) as Map<*, *>)["cover"] as Map<*, *>
        assertEquals("percent", cover["sizeMode"])
        assertEquals("percent", cover["cornerRadiusMode"])
        assertEquals(false, cover.containsKey("legacyMode"))
    }
}
